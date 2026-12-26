import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import { reconcileInvoiceSequence } from "../gstAndFinanceOperations";

describe("Phase 13 GST Invoice Sequence Reconciliation", () => {
  it("reports continuous sequence cleanly", () => {
    const res = reconcileInvoiceSequence([
      "MB/26-27/0001",
      "MB/26-27/0002",
      "MB/26-27/0003",
    ]);
    assert.equal(res.isContinuous, true);
    assert.equal(res.missingNumbers.length, 0);
    assert.equal(res.duplicateNumbers.length, 0);
  });

  it("detects missing gaps and duplicate numbers", () => {
    const res = reconcileInvoiceSequence([
      "MB/26-27/0001",
      "MB/26-27/0003",
      "MB/26-27/0003",
    ]);
    assert.equal(res.isContinuous, false);
    assert.deepEqual(res.missingNumbers, ["MB/26-27/0002"]);
    assert.deepEqual(res.duplicateNumbers, ["MB/26-27/0003"]);
  });
});
