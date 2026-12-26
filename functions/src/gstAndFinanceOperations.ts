import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { verifyLiveStaffAccess, writeAuditLogInTx } from "./adminAuthAndAudit";
import { getIndianFinancialYearCode, sanitizeIdempotencyDocId } from "./adminOperations";

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const REGION = "asia-south1";
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";
const GSTIN_REGEX = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const VALID_GST_RATES_BP = new Set([0, 500, 1200, 1800, 2800]);

function db() {
  return DATABASE_ID === "(default)" ? getFirestore() : getFirestore(DATABASE_ID);
}

export interface InvoiceSequenceAudit {
  totalCount: number;
  minSeq: number;
  maxSeq: number;
  missingNumbers: string[];
  duplicateNumbers: string[];
  isContinuous: boolean;
}

export function reconcileInvoiceSequence(invoiceNumbers: string[]): InvoiceSequenceAudit {
  const bySeries = new Map<string, number[]>();
  const seenExact = new Set<string>();
  const duplicates = new Set<string>();

  for (const raw of invoiceNumbers) {
    const num = String(raw || "").trim().toUpperCase();
    if (!num) continue;
    if (seenExact.has(num)) duplicates.add(num);
    seenExact.add(num);
    const match = /^(.*)\/(\d+)$/.exec(num);
    if (!match) continue;
    const prefix = match[1]!;
    const seq = Number(match[2]!);
    if (!Number.isInteger(seq) || seq < 1) continue;
    const list = bySeries.get(prefix) || [];
    list.push(seq);
    bySeries.set(prefix, list);
  }

  let minSeq = 0;
  let maxSeq = 0;
  const missingNumbers: string[] = [];

  for (const [prefix, seqs] of bySeries.entries()) {
    const sorted = Array.from(new Set(seqs)).sort((a, b) => a - b);
    const sMin = sorted[0] ?? 0;
    const sMax = sorted[sorted.length - 1] ?? 0;
    if (minSeq === 0 || (sMin > 0 && sMin < minSeq)) minSeq = sMin;
    if (sMax > maxSeq) maxSeq = sMax;
    const present = new Set(sorted);
    for (let i = 1; i <= sMax; i += 1) {
      if (!present.has(i)) {
        missingNumbers.push(`${prefix}/${String(i).padStart(4, "0")}`);
      }
    }
  }

  return {
    totalCount: invoiceNumbers.length,
    minSeq,
    maxSeq,
    missingNumbers,
    duplicateNumbers: Array.from(duplicates),
    isContinuous: missingNumbers.length === 0 && duplicates.size === 0,
  };
}

