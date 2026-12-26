import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { onDocumentWritten } from "firebase-functions/v2/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { verifyLiveStaffAccess, writeAuditLogInTx } from "./adminAuthAndAudit";

const DATABASE_ID = process.env.FIRESTORE_DATABASE_ID || "(default)";
const REGION = "asia-south1";
const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";
const IST_OFFSET_MS = 5.5 * 60 * 60 * 1000;

function db() {
  return DATABASE_ID === "(default)" ? getFirestore() : getFirestore(DATABASE_ID);
}

export function toIstDateAndMonthKey(timestampMs: number): {
  dateKey: string;
  monthKey: string;
  fyLabel: string;
} {
  const ist = new Date(timestampMs + IST_OFFSET_MS);
  const iso = ist.toISOString();
  const dateKey = iso.slice(0, 10);
  const monthKey = iso.slice(0, 7);
  const y = ist.getUTCFullYear();
  const m = ist.getUTCMonth() + 1;
  const startY = m >= 4 ? y : y - 1;
  return {
    dateKey,
    monthKey,
    fyLabel: `FY ${startY}-${String(startY + 1).slice(-2)}`,
  };
}

export interface AnalyticsDeltaEvent {
  eventId: string;
  eventType: "ORDER_BOOKED" | "ORDER_DELIVERED" | "ORDER_CANCELLED" | "COD_COLLECTED";
  dateKey: string;
  monthKey: string;
  grossSalesDelta: number;
  netSalesDelta: number;
  deliveredRevenueDelta: number;
  taxableSalesDelta: number;
  gstTotalDelta: number;
  cancelledValueDelta: number;
  orderCountDelta: number;
  deliveredCountDelta: number;
  cancellationCountDelta: number;
  codPendingDelta: number;
  codCollectedDelta: number;
  pincode: string;
  pincodeNetDelta: number;
}

function readTimestampMs(raw: unknown, fallbackMs: number): number {
  if (typeof raw === "number" && Number.isFinite(raw)) return raw;
  if (raw && typeof raw === "object" && "toMillis" in raw) {
    const fn = (raw as Timestamp).toMillis;
    if (typeof fn === "function") return fn.call(raw);
  }
  return fallbackMs;
}

