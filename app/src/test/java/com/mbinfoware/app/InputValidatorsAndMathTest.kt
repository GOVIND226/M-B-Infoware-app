package com.mbinfoware.app

import com.mbinfoware.app.data.model.CartEntry
import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.DeliveryZone
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.PincodeServiceabilityStatus
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.ServiceAreaConfig
import com.mbinfoware.app.data.model.ServiceZoneEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputValidatorsAndMathTest {

    @Test
    fun emailValidation_acceptsValidAndRejectsMalformedOrWhitespace() {
        assertTrue(InputValidators.isValidEmail("customer@mbinfoware.in"))
        assertTrue(InputValidators.isValidEmail("  patadiagovind07@gmail.com  "))
        assertFalse(InputValidators.isValidEmail(""))
        assertFalse(InputValidators.isValidEmail("   "))
        assertFalse(InputValidators.isValidEmail("invalid@"))
        assertFalse(InputValidators.isValidEmail("@example.com"))
        assertFalse(InputValidators.isValidEmail("no-domain@localhost"))
        assertFalse(InputValidators.isValidEmail("a b@example.com"))
    }

    @Test
    fun phoneValidation_enforcesMinimumDigitsAndBounds() {
        assertTrue(InputValidators.isValidPhone("+91 9426218263"))
        assertTrue(InputValidators.isValidPhone("987654"))
        assertFalse(InputValidators.isValidPhone("      "))
        assertFalse(InputValidators.isValidPhone("------"))
        assertFalse(InputValidators.isValidPhone("12345"))
        assertFalse(InputValidators.isValidPhone("1".repeat(26)))

        assertTrue(InputValidators.isValidOptionalPhone(""))
        assertTrue(InputValidators.isValidOptionalPhone("   "))
        assertTrue(InputValidators.isValidOptionalPhone("+91 9876543210"))
        assertFalse(InputValidators.isValidOptionalPhone("123"))
    }

    @Test
    fun docIdValidation_blocksPathTraversalAndSpecialChars() {
        assertTrue(InputValidators.isValidDocId("canon_pixma_g3000"))
        assertTrue(InputValidators.isValidDocId("ORD-1001_A"))
        assertFalse(InputValidators.isValidDocId(""))
        assertFalse(InputValidators.isValidDocId("../users/victim"))
        assertFalse(InputValidators.isValidDocId("bad/slash"))
        assertFalse(InputValidators.isValidDocId("space id"))
        assertFalse(InputValidators.isValidDocId("a".repeat(129)))
    }

    @Test
    fun addressValidation_rejectsWhitespaceOnlyBypass() {
        assertTrue(
            InputValidators.isValidAddressInput(
                recipientName = "Rajesh Patel",
                phone = "9876543210",
                street = "Shop 55, Mega Mall",
                city = "Surendranagar",
                pincode = "363002"
            )
        )
        assertFalse(
            InputValidators.isValidAddressInput(
                recipientName = "   ",
                phone = "9876543210",
                street = "Shop 55, Mega Mall",
                city = "Surendranagar",
                pincode = "363002"
            )
        )
        assertFalse(
            InputValidators.isValidAddressInput(
                recipientName = "Rajesh",
                phone = "9876543210",
                street = "     ",
                city = "S",
                pincode = "363002"
            )
        )
    }

    @Test
    fun deliveryZoneAndScalableServiceAreaConfig_classifyAndExpandCitiesCorrectly() {
        for (pin in listOf("363001", "363002", "363020", "363030", "363035")) {
            assertEquals("Expected $pin to be EXPRESS_LOCAL", DeliveryZone.EXPRESS_LOCAL, InputValidators.classifyPincode(pin))
            assertTrue(ServiceAreaConfig.DEFAULT.isPincodeOrderable(pin))
        }
        // Outside pincodes blocked when strictZoneLock == true
        assertEquals(DeliveryZone.OUT_OF_SERVICE_AREA, InputValidators.classifyPincode("380001"))
        assertEquals(DeliveryZone.OUT_OF_SERVICE_AREA, InputValidators.classifyPincode("400001"))
        assertEquals(PincodeServiceabilityStatus.OUT_OF_ZONE, ServiceAreaConfig.DEFAULT.evaluatePincode("380001").status)

        // Multi-city expansion via prefix ("380" for Ahmedabad) or open courier mode (strictZoneLock = false)
        val expandedWithAhmedabad = ServiceAreaConfig.DEFAULT.copy(
            zones = ServiceAreaConfig.DEFAULT.zones + ServiceZoneEntry(
                id = "ahmedabad_city",
                cityOrAreaName = "Ahmedabad",
                pincodePrefixes = listOf("380"),
                etaBadge = "Next-Day Courier"
            )
        )
        assertTrue(expandedWithAhmedabad.isPincodeOrderable("380015"))
        assertFalse(expandedWithAhmedabad.isPincodeOrderable("400001"))

        val panIndiaOpen = ServiceAreaConfig.DEFAULT.copy(strictZoneLock = false)
        assertEquals(DeliveryZone.GUJARAT_COURIER, InputValidators.classifyPincode("380001", panIndiaOpen))
        assertEquals(DeliveryZone.PAN_INDIA_COURIER, InputValidators.classifyPincode("400001", panIndiaOpen))

        assertEquals(DeliveryZone.INVALID, InputValidators.classifyPincode("123"))
        assertEquals(DeliveryZone.INVALID, InputValidators.classifyPincode("000000"))

        assertTrue(InputValidators.isValidOptionalGstin(""))
        assertTrue(InputValidators.isValidOptionalGstin("   "))
        assertTrue(InputValidators.isValidOptionalGstin("24ABCDE1234F1Z5"))
        assertTrue(InputValidators.isValidOptionalGstin("24abcde1234f1z5"))
        assertFalse(InputValidators.isValidOptionalGstin("24XXXXX1234X1ZX")) // invalid: 5th group has 'X' instead of digit!
        assertFalse(InputValidators.isValidOptionalGstin("INVALID123"))
    }

    @Test
    fun checkoutQuoteContactValidators_enforceEnumsServiceableZonesAndLengths() {
        assertTrue(
            InputValidators.isValidCheckoutInput(
                customerName = "Rajesh",
                customerEmail = "rajesh@example.com",
                customerPhone = "9876543210",
                customerAddress = "Shop 55, Mega Mall",
                customerCity = "Ratanpar",
                customerPincode = "363020",
                paymentMethod = "Cash on Delivery"
            )
        )
        // Out-of-zone pincode blocked at checkout while strictZoneLock == true
        assertFalse(
            InputValidators.isValidCheckoutInput(
                customerName = "Rajesh",
                customerEmail = "rajesh@example.com",
                customerPhone = "9876543210",
                customerAddress = "CG Road",
                customerCity = "Ahmedabad",
                customerPincode = "380009",
                paymentMethod = "Cash on Delivery"
            )
        )
        assertFalse(
            InputValidators.isValidCheckoutInput(
                customerName = "Rajesh",
                customerEmail = "rajesh@example.com",
                customerPhone = "9876543210",
                customerAddress = "Shop 55, Mega Mall",
                customerCity = "Surendranagar",
                customerPincode = "363002",
                paymentMethod = "UPI Instant Pay"
            )
        )
        assertFalse(
            InputValidators.isValidCheckoutInput(
                customerName = "Rajesh",
                customerEmail = "rajesh@example.com",
                customerPhone = "9876543210",
                customerAddress = "Shop 55, Mega Mall",
                customerCity = "Surendranagar",
                customerPincode = "363002",
                paymentMethod = "Card / NetBanking"
            )
        )

        assertTrue(InputValidators.isValidQuoteInput("Rajesh", "r@example.com", "9876543210", 5L))
        assertFalse(InputValidators.isValidQuoteInput("Rajesh", "r@example.com", "9876543210", 0L))
        assertFalse(InputValidators.isValidQuoteInput("Rajesh", "r@example.com", "9876543210", 5001L))

        assertTrue(InputValidators.isValidContactInput("Rajesh", "r@example.com", "9876543210", "AMC", "Need printer AMC quote"))
        assertFalse(InputValidators.isValidContactInput("Rajesh", "r@example.com", "9876543210", "A", "Need printer AMC quote"))
        assertFalse(InputValidators.isValidContactInput("Rajesh", "r@example.com", "9876543210", "AMC", "Hi"))

        assertTrue(InputValidators.isValidReviewInput("Rajesh Patel", 5L, "Very fast delivery and genuine HP toner!"))
        assertFalse(InputValidators.isValidReviewInput("   ", 5L, "Very fast delivery!"))
        assertFalse(InputValidators.isValidReviewInput("Rajesh", 0L, "Very fast delivery!"))
        assertFalse(InputValidators.isValidReviewInput("Rajesh", 6L, "Very fast delivery!"))
        assertFalse(InputValidators.isValidReviewInput("Rajesh", 4L, "ok"))
        assertFalse(InputValidators.isValidReviewInput("Rajesh", 4L, "   "))
    }

    @Test
    fun orderTotals_reverseExtractsExactInclusiveGstWithoutExceedingListedPriceOrViolatingFirestoreRules() {
        // Empty cart
        val emptyTotals = InputValidators.calculateOrderTotals(emptyList())
        assertEquals(0L, emptyTotals.grossItemsTotal)
        assertEquals(0L, emptyTotals.subtotal)
        assertEquals(0L, emptyTotals.gst)
        assertEquals(0L, emptyTotals.shipping)
        assertEquals(0L, emptyTotals.total)
        assertEquals(0L, emptyTotals.itemsCount)

        // Dell 65W Adapter (₹2,899 GST-inclusive): taxable ₹2,457 + GST ₹442 = ₹2,899 + ₹149 shipping = ₹3,048
        val lowCart = listOf(
            CartEntry(productId = "dell_65w", price = 2899L, mrp = 3699L, quantity = 1L)
        )
        val lowTotals = InputValidators.calculateOrderTotals(lowCart)
        assertEquals(2899L, lowTotals.grossItemsTotal)
        assertEquals(2457L, lowTotals.subtotal)
        assertEquals(442L, lowTotals.gst)
        assertEquals(221L, lowTotals.cgst)
        assertEquals(221L, lowTotals.sgst)
        assertEquals(149L, lowTotals.shipping)
        assertEquals(3048L, lowTotals.total)
        assertEquals(1L, lowTotals.itemsCount)

        // Logitech MX Master 3S (₹8,495 GST-inclusive, MRP ₹9,995): taxable ₹7,199 >= ₹5,000 -> FREE shipping -> ₹8,495!
        val mxCart = listOf(
            CartEntry(productId = "logitech_mx_master_3s", price = 8495L, mrp = 9995L, quantity = 1L)
        )
        val mxTotals = InputValidators.calculateOrderTotals(mxCart)
        assertEquals(8495L, mxTotals.grossItemsTotal)
        assertEquals(7199L, mxTotals.subtotal)
        assertEquals(1296L, mxTotals.gst)
        assertEquals(0L, mxTotals.shipping)
        assertEquals(8495L, mxTotals.total)
        assertTrue("Final total must never exceed MRP when shipping is free", mxTotals.total <= 9995L)

        // Every catalog seed product + edge amounts MUST satisfy Firestore's strict 18% GST & total equation!
        val testGrossPrices = DefaultCatalogSeeds.products.map { it.price } +
            listOf(99L, 499L, 2899L, 4999L, 5900L, 13499L, 21999L, 123456L)
        for (gross in testGrossPrices) {
            val totals = InputValidators.calculateOrderTotals(listOf(CartEntry(price = gross, mrp = gross, quantity = 1L)))
            assertTrue(
                "Firestore GST rule check failed for gross=$gross (subtotal=${totals.subtotal}, gst=${totals.gst})",
                (totals.subtotal * 18 - 50) <= totals.gst * 100 && totals.gst * 100 <= (totals.subtotal * 18 + 50)
            )
            assertEquals(totals.subtotal + totals.gst + totals.shipping, totals.total)
            assertEquals(totals.gst, totals.cgst + totals.sgst)
        }
    }

    @Test
    fun productDiscountPercent_handlesZeroMrpAndValidDiscounts() {
        val normal = Product(price = 13499L, mrp = 15999L)
        assertEquals(15, normal.discountPercent)

        val zeroMrp = Product(price = 0L, mrp = 0L)
        assertEquals(0, zeroMrp.discountPercent)

        val noDiscount = Product(price = 5000L, mrp = 5000L)
        assertEquals(0, noDiscount.discountPercent)
    }
}
