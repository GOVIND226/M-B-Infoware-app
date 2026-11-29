package com.mbinfoware.app

import com.mbinfoware.app.data.model.CartEntry
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.Product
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

        // Optional phone permits blank, rejects malformed non-blank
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
    fun checkoutServiceQuoteContactValidators_enforceEnumsAndLengths() {
        assertTrue(
            InputValidators.isValidCheckoutInput(
                customerName = "Rajesh",
                customerEmail = "rajesh@example.com",
                customerPhone = "9876543210",
                customerAddress = "Shop 55, Mega Mall",
                customerCity = "Surendranagar",
                customerPincode = "363002",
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

        assertTrue(
            InputValidators.isValidServiceTicketInput(
                customerName = "Rajesh",
                phone = "9876543210",
                email = "rajesh@example.com",
                deviceModel = "HP M1005",
                issueDescription = "Paper jam on feeder roller",
                priority = "Urgent"
            )
        )
        assertFalse(
            InputValidators.isValidServiceTicketInput(
                customerName = "Rajesh",
                phone = "9876543210",
                email = "rajesh@example.com",
                deviceModel = "HP M1005",
                issueDescription = "    ",
                priority = "Urgent"
            )
        )
        assertFalse(
            InputValidators.isValidServiceTicketInput(
                customerName = "Rajesh",
                phone = "9876543210",
                email = "rajesh@example.com",
                deviceModel = "HP M1005",
                issueDescription = "Paper jam on feeder roller",
                priority = "SuperUrgent"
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
    fun orderTotals_calculatesExactGstAndShippingThreshold() {
        // Empty cart
        val emptyTotals = InputValidators.calculateOrderTotals(emptyList())
        assertEquals(0L, emptyTotals.subtotal)
        assertEquals(0L, emptyTotals.gst)
        assertEquals(0L, emptyTotals.shipping)
        assertEquals(0L, emptyTotals.total)
        assertEquals(0L, emptyTotals.itemsCount)

        // Below ₹5,000 threshold -> ₹149 shipping + 18% GST
        val lowCart = listOf(
            CartEntry(productId = "dell_65w", price = 2899L, mrp = 3699L, quantity = 1L)
        )
        val lowTotals = InputValidators.calculateOrderTotals(lowCart)
        assertEquals(2899L, lowTotals.subtotal)
        assertEquals(522L, lowTotals.gst)
        assertEquals(149L, lowTotals.shipping)
        assertEquals(3570L, lowTotals.total)
        assertEquals(1L, lowTotals.itemsCount)

        // At exact ₹5,000 threshold -> FREE shipping + 18% GST
        val boundaryCart = listOf(
            CartEntry(productId = "item_a", price = 2500L, mrp = 3000L, quantity = 2L)
        )
        val boundaryTotals = InputValidators.calculateOrderTotals(boundaryCart)
        assertEquals(5000L, boundaryTotals.subtotal)
        assertEquals(900L, boundaryTotals.gst)
        assertEquals(0L, boundaryTotals.shipping)
        assertEquals(5900L, boundaryTotals.total)
        assertEquals(2L, boundaryTotals.itemsCount)

        // Verify Firestore rule GST rounding formula holds for every test subtotal
        for (subtotal in listOf(1L, 99L, 499L, 2899L, 4999L, 5000L, 13499L, 21999L, 123456L)) {
            val totals = InputValidators.calculateOrderTotals(listOf(CartEntry(price = subtotal, mrp = subtotal, quantity = 1L)))
            assertTrue(
                "GST check failed for subtotal=$subtotal",
                (subtotal * 18 - 50) <= totals.gst * 100 && totals.gst * 100 <= (subtotal * 18 + 50)
            )
            assertEquals(totals.subtotal + totals.gst + totals.shipping, totals.total)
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
