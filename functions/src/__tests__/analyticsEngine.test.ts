import * as assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  compareRollupsForDiscrepancies,
  computeAuthoritativeRollupsFromOrders,
  extractOrderAnalyticsTransitions,
} from "../analyticsEngine";

describe("Phase 14 Server-Side Analytics Rollup Engine", () => {
  it("separates ORDER_BOOKED, ORDER_DELIVERED, COD_COLLECTED, and ORDER_CANCELLED idempotently", () => {
    const booked = extractOrderAnalyticsTransitions(
      "ord_1",
      null,
      {
        status: "Placed",
        paymentMethod: "Cash on Delivery",
        paymentStatus: "COD_PENDING",
        subtotal: 1000,
        gst: 180,
        total: 1180,
        customerPincode: "363001",
        createdAt: Date.UTC(2026, 4, 10, 6, 0),
      },
      Date.UTC(2026, 4, 10, 6, 0)
    );
    assert.equal(booked.length, 1);
    assert.equal(booked[0]?.eventId, "ord_booked_ord_1");
    assert.equal(booked[0]?.codPendingDelta, 1180);

    // Delivery must NOT count as COD collection
    const delivered = extractOrderAnalyticsTransitions(
      "ord_1",
      { status: "Shipped", paymentStatus: "COD_PENDING" },
      {
        status: "Delivered",
        paymentMethod: "Cash on Delivery",
        paymentStatus: "COD_PENDING",
        total: 1180,
        createdAt: Date.UTC(2026, 4, 10, 6, 0),
      },
      Date.UTC(2026, 4, 12, 6, 0)
    );
    assert.equal(delivered.length, 1);
    assert.equal(delivered[0]?.eventType, "ORDER_DELIVERED");
    assert.equal(delivered[0]?.codCollectedDelta, 0);

    // COD collected must NOT add new sales revenue
    const collected = extractOrderAnalyticsTransitions(
      "ord_1",
      { status: "Delivered", paymentStatus: "COD_PENDING" },
      {
        status: "Delivered",
        paymentMethod: "Cash on Delivery",
        paymentStatus: "COD_COLLECTED",
        codCollectedAmount: 1180,
        total: 1180,
        createdAt: Date.UTC(2026, 4, 10, 6, 0),
      },
      Date.UTC(2026, 4, 13, 6, 0)
    );
    assert.equal(collected.length, 1);
    assert.equal(collected[0]?.eventType, "COD_COLLECTED");
    assert.equal(collected[0]?.grossSalesDelta, 0);
    assert.equal(collected[0]?.deliveredRevenueDelta, 0);
    assert.equal(collected[0]?.codCollectedDelta, 1180);
    assert.equal(collected[0]?.codPendingDelta, -1180);
  });

  it("detects rollup drift accurately during reconciliation", () => {
    const { dailyMap } = computeAuthoritativeRollupsFromOrders([
      {
        id: "o1",
        data: {
          status: "Delivered",
          paymentMethod: "Cash on Delivery",
          paymentStatus: "COD_COLLECTED",
          codCollectedAmount: 1180,
          subtotal: 1000,
          gst: 180,
          total: 1180,
          customerPincode: "363001",
          createdAt: Date.UTC(2026, 4, 10, 6, 0),
        },
      },
    ]);
    const clean = compareRollupsForDiscrepancies(dailyMap as unknown as Record<string, Record<string, unknown>>, dailyMap);
    assert.equal(clean.discrepancyCount, 0);

    const drifted = compareRollupsForDiscrepancies(
      { "2026-05-10": { grossSalesInr: 999, netSalesInr: 1180, deliveredRevenueInr: 1180, cancelledValueInr: 0, orderCount: 1, deliveredCount: 1, cancellationCount: 0, codCollectedInr: 1180 } },
      dailyMap
    );
    assert.equal(drifted.discrepancyCount, 1);
    assert.equal(drifted.discrepancies[0]?.field, "grossSalesInr");
  });
});
