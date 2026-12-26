import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  computeCustomerLedgerTransition,
  deriveQuoteWorkflowStage,
  mapQuoteStageToAndroidStatus,
} from "../customerAndQuoteOperations";

describe("Phase 10 Customer Credit Ledger Transitions", () => {
  it("handles debit receivable and credit settlement entries accurately", () => {
    const sale = computeCustomerLedgerTransition({
      currentBalancePaise: 100000,
      creditLimitPaise: 500000,
      entryType: "CREDIT_SALE",
      amountPaise: 200000,
    });
    assert.equal(sale.direction, "DEBIT_RECEIVABLE");
    assert.equal(sale.balanceAfterPaise, 300000);

    const payment = computeCustomerLedgerTransition({
      currentBalancePaise: 300000,
      creditLimitPaise: 500000,
      entryType: "PARTIAL_PAYMENT",
      amountPaise: 120000,
    });
    assert.equal(payment.direction, "CREDIT_SETTLEMENT");
    assert.equal(payment.balanceAfterPaise, 180000);

    const refundCredit = computeCustomerLedgerTransition({
      currentBalancePaise: 180000,
      creditLimitPaise: 500000,
      entryType: "REFUND",
      refundMode: "CREDIT_TO_ACCOUNT",
      amountPaise: 30000,
    });
    assert.equal(refundCredit.balanceAfterPaise, 150000);

    const refundPayout = computeCustomerLedgerTransition({
      currentBalancePaise: 0,
      creditLimitPaise: 500000,
      entryType: "REFUND",
      refundMode: "PAYOUT_REFUND",
      amountPaise: 25000,
    });
    assert.equal(refundPayout.balanceAfterPaise, 25000);
  });

  it("enforces credit limit on CREDIT_SALE unless Owner override is set", () => {
    assert.throws(
      () =>
        computeCustomerLedgerTransition({
          currentBalancePaise: 400000,
          creditLimitPaise: 500000,
          entryType: "CREDIT_SALE",
          amountPaise: 200000,
        }),
      /exceeds customer credit limit/i
    );

    const overridden = computeCustomerLedgerTransition({
      currentBalancePaise: 400000,
      creditLimitPaise: 500000,
      entryType: "CREDIT_SALE",
      amountPaise: 200000,
      overrideCreditLimit: true,
    });
    assert.equal(overridden.balanceAfterPaise, 600000);
  });
});

describe("Phase 11 Quote Stage & Android Status Mapping", () => {
  it("maps Phase 11 stages to canonical Android quote statuses", () => {
    assert.equal(mapQuoteStageToAndroidStatus("REQUESTED"), "Pending follow-up");
    assert.equal(mapQuoteStageToAndroidStatus("UNDER_REVIEW"), "Contacted");
    assert.equal(mapQuoteStageToAndroidStatus("QUOTED"), "Quote Sent");
    assert.equal(mapQuoteStageToAndroidStatus("ACCEPTED"), "Accepted");
    assert.equal(mapQuoteStageToAndroidStatus("REJECTED"), "Closed");
    assert.equal(mapQuoteStageToAndroidStatus("EXPIRED"), "Closed");
  });

  it("detects expired quotes based on validUntil ISO date", () => {
    assert.equal(
      deriveQuoteWorkflowStage("Quote Sent", undefined, "2026-12-01", "2026-12-26"),
      "EXPIRED"
    );
    assert.equal(
      deriveQuoteWorkflowStage("Quote Sent", undefined, "2027-01-15", "2026-12-26"),
      "QUOTED"
    );
  });
});
