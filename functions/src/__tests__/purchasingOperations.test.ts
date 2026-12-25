import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  computeExclusiveGstPurchaseLinePaise,
  computeSupplierPaymentAllocations,
  computeWeightedAverageCostPaise,
  validateOptionalGstinAndState,
} from "../purchasingOperations";

describe("Phase 9 Purchasing & Payables Calculations", () => {
  it("validates optional GSTIN and derives 2-digit state code", () => {
    const empty = validateOptionalGstinAndState("", "24");
    assert.equal(empty.gstin, "");
    assert.equal(empty.stateCode, "24");

    const gj = validateOptionalGstinAndState("24ABCDE1234F1Z5", "24");
    assert.equal(gj.stateCode, "24");

    assert.throws(() => validateOptionalGstinAndState("24ABCDE1234F1Z5", "27"), /does not match/i);
    assert.throws(() => validateOptionalGstinAndState("INVALID", "24"), /Invalid 15-character/i);
  });

  it("computes exclusive GST in integer paise (intra-state CGST/SGST vs inter-state IGST)", () => {
    const intra = computeExclusiveGstPurchaseLinePaise(2, 100000, 1800, true);
    assert.equal(intra.taxablePaise, 200000);
    assert.equal(intra.cgstPaise, 18000);
    assert.equal(intra.sgstPaise, 18000);
    assert.equal(intra.igstPaise, 0);
    assert.equal(intra.lineTotalPaise, 236000);
    assert.equal(intra.landedUnitCostPaise, 118000);

    const inter = computeExclusiveGstPurchaseLinePaise(2, 100000, 1800, false);
    assert.equal(inter.igstPaise, 36000);
    assert.equal(inter.cgstPaise, 0);
    assert.equal(inter.sgstPaise, 0);
  });

  it("computes weighted average cost across inventory lots", () => {
    const first = computeWeightedAverageCostPaise({
      existingStockUnits: 0,
      existingWeightedAvgPaise: 0,
      receivedUnits: 5,
      newUnitCostExclGstPaise: 100000,
    });
    assert.equal(first, 100000);

    const second = computeWeightedAverageCostPaise({
      existingStockUnits: 5,
      existingWeightedAvgPaise: 100000,
      receivedUnits: 5,
      newUnitCostExclGstPaise: 120000,
    });
    assert.equal(second, 110000);
  });

  it("allocates supplier payments across invoices and rejects over-allocation", () => {
    const ok = computeSupplierPaymentAllocations({
      paymentAmountPaise: 150000,
      openInvoices: [
        { id: "inv_1", outstandingAmountPaise: 100000 },
        { id: "inv_2", outstandingAmountPaise: 80000 },
      ],
      requestedAllocations: [
        { purchaseInvoiceId: "inv_1", allocatedPaise: 100000 },
        { purchaseInvoiceId: "inv_2", allocatedPaise: 40000 },
      ],
    });
    assert.equal(ok.totalAllocatedPaise, 140000);
    assert.equal(ok.unallocatedAdvancePaise, 10000);
    assert.equal(ok.updatedInvoices[0]?.newPaymentStatus, "PAID");
    assert.equal(ok.updatedInvoices[1]?.newPaymentStatus, "PARTIALLY_PAID");

    assert.throws(
      () =>
        computeSupplierPaymentAllocations({
          paymentAmountPaise: 50000,
          openInvoices: [{ id: "inv_1", outstandingAmountPaise: 100000 }],
          requestedAllocations: [{ purchaseInvoiceId: "inv_1", allocatedPaise: 60000 }],
        }),
      /cannot exceed the payment amount/i
    );
  });
});
