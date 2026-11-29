package com.mbinfoware.app.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.mbinfoware.app.data.remoteconfig.BannerImageLoadState
import com.mbinfoware.app.data.remoteconfig.BannerImageRenderDecision
import com.mbinfoware.app.data.remoteconfig.RemoteBannerImagePolicy
import com.mbinfoware.app.data.remoteconfig.RemoteBannerNetworkSecurity
import java.io.File

/**
 * Factory for a hardened, disk-and-memory cached Coil [ImageLoader] dedicated to remote storefront banners.
 *
 * Security & offline properties:
 * - Dedicated [RemoteBannerNetworkSecurity.createProductionClient] OkHttpClient:
 *   redirects disabled & rejected, HTTPS-only, DNS + connected peer IP SSRF protection,
 *   bounded timeouts, and 5 MiB max response size enforcement.
 * - `.respectCacheHeaders(false)` so previously fetched banners remain displayable offline even
 *   after CDN `Cache-Control` freshness windows expire.
 */
object RemoteBannerImageLoaderFactory {
    @Volatile
    private var cachedLoader: ImageLoader? = null

    fun getOrCreate(context: Context): ImageLoader {
        return cachedLoader ?: synchronized(this) {
            cachedLoader ?: buildLoader(context.applicationContext).also { cachedLoader = it }
        }
    }

    private fun buildLoader(appContext: Context): ImageLoader {
        return ImageLoader.Builder(appContext)
            .okHttpClient { RemoteBannerNetworkSecurity.createProductionClient() }
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(RemoteBannerImagePolicy.MEMORY_CACHE_MAX_PERCENT)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(appContext.cacheDir, RemoteBannerImagePolicy.DISK_CACHE_DIR_NAME))
                    .maxSizeBytes(RemoteBannerImagePolicy.DISK_CACHE_MAX_BYTES)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }
}

/**
 * Reusable Coil-powered remote banner image component (ready for Stage 3 integration).
 *
 * Guarantees:
 * - Only loads validated public-host HTTPS URLs ([RemoteBannerImagePolicy]).
 * - Uses hardened OkHttpClient (no redirects, no private/loopback SSRF, bounded timeouts & 5 MiB cap).
 * - Reads cached images when offline without blocking on network timeouts or expired cache headers.
 * - Seamlessly renders [fallbackContent] whenever URL is empty/invalid, while loading,
 *   or if image fetching/decoding fails.
 */
@Composable
fun RemoteBannerImage(
    imageUrl: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    isOffline: Boolean = false,
    contentScale: ContentScale = ContentScale.Crop,
    onStateChanged: ((BannerImageLoadState) -> Unit)? = null,
    fallbackContent: @Composable () -> Unit
) {
    val context = LocalContext.current
    val decision = remember(imageUrl, isOffline) {
        RemoteBannerImagePolicy.decide(rawImageUrl = imageUrl, isOffline = isOffline)
    }

    when (decision) {
        is BannerImageRenderDecision.FallbackOnly -> {
            LaunchedEffect(decision) {
                onStateChanged?.invoke(BannerImageLoadState.FallbackDefault)
            }
            Box(modifier = modifier.testTag("remote_banner_fallback")) {
                fallbackContent()
            }
        }
        is BannerImageRenderDecision.LoadWithFallback -> {
            val imageLoader = remember(context) {
                RemoteBannerImageLoaderFactory.getOrCreate(context)
            }
            val request = remember(decision) {
                ImageRequest.Builder(context)
                    .data(decision.sanitizedUrl)
                    .size(decision.maxDecodeWidthPx, decision.maxDecodeHeightPx)
                    .memoryCachePolicy(if (decision.allowMemoryCache) CachePolicy.ENABLED else CachePolicy.DISABLED)
                    .diskCachePolicy(
                        when {
                            decision.allowDiskCacheRead && decision.allowDiskCacheWrite -> CachePolicy.ENABLED
                            decision.allowDiskCacheRead -> CachePolicy.READ_ONLY
                            else -> CachePolicy.DISABLED
                        }
                    )
                    .networkCachePolicy(if (decision.allowNetworkFetch) CachePolicy.ENABLED else CachePolicy.DISABLED)
                    .crossfade(true)
                    .build()
            }

            SubcomposeAsyncImage(
                model = request,
                imageLoader = imageLoader,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = modifier.testTag("remote_banner_image"),
                onLoading = {
                    onStateChanged?.invoke(BannerImageLoadState.Loading(decision.sanitizedUrl))
                },
                onSuccess = {
                    onStateChanged?.invoke(BannerImageLoadState.Loaded(decision.sanitizedUrl))
                },
                onError = { errState ->
                    val errMsg = errState.result.throwable.message ?: errState.result.throwable::class.java.simpleName
                    onStateChanged?.invoke(
                        RemoteBannerImagePolicy.resolveOutcome(
                            decision = decision,
                            isLoading = false,
                            isSuccess = false,
                            errorMessage = errMsg
                        )
                    )
                },
                loading = {
                    Box(modifier = Modifier.fillMaxSize()) {
                        fallbackContent()
                    }
                },
                success = {
                    SubcomposeAsyncImageContent()
                },
                error = {
                    Box(modifier = Modifier.fillMaxSize()) {
                        fallbackContent()
                    }
                }
            )
        }
    }
}