export function extractOrderAnalyticsTransitions(
  orderId: string,
  before: Record<string, unknown> | null,
  after: Record<string, unknown> | null,
  nowMs: number = Date.now()
): AnalyticsDeltaEvent[] {
  if (!after) return [];
  const events: AnalyticsDeltaEvent[] = [];
  const total = Number(after.total || 0);
  const subtotal = Number(after.subtotal || 0);
  const gst = Number(after.gst || 0);
  const pincode = String(after.customerPincode || "").trim().slice(0, 12);
  const isCod = String(after.paymentMethod || "").toLowerCase().includes("cash");
  const bookedMs = readTimestampMs(after.createdAt, nowMs);
  const bookedKeys = toIstDateAndMonthKey(bookedMs);
  const nowKeys = toIstDateAndMonthKey(nowMs);

  // 1. Order Booked
  if (!before) {
    const isCancelled = after.status === "Cancelled";
    const isCodPending = isCod && !isCancelled && after.paymentStatus !== "COD_COLLECTED";
    events.push({
      eventId: `ord_booked_${orderId}`,
      eventType: "ORDER_BOOKED",
      dateKey: bookedKeys.dateKey,
      monthKey: bookedKeys.monthKey,
      grossSalesDelta: total,
      netSalesDelta: isCancelled ? 0 : total,
      deliveredRevenueDelta: 0,
      taxableSalesDelta: isCancelled ? 0 : subtotal,
      gstTotalDelta: isCancelled ? 0 : gst,
      cancelledValueDelta: isCancelled ? total : 0,
      orderCountDelta: 1,
      deliveredCountDelta: 0,
      cancellationCountDelta: isCancelled ? 1 : 0,
      codPendingDelta: isCodPending ? total : 0,
      codCollectedDelta: 0,
      pincode,
      pincodeNetDelta: isCancelled ? 0 : total,
    });
  }

  // 2. Order Delivered (distinct from COD cash collection!)
  if (before && before.status !== "Delivered" && after.status === "Delivered") {
    events.push({
      eventId: `ord_delivered_${orderId}`,
      eventType: "ORDER_DELIVERED",
      dateKey: nowKeys.dateKey,
      monthKey: nowKeys.monthKey,
      grossSalesDelta: 0,
      netSalesDelta: 0,
      deliveredRevenueDelta: total,
      taxableSalesDelta: 0,
      gstTotalDelta: 0,
      cancelledValueDelta: 0,
      orderCountDelta: 0,
      deliveredCountDelta: 1,
      cancellationCountDelta: 0,
      codPendingDelta: 0,
      codCollectedDelta: 0,
      pincode,
      pincodeNetDelta: 0,
    });
  }

  // 3. Order Cancelled
  if (before && before.status !== "Cancelled" && after.status === "Cancelled") {
    const wasCodPending = isCod && before.paymentStatus !== "COD_COLLECTED";
    events.push({
      eventId: `ord_cancelled_${orderId}`,
      eventType: "ORDER_CANCELLED",
      dateKey: bookedKeys.dateKey,
      monthKey: bookedKeys.monthKey,
      grossSalesDelta: 0,
      netSalesDelta: -total,
      deliveredRevenueDelta: 0,
      taxableSalesDelta: -subtotal,
      gstTotalDelta: -gst,
      cancelledValueDelta: total,
      orderCountDelta: 0,
      deliveredCountDelta: 0,
      cancellationCountDelta: 1,
      codPendingDelta: wasCodPending ? -total : 0,
      codCollectedDelta: 0,
      pincode,
      pincodeNetDelta: -total,
    });
  }

  // 4. COD Collected (cash settlement event — never new sales revenue!)
  if (
    before &&
    before.paymentStatus !== "COD_COLLECTED" &&
    after.paymentStatus === "COD_COLLECTED"
  ) {
    const collected =
      typeof after.codCollectedAmount === "number" ? after.codCollectedAmount : total;
    events.push({
      eventId: `ord_cod_collected_${orderId}`,
      eventType: "COD_COLLECTED",
      dateKey: nowKeys.dateKey,
      monthKey: nowKeys.monthKey,
      grossSalesDelta: 0,
      netSalesDelta: 0,
      deliveredRevenueDelta: 0,
      taxableSalesDelta: 0,
      gstTotalDelta: 0,
      cancelledValueDelta: 0,
      orderCountDelta: 0,
      deliveredCountDelta: 0,
      cancellationCountDelta: 0,
      codPendingDelta: -total,
      codCollectedDelta: collected,
      pincode: "",
      pincodeNetDelta: 0,
    });
  }

  return events;
}

export interface RollupDocPayload {
  grossSalesInr: number;
  netSalesInr: number;
  deliveredRevenueInr: number;
  taxableSalesInr: number;
  gstTotalInr: number;
  cancelledValueInr: number;
  orderCount: number;
  deliveredCount: number;
  cancellationCount: number;
  codPendingInr: number;
  codCollectedInr: number;
  pincodeBreakdown: Record<string, number>;
}

function emptyRollup(): RollupDocPayload {
  return {
    grossSalesInr: 0,
    netSalesInr: 0,
    deliveredRevenueInr: 0,
    taxableSalesInr: 0,
    gstTotalInr: 0,
    cancelledValueInr: 0,
    orderCount: 0,
    deliveredCount: 0,
    cancellationCount: 0,
    codPendingInr: 0,
    codCollectedInr: 0,
    pincodeBreakdown: {},
  };
}

function applyDeltaToRollup(target: RollupDocPayload, ev: AnalyticsDeltaEvent): void {
  target.grossSalesInr += ev.grossSalesDelta;
  target.netSalesInr += ev.netSalesDelta;
  target.deliveredRevenueInr += ev.deliveredRevenueDelta;
  target.taxableSalesInr += ev.taxableSalesDelta;
  target.gstTotalInr += ev.gstTotalDelta;
  target.cancelledValueInr += ev.cancelledValueDelta;
  target.orderCount += ev.orderCountDelta;
  target.deliveredCount += ev.deliveredCountDelta;
  target.cancellationCount += ev.cancellationCountDelta;
  target.codPendingInr += ev.codPendingDelta;
  target.codCollectedInr += ev.codCollectedDelta;

  if (ev.pincode && ev.pincodeNetDelta !== 0) {
    const next = { ...target.pincodeBreakdown };
    next[ev.pincode] = (next[ev.pincode] || 0) + ev.pincodeNetDelta;
    // Cap to top 25 pincodes per rollup doc to avoid unbounded maps
    const entries = Object.entries(next)
      .sort((a, b) => b[1] - a[1])
      .slice(0, 25);
    target.pincodeBreakdown = Object.fromEntries(entries);
  }
}

