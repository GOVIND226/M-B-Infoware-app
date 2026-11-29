package com.mbinfoware.app.data.remoteconfig

/**
 * Pure-Kotlin decision and state policy for loading remote promotional banner images via Coil.
 *
 * Enforces:
 * - Strict HTTPS-only URL gating before issuing any Coil image request
 * - Offline cache-only mode (reads memory/disk cache without hanging on network fetches)
 * - Clean fallback to branded solid/gradient banner surfaces on invalid URL, network error,
 *   decode failure, or offline cache miss
 */
sealed class BannerImageRenderDecision {
    data class FallbackOnly(val reason: String) : BannerImageRenderDecision()

    data class LoadWithFallback(
        val sanitizedUrl: String,
        val allowNetworkFetch: Boolean,
        val allowDiskCacheRead: Boolean,
        val allowDiskCacheWrite: Boolean,
        val allowMemoryCache: Boolean,
        val maxDecodeWidthPx: Int,
        val maxDecodeHeightPx: Int
    ) : BannerImageRenderDecision()
}

sealed class BannerImageLoadState {
    data object FallbackDefault : BannerImageLoadState()
    data class Loading(val url: String) : BannerImageLoadState()
    data class Loaded(val url: String) : BannerImageLoadState()
    data class FailedFallback(val url: String, val reason: String) : BannerImageLoadState()
}

object RemoteBannerImagePolicy {
    const val DISK_CACHE_DIR_NAME = "mb_infoware_remote_banners"
    const val DISK_CACHE_MAX_BYTES = 30L * 1024L * 1024L // 30 MB bounded disk cache
    const val MEMORY_CACHE_MAX_PERCENT = 0.15
    const val MAX_DECODE_WIDTH_PX = 1440
    const val MAX_DECODE_HEIGHT_PX = 720

    /**
     * Determines whether a remote banner URL should be requested via Coil and under what cache policies.
     */
    fun decide(rawImageUrl: String, isOffline: Boolean): BannerImageRenderDecision {
        val trimmed = rawImageUrl.trim()
        if (trimmed.isEmpty()) {
            return BannerImageRenderDecision.FallbackOnly("EMPTY_URL")
        }
        if (!RemoteConfigValidator.isValidOptionalHttpsUrl(trimmed)) {
            return BannerImageRenderDecision.FallbackOnly("INVALID_OR_INSECURE_URL")
        }

        return BannerImageRenderDecision.LoadWithFallback(
            sanitizedUrl = trimmed,
            allowNetworkFetch = !isOffline,
            allowDiskCacheRead = true,
            allowDiskCacheWrite = !isOffline,
            allowMemoryCache = true,
            maxDecodeWidthPx = MAX_DECODE_WIDTH_PX,
            maxDecodeHeightPx = MAX_DECODE_HEIGHT_PX
        )
    }

    /**
     * Maps a Coil painter outcome to an explicit [BannerImageLoadState] ensuring failures
     * and offline cache misses always settle into a clean fallback state.
     */
    fun resolveOutcome(
        decision: BannerImageRenderDecision,
        isLoading: Boolean,
        isSuccess: Boolean,
        errorMessage: String?
    ): BannerImageLoadState {
        return when (decision) {
            is BannerImageRenderDecision.FallbackOnly -> BannerImageLoadState.FallbackDefault
            is BannerImageRenderDecision.LoadWithFallback -> when {
                isSuccess -> BannerImageLoadState.Loaded(decision.sanitizedUrl)
                isLoading -> BannerImageLoadState.Loading(decision.sanitizedUrl)
                errorMessage != null -> BannerImageLoadState.FailedFallback(
                    url = decision.sanitizedUrl,
                    reason = errorMessage
                )
                !decision.allowNetworkFetch -> BannerImageLoadState.FailedFallback(
                    url = decision.sanitizedUrl,
                    reason = "OFFLINE_CACHE_MISS"
                )
                else -> BannerImageLoadState.FailedFallback(
                    url = decision.sanitizedUrl,
                    reason = "IMAGE_LOAD_FAILED"
                )
            }
        }
    }
}
