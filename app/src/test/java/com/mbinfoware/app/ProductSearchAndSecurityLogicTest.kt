package com.mbinfoware.app

import com.mbinfoware.app.data.model.DefaultCatalogSeeds
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.buildProductSearchTokens
import com.mbinfoware.app.security.SecurityVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductSearchAndSecurityLogicTest {

    @Test
    fun buildProductSearchTokens_capsAt30AndIndexesWordsAndPrefixes() {
        val tokens = buildProductSearchTokens(
            name = "Canon PIXMA G3000 All-in-One Wireless MegaTank Printer",
            sku = "CN-PIXMA-G3000",
            category = "Printers",
            shortSpec = "Wi-Fi • Print/Scan/Copy • High Yield"
        )
        assertTrue(tokens.size <= 30)
        assertTrue(tokens.contains("canon"))
        assertTrue(tokens.contains("pixma"))
        assertTrue(tokens.contains("g3000"))
        assertTrue(tokens.contains("printers"))
        assertTrue(tokens.contains("cn"))
        assertTrue(tokens.contains("can"))
    }

    @Test
    fun defaultCatalogSeeds_satisfyAllFirestoreSchemaConstraints() {
        assertTrue(DefaultCatalogSeeds.products.isNotEmpty())
        for (p in DefaultCatalogSeeds.products) {
            assertTrue("Invalid docId: ${p.id}", InputValidators.isValidDocId(p.id))
            assertTrue(p.name.length in 2..120)
            assertEquals(p.name.lowercase(), p.nameLower)
            assertTrue(p.price in 1L..10_000_000L)
            assertTrue(p.mrp >= p.price)
            assertTrue(p.stock >= 0L)
            assertTrue(p.searchTokens.size <= 30)
            assertTrue(p.specs.size <= 12)
        }
    }

    @Test
    fun productMatchesSearchQuery_supportsMultiWordSkuAndCaseInsensitivity() {
        val canon = DefaultCatalogSeeds.products.first { it.id == "canon_pixma_g3000" }
        assertTrue(canon.matchesSearchQuery(""))
        assertTrue(canon.matchesSearchQuery("   "))
        assertTrue(canon.matchesSearchQuery("CANON"))
        assertTrue(canon.matchesSearchQuery("canon g3000"))
        assertTrue(canon.matchesSearchQuery("CN-PIXMA-G3000"))
        assertTrue(canon.matchesSearchQuery("wifi megatank"))
        assertFalse(canon.matchesSearchQuery("logitech mouse"))
        assertFalse(canon.matchesSearchQuery("canon dell"))
    }

    @Test
    fun sha256Hex_isDeterministic64CharHexWithAvalancheEffect() {
        val h1 = SecurityVault.sha256Hex("user123:0.50000,0.51000")
        val h2 = SecurityVault.sha256Hex("user123:0.50000,0.51000")
        val h3 = SecurityVault.sha256Hex("user123:0.50000,0.51001")

        assertEquals(64, h1.length)
        assertTrue(h1.matches(Regex("^[0-9a-f]{64}$")))
        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
    }

    @Test
    fun shouldEnforceWindowFlagSecure_alwaysTrueInReleaseAndRespectsToggleInDebug() {
        // Release build (!isDebugBuild): screenshot blocking is permanently locked ON regardless of user preference
        assertTrue(shouldEnforceWindowFlagSecure(isDebugBuild = false, debugToggleEnabled = false))
        assertTrue(shouldEnforceWindowFlagSecure(isDebugBuild = false, debugToggleEnabled = true))

        // Debug build (isDebugBuild): obeys developer testing toggle
        assertFalse(shouldEnforceWindowFlagSecure(isDebugBuild = true, debugToggleEnabled = false))
        assertTrue(shouldEnforceWindowFlagSecure(isDebugBuild = true, debugToggleEnabled = true))
    }
}