export function computeAuthoritativeRollupsFromOrders(
  orders: Array<{ id: string; data: Record<string, unknown> }>
): {
  dailyMap: Record<string, RollupDocPayload>;
  monthlyMap: Record<string, RollupDocPayload>;
} {
  const dailyMap: Record<string, RollupDocPayload> = {};
  const monthlyMap: Record<string, RollupDocPayload> = {};

  for (const ord of orders) {
    const o = ord.data;
    const ms = readTimestampMs(o.createdAt, Date.now());
    const keys = toIstDateAndMonthKey(ms);
    const total = Number(o.total || 0);
    const subtotal = Number(o.subtotal || 0);
    const gst = Number(o.gst || 0);
    const isCancelled = o.status === "Cancelled";
    const isDelivered = o.status === "Delivered";
    const isCod = String(o.paymentMethod || "").toLowerCase().includes("cash");
    const isCollected = o.paymentStatus === "COD_COLLECTED";

    const day = (dailyMap[keys.dateKey] ??= emptyRollup());
    const mon = (monthlyMap[keys.monthKey] ??= emptyRollup());

    const apply = (r: RollupDocPayload) => {
      r.grossSalesInr += total;
      r.orderCount += 1;
      if (isCancelled) {
        r.cancelledValueInr += total;
        r.cancellationCount += 1;
      } else {
        r.netSalesInr += total;
        r.taxableSalesInr += subtotal;
        r.gstTotalInr += gst;
        if (isDelivered) {
          r.deliveredRevenueInr += total;
          r.deliveredCount += 1;
        }
        if (isCod && isCollected) {
          r.codCollectedInr +=
            typeof o.codCollectedAmount === "number" ? o.codCollectedAmount : total;
        } else if (isCod) {
          r.codPendingInr += total;
        }
        const pin = String(o.customerPincode || "").trim();
        if (pin && Object.keys(r.pincodeBreakdown).length < 25) {
          r.pincodeBreakdown[pin] = (r.pincodeBreakdown[pin] || 0) + total;
        }
      }
    };
    apply(day);
    apply(mon);
  }

  return { dailyMap, monthlyMap };
}

export function compareRollupsForDiscrepancies(
  existingDaily: Record<string, Record<string, unknown>>,
  expectedDaily: Record<string, RollupDocPayload>
): {
  daysChecked: number;
  discrepancyCount: number;
  discrepancies: Array<{ dateKey: string; field: string; existing: number; expected: number }>;
} {
  const allDates = Array.from(
    new Set([...Object.keys(existingDaily), ...Object.keys(expectedDaily)])
  ).sort();
  const discrepancies: Array<{
    dateKey: string;
    field: string;
    existing: number;
    expected: number;
  }> = [];
  const fields: Array<keyof RollupDocPayload> = [
    "grossSalesInr",
    "netSalesInr",
    "deliveredRevenueInr",
    "cancelledValueInr",
    "orderCount",
    "deliveredCount",
    "cancellationCount",
    "codCollectedInr",
  ];

  for (const dateKey of allDates) {
    const ex = existingDaily[dateKey] || {};
    const exp = expectedDaily[dateKey] || emptyRollup();
    for (const f of fields) {
      const a = Number(ex[f] || 0);
      const b = Number(exp[f] || 0);
      if (a !== b) {
        discrepancies.push({ dateKey, field: f, existing: a, expected: b });
      }
    }
  }

  return {
    daysChecked: allDates.length,
    discrepancyCount: discrepancies.length,
    discrepancies: discrepancies.slice(0, 50),
  };
}

// --- 1. IDEMPOTENT FIRESTORE TRIGGER ---