export const issueGstCreditOrDebitNote = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const noteType =
      String(data.noteType || "").trim().toUpperCase() === "DEBIT_NOTE"
        ? "DEBIT_NOTE"
        : "CREDIT_NOTE";
    const originalInvoiceId = String(data.originalInvoiceId || "").trim();
    const noteDateIso = String(data.noteDateIso || new Date().toISOString().slice(0, 10))
      .trim()
      .slice(0, 20);
    const reason = String(data.reason || "CORRECTION").trim().slice(0, 40);
    const notes = String(data.notes || "").trim().slice(0, 400);
    const idemDocId = sanitizeIdempotencyDocId("gstn", originalInvoiceId, data.idempotencyKey);
    const rawLines = Array.isArray(data.lines) ? data.lines : [];

    if (!originalInvoiceId || !idemDocId || rawLines.length === 0) {
      throw new HttpsError(
        "invalid-argument",
        "originalInvoiceId, idempotencyKey, and at least one line item are required."
      );
    }

    const taxSnap = await store.collection("store_settings").doc("tax_profile").get();
    const taxProfile = taxSnap.data() || {};
    if (
      taxProfile.verificationStatus !== "VERIFIED_ACTIVE" ||
      !GSTIN_REGEX.test(String(taxProfile.gstin || ""))
    ) {
      throw new HttpsError(
        "failed-precondition",
        "GST credit/debit notes are locked until a CA-verified GSTIN tax profile is active."
      );
    }

    const parsedLines = rawLines.map((item) => {
      const l = (item && typeof item === "object" ? item : {}) as Record<string, unknown>;
      const qty = Math.floor(Number(l.qty ?? 0));
      const unitTaxablePaise = Math.floor(Number(l.unitTaxablePaise ?? 0));
      const gstRateBp = Math.floor(Number(l.gstRateBp ?? 1800));
      const cessPaise = Math.max(0, Math.floor(Number(l.cessPaise ?? 0)));
      const hsnCode = String(l.hsnCode || "").trim().slice(0, 12);
      if (qty < 1 || unitTaxablePaise < 1 || hsnCode.length < 2 || !VALID_GST_RATES_BP.has(gstRateBp)) {
        throw new HttpsError("invalid-argument", "Invalid credit/debit note line.");
      }
      return {
        productId: String(l.productId || "").trim(),
        description: String(l.description || "Adjustment").trim().slice(0, 160),
        hsnCode,
        qty,
        unitTaxablePaise,
        gstRateBp,
        cessPaise,
      };
    });

    const { fyLabel, counterDocId } = getIndianFinancialYearCode();
    const prefix = String(taxProfile.invoicePrefix || "MB").toUpperCase();
    const noteCounterRef = store
      .collection("counters")
      .doc(`gst_${noteType === "CREDIT_NOTE" ? "cn" : "dn"}_${counterDocId}`);

    const result = await store.runTransaction(async (tx) => {
      const noteRef = store.collection("gst_notes").doc(idemDocId);
      const origInvRef = store.collection("invoices").doc(originalInvoiceId);

      const [existingNote, origSnap, counterSnap] = await Promise.all([
        tx.get(noteRef),
        tx.get(origInvRef),
        tx.get(noteCounterRef),
      ]);
      if (existingNote.exists) {
        return {
          noteId: idemDocId,
          noteNumber: String(existingNote.data()?.noteNumber || ""),
          idempotentReplay: true,
        };
      }
      if (!origSnap.exists) {
        throw new HttpsError("not-found", "Referenced original invoice not found.");
      }
      const orig = origSnap.data() || {};
      const isIntraState = orig.supplyType !== "INTER_STATE";
      const nextSeq = Number(counterSnap.data()?.seq || 0) + 1;
      const noteNumber = `${prefix}-${noteType === "CREDIT_NOTE" ? "CN" : "DN"}/${fyLabel}/${String(nextSeq).padStart(4, "0")}`;

      let taxableTotalPaise = 0;
      let cgstTotalPaise = 0;
      let sgstTotalPaise = 0;
      let igstTotalPaise = 0;
      let cessTotalPaise = 0;
      const lines = parsedLines.map((l) => {
        const taxablePaise = l.qty * l.unitTaxablePaise;
        const gstPaise = Math.round((taxablePaise * l.gstRateBp) / 10_000);
        const cgstPaise = isIntraState ? Math.floor(gstPaise / 2) : 0;
        const sgstPaise = isIntraState ? gstPaise - cgstPaise : 0;
        const igstPaise = isIntraState ? 0 : gstPaise;
        taxableTotalPaise += taxablePaise;
        cgstTotalPaise += cgstPaise;
        sgstTotalPaise += sgstPaise;
        igstTotalPaise += igstPaise;
        cessTotalPaise += l.cessPaise;
        return { ...l, taxablePaise, cgstPaise, sgstPaise, igstPaise };
      });
      const grandTotalPaise =
        taxableTotalPaise + cgstTotalPaise + sgstTotalPaise + igstTotalPaise + cessTotalPaise;

      tx.set(noteCounterRef, { seq: nextSeq, updatedAt: FieldValue.serverTimestamp() }, { merge: true });
      tx.set(noteRef, {
        noteId: idemDocId,
        noteNumber,
        noteType,
        originalInvoiceId,
        originalInvoiceNumber: String(orig.invoiceNumber || ""),
        noteDateIso,
        reason,
        notes,
        supplyType: String(orig.supplyType || "INTRA_STATE"),
        placeOfSupplyStateCode: String(orig.placeOfSupplyStateCode || "24"),
        sellerSnapshot: orig.sellerSnapshot || {},
        buyerSnapshot: orig.buyerSnapshot || {},
        lines,
        taxableTotalPaise,
        cgstTotalPaise,
        sgstTotalPaise,
        igstTotalPaise,
        cessTotalPaise,
        grandTotalPaise,
        eInvoiceRefs: {
          irn: String(data.irn || "").trim().slice(0, 80),
          ackNumber: String(data.ackNumber || "").trim().slice(0, 40),
          ackDateIso: String(data.ackDateIso || "").trim().slice(0, 25),
          ewayBillNumber: String(data.ewayBillNumber || "").trim().slice(0, 40),
        },
        createdBy: staff.uid,
        createdAt: FieldValue.serverTimestamp(),
      });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: `GST_${noteType}_ISSUED`,
        resourceType: "gst_note",
        resourceId: idemDocId,
        metadata: `${noteNumber} against ${String(orig.invoiceNumber || originalInvoiceId)}`,
      });
      return { noteId: idemDocId, noteNumber, idempotentReplay: false };
    });

    return { ok: true, ...result };
  }
);

export const updateInvoiceComplianceRefs = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const targetCollection =
      String(data.targetCollection || "invoices").trim() === "gst_notes"
        ? "gst_notes"
        : "invoices";
    const documentId = String(data.documentId || "").trim();
    if (!documentId) throw new HttpsError("invalid-argument", "documentId is required.");

    const eInvoiceRefs = {
      irn: String(data.irn || "").trim().slice(0, 80),
      ackNumber: String(data.ackNumber || "").trim().slice(0, 40),
      ackDateIso: String(data.ackDateIso || "").trim().slice(0, 25),
      ewayBillNumber: String(data.ewayBillNumber || "").trim().slice(0, 40),
    };

    await store.runTransaction(async (tx) => {
      const ref = store.collection(targetCollection).doc(documentId);
      const snap = await tx.get(ref);
      if (!snap.exists) throw new HttpsError("not-found", "Target statutory document not found.");
      tx.update(ref, { eInvoiceRefs, updatedAt: FieldValue.serverTimestamp() });
      writeAuditLogInTx(tx, store, {
        actorId: staff.uid,
        actorRole: staff.role,
        action: "EINVOICE_REFS_UPDATED",
        resourceType: targetCollection,
        resourceId: documentId,
        metadata: `IRN/EWB refs updated`,
      });
    });

    return { ok: true };
  }
);
