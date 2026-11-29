package com.mbinfoware.app.security

import android.os.Build
import java.security.MessageDigest

/**
 * Lightweight device & hashing utility for security audit metadata.
 */
object SecurityVault {

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun currentDeviceLabel(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        val release = Build.VERSION.RELEASE.orEmpty()
        val label = "$manufacturer $model (Android $release)".trim()
        return label.take(110).ifBlank { "Android Device" }
    }
}