export const onOrderWrittenAnalyticsRollup = onDocumentWritten(
  { document: "orders/{orderId}", region: REGION },
  async (event) => {
    const before = event.data?.before.exists
      ? (event.data.before.data() as Record<string, unknown>)
      : null;
    const after = event.data?.after.exists
      ? (event.data.after.data() as Record<string, unknown>)
      : null;
    const deltas = extractOrderAnalyticsTransitions(event.params.orderId, before, after);
    if (deltas.length === 0) return;

    const store = db();
    await store.runTransaction(async (tx) => {
      const eventRefs = deltas.map((d) => store.collection("analytics_events").doc(d.eventId));
      const dayKeys = Array.from(new Set(deltas.map((d) => d.dateKey)));
      const monthKeys = Array.from(new Set(deltas.map((d) => d.monthKey)));

      const [evSnaps, daySnaps, monSnaps] = await Promise.all([
        Promise.all(eventRefs.map((r) => tx.get(r))),
        Promise.all(dayKeys.map((k) => tx.get(store.collection("analytics_daily").doc(k)))),
        Promise.all(monthKeys.map((k) => tx.get(store.collection("analytics_monthly").doc(k)))),
      ]);

      const dayState = new Map<string, RollupDocPayload>();
      dayKeys.forEach((k, i) => {
        const d = daySnaps[i]?.data();
        dayState.set(k, d ? ({ ...emptyRollup(), ...d } as RollupDocPayload) : emptyRollup());
      });
      const monState = new Map<string, RollupDocPayload>();
      monthKeys.forEach((k, i) => {
        const d = monSnaps[i]?.data();
        monState.set(k, d ? ({ ...emptyRollup(), ...d } as RollupDocPayload) : emptyRollup());
      });

      let applied = 0;
      deltas.forEach((ev, idx) => {
        if (evSnaps[idx]?.exists) return; // Idempotency guard
        applyDeltaToRollup(dayState.get(ev.dateKey)!, ev);
        applyDeltaToRollup(monState.get(ev.monthKey)!, ev);
        tx.set(eventRefs[idx]!, {
          eventType: ev.eventType,
          orderId: event.params.orderId,
          dateKey: ev.dateKey,
          monthKey: ev.monthKey,
          processedAt: FieldValue.serverTimestamp(),
        });
        applied += 1;
      });

      if (applied === 0) return;

      for (const [k, val] of dayState.entries()) {
        tx.set(
          store.collection("analytics_daily").doc(k),
          { ...val, dateKey: k, updatedAt: FieldValue.serverTimestamp() },
          { merge: true }
        );
      }
      for (const [k, val] of monState.entries()) {
        tx.set(
          store.collection("analytics_monthly").doc(k),
          { ...val, monthKey: k, updatedAt: FieldValue.serverTimestamp() },
          { merge: true }
        );
      }
    });
  }
);

// --- 2. OWNER-ONLY RECONCILIATION & BACKFILL CALLABLE ---

async function executeReconciliation(params: {
  mode: "VERIFY_ONLY" | "REBUILD_AND_REPAIR";
  fromIso: string;
  toIso: string;
  actorId: string;
  actorRole: "OWNER" | "EMPLOYEE";
  runId: string;
}) {
  const startWall = Date.now();
  const store = db();
  const fromMs = Date.parse(`${params.fromIso}T00:00:00Z`) - IST_OFFSET_MS;
  const toMs = Date.parse(`${params.toIso}T23:59:59Z`) - IST_OFFSET_MS;

  const [ordersSnap, existingDailySnap] = await Promise.all([
    store
      .collection("orders")
      .where("createdAt", ">=", Timestamp.fromMillis(fromMs))
      .where("createdAt", "<=", Timestamp.fromMillis(toMs))
      .limit(1000)
      .get(),
    store
      .collection("analytics_daily")
      .where("dateKey", ">=", params.fromIso)
      .where("dateKey", "<=", params.toIso)
      .limit(400)
      .get(),
  ]);

  const existingDaily: Record<string, Record<string, unknown>> = {};
  for (const d of existingDailySnap.docs) {
    existingDaily[d.id] = d.data() as Record<string, unknown>;
  }

  const { dailyMap, monthlyMap } = computeAuthoritativeRollupsFromOrders(
    ordersSnap.docs.map((d) => ({ id: d.id, data: d.data() as Record<string, unknown> }))
  );
  const diff = compareRollupsForDiscrepancies(existingDaily, dailyMap);

  let estimatedWrites = 1; // reconciliation summary doc
  if (params.mode === "REBUILD_AND_REPAIR") {
    const batch = store.batch();
    for (const [k, val] of Object.entries(dailyMap)) {
      batch.set(store.collection("analytics_daily").doc(k), {
        ...val,
        dateKey: k,
        updatedAt: FieldValue.serverTimestamp(),
      });
      estimatedWrites += 1;
    }
    for (const [k, val] of Object.entries(monthlyMap)) {
      batch.set(store.collection("analytics_monthly").doc(k), {
        ...val,
        monthKey: k,
        updatedAt: FieldValue.serverTimestamp(),
      });
      estimatedWrites += 1;
    }
    await batch.commit();
  }

  const durationMs = Date.now() - startWall;
  const estimatedReads = ordersSnap.size + existingDailySnap.size;
  const summary = {
    runId: params.runId,
    mode: params.mode,
    fromIso: params.fromIso,
    toIso: params.toIso,
    ordersScanned: ordersSnap.size,
    daysChecked: diff.daysChecked,
    discrepancyCount: diff.discrepancyCount,
    discrepancies: diff.discrepancies,
    repaired: params.mode === "REBUILD_AND_REPAIR",
    estimatedReads,
    estimatedWrites,
    durationMs,
    actorId: params.actorId,
    createdAt: FieldValue.serverTimestamp(),
  };

  await store.runTransaction(async (tx) => {
    tx.set(store.collection("analytics_reconciliation").doc(params.runId), summary);
    if (params.mode === "REBUILD_AND_REPAIR") {
      writeAuditLogInTx(tx, store, {
        actorId: params.actorId,
        actorRole: params.actorRole,
        action: "ANALYTICS_ROLLUPS_REBUILT",
        resourceType: "analytics_reconciliation",
        resourceId: params.runId,
        metadata: `${params.fromIso}..${params.toIso}: ${ordersSnap.size} orders, ${diff.discrepancyCount} discrepancies repaired`,
      });
    }
  });

  return summary;
}

export const runAnalyticsReconciliation = onCall(
  { region: REGION, enforceAppCheck: ENFORCE_APP_CHECK },
  async (request) => {
    const store = db();
    const staff = await verifyLiveStaffAccess(store, request, { ownerOnly: true });
    const data = (request.data || {}) as Record<string, unknown>;
    const mode =
      String(data.mode || "VERIFY_ONLY").toUpperCase() === "REBUILD_AND_REPAIR"
        ? "REBUILD_AND_REPAIR"
        : "VERIFY_ONLY";
    const todayIso = toIstDateAndMonthKey(Date.now()).dateKey;
    const fromIso = String(data.fromIso || todayIso.slice(0, 7) + "-01").trim().slice(0, 10);
    const toIso = String(data.toIso || todayIso).trim().slice(0, 10);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(fromIso) || !/^\d{4}-\d{2}-\d{2}$/.test(toIso)) {
      throw new HttpsError("invalid-argument", "fromIso and toIso must be YYYY-MM-DD.");
    }
    const runId = `rec_${Date.now().toString(36)}`;
    const res = await executeReconciliation({
      mode,
      fromIso,
      toIso,
      actorId: staff.uid,
      actorRole: staff.role,
      runId,
    });
    return {
      ok: true,
      runId: res.runId,
      mode: res.mode,
      ordersScanned: res.ordersScanned,
      daysChecked: res.daysChecked,
      discrepancyCount: res.discrepancyCount,
      repaired: res.repaired,
      estimatedReads: res.estimatedReads,
      estimatedWrites: res.estimatedWrites,
      durationMs: res.durationMs,
    };
  }
);

// --- 3. DAILY SCHEDULED INTEGRITY CHECK (22:30 IST) ---

export const scheduledAnalyticsIntegrityCheck = onSchedule(
  { schedule: "30 22 * * *", region: REGION, timeZone: "Asia/Kolkata" },
  async () => {
    const nowMs = Date.now();
    const toIso = toIstDateAndMonthKey(nowMs).dateKey;
    const fromIso = toIstDateAndMonthKey(nowMs - 6 * 24 * 3600 * 1000).dateKey;
    await executeReconciliation({
      mode: "VERIFY_ONLY",
      fromIso,
      toIso,
      actorId: "system_scheduler",
      actorRole: "OWNER",
      runId: `sched_${toIso}`,
    });
  }
);
