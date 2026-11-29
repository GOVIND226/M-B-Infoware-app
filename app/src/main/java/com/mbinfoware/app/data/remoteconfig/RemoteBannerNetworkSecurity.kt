package com.mbinfoware.app.data.remoteconfig

import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * Typed [IOException] thrown when a remote banner HTTP request/response violates
 * M B Infoware's remote media security policy (insecure scheme, redirect, private/SSRF IP,
 * or oversized payload).
 */
class BannerSecurityException(
    val code: String,
    message: String
) : IOException("[$code] $message")

/**
 * Custom OkHttp [Dns] resolver that enforces public-host syntax and rejects any hostname
 * resolving to loopback, RFC 1918 private, link-local / cloud metadata (`169.254.169.254`),
 * CGNAT (`100.64.0.0/10`), multicast, reserved, IPv6 ULA (`fc00::/7`), or IPv4-mapped private IPs.
 *
 * If ANY resolved IP address for a hostname is non-public, the entire lookup fails closed to
 * mitigate dual-record DNS rebinding attacks.
 */
class SafeBannerDns(
    private val delegate: Dns = Dns.SYSTEM
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (!RemoteConfigValidator.isAllowedRemoteHost(hostname)) {
            throw UnknownHostException("Blocked disallowed remote banner hostname '$hostname'.")
        }
        val resolved = delegate.lookup(hostname)
        if (resolved.isEmpty()) {
            throw UnknownHostException("No IP addresses resolved for '$hostname'.")
        }
        for (address in resolved) {
            if (!RemoteConfigValidator.isAllowedRemoteIpAddress(address)) {
                throw UnknownHostException(
                    "Blocked remote banner DNS resolution for '$hostname' to non-public IP ${address.hostAddress}."
                )
            }
        }
        return resolved
    }
}

/**
 * Application interceptor enforcing:
 * 1. Strictly HTTPS-only requests (blocks `http://` and any non-HTTPS scheme).
 * 2. Optional public-hostname validation prior to connection.
 * 3. Hard rejection of all HTTP 3xx redirects (combined with `followRedirects(false)` and
 *    `followSslRedirects(false)` so Coil never follows redirects to HTTP or internal targets).
 */
internal class StrictHttpsAndNoRedirectInterceptor(
    private val validateHost: Boolean = true
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        if (!url.isHttps) {
            throw BannerSecurityException(
                code = "INSECURE_SCHEME",
                message = "Remote banner URL must use HTTPS (rejected scheme '${url.scheme}')."
            )
        }
        if (validateHost && !RemoteConfigValidator.isAllowedRemoteHost(url.host)) {
            throw BannerSecurityException(
                code = "DISALLOWED_HOST",
                message = "Remote banner host '${url.host}' is not an allowed public hostname."
            )
        }

        val response = chain.proceed(request)
        if (response.isRedirect || response.code in 300..399) {
            val statusCode = response.code
            response.close()
            throw BannerSecurityException(
                code = "REDIRECT_BLOCKED",
                message = "Remote banner redirects are forbidden (HTTP $statusCode)."
            )
        }
        return response
    }
}

/**
 * Network interceptor enforcing:
 * 1. Connected socket peer IP verification (anti-DNS-rebinding defense-in-depth at TCP connect time).
 * 2. Explicit 3xx redirect rejection at the wire level.
 * 3. Strict response payload ceiling via both `Content-Length` pre-check and streaming byte counting
 *    (protects against chunked/streaming response bombs with missing or spoofed `Content-Length`).
 */
internal class PeerIpAndResponseSizeNetworkInterceptor(
    private val maxResponseBytes: Long = RemoteBannerNetworkSecurity.MAX_BANNER_RESPONSE_BYTES,
    private val validatePeerIp: Boolean = true
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        if (validatePeerIp) {
            val peerAddress = chain.connection()?.route()?.socketAddress?.address
                ?: throw BannerSecurityException(
                    code = "MISSING_PEER_ADDRESS",
                    message = "Unable to verify connected peer IP address."
                )
            if (!RemoteConfigValidator.isAllowedRemoteIpAddress(peerAddress)) {
                throw BannerSecurityException(
                    code = "DISALLOWED_PEER_IP",
                    message = "Blocked connection to non-public peer IP ${peerAddress.hostAddress}."
                )
            }
        }

        val response = chain.proceed(chain.request())
        if (response.isRedirect || response.code in 300..399) {
            val statusCode = response.code
            response.close()
            throw BannerSecurityException(
                code = "REDIRECT_BLOCKED",
                message = "Remote banner redirects are forbidden (HTTP $statusCode)."
            )
        }

        val body = response.body ?: return response
        val declaredLength = body.contentLength()
        if (declaredLength > maxResponseBytes) {
            response.close()
            throw BannerSecurityException(
                code = "RESPONSE_TOO_LARGE",
                message = "Banner Content-Length ($declaredLength bytes) exceeds maximum allowed ($maxResponseBytes bytes)."
            )
        }

        val boundedBody = BoundedResponseBody(body, maxResponseBytes)
        return response.newBuilder()
            .body(boundedBody)
            .build()
    }
}

/**
 * Streaming [ResponseBody] wrapper that aborts reading immediately if the total bytes read
 * from the network exceed [maxBytes].
 */
private class BoundedResponseBody(
    private val delegate: ResponseBody,
    private val maxBytes: Long
) : ResponseBody() {

    private var cachedSource: BufferedSource? = null

    override fun contentType(): MediaType? = delegate.contentType()

    override fun contentLength(): Long = delegate.contentLength()

    override fun source(): BufferedSource {
        return cachedSource ?: object : ForwardingSource(delegate.source()) {
            private var totalBytesRead = 0L

            override fun read(sink: Buffer, byteCount: Long): Long {
                val bytesRead = super.read(sink, byteCount)
                if (bytesRead > 0L) {
                    totalBytesRead += bytesRead
                    if (totalBytesRead > maxBytes) {
                        throw BannerSecurityException(
                            code = "RESPONSE_TOO_LARGE",
                            message = "Streaming banner response exceeded maximum allowed size ($maxBytes bytes)."
                        )
                    }
                }
                return bytesRead
            }
        }.buffer().also { cachedSource = it }
    }

    override fun close() {
        delegate.close()
    }
}

/**
 * Factory for the hardened, dedicated OkHttpClient used exclusively by Coil for remote storefront banners.
 */
object RemoteBannerNetworkSecurity {
    const val MAX_BANNER_RESPONSE_BYTES = 5L * 1024L * 1024L // 5 MiB hard ceiling
    const val CONNECT_TIMEOUT_SECONDS = 10L
    const val READ_TIMEOUT_SECONDS = 10L
    const val WRITE_TIMEOUT_SECONDS = 10L
    const val CALL_TIMEOUT_SECONDS = 15L

    /**
     * Builds the production hardened [OkHttpClient] with:
     * - Redirects disabled (`followRedirects(false)`, `followSslRedirects(false)`) + explicit 3xx rejection
     * - HTTPS-only transport
     * - [SafeBannerDns] + connected peer IP anti-DNS-rebinding verification
     * - Bounded connect/read/write/call timeouts
     * - 5 MiB maximum response body enforcement (declared + streaming)
     */
    fun createProductionClient(
        maxResponseBytes: Long = MAX_BANNER_RESPONSE_BYTES
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .dns(SafeBannerDns())
            .addInterceptor(StrictHttpsAndNoRedirectInterceptor(validateHost = true))
            .addNetworkInterceptor(
                PeerIpAndResponseSizeNetworkInterceptor(
                    maxResponseBytes = maxResponseBytes,
                    validatePeerIp = true
                )
            )
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Test-only builder allowing local JVM `MockWebServer` TLS certificates and controlled
     * host/peer flags while exercising the exact production redirect, HTTPS-only, timeout,
     * and streaming payload-size interceptors.
     */
    internal fun createClientForTesting(
        sslSocketFactory: SSLSocketFactory? = null,
        trustManager: X509TrustManager? = null,
        dns: Dns? = null,
        maxResponseBytes: Long = MAX_BANNER_RESPONSE_BYTES,
        validateHost: Boolean = true,
        validatePeerIp: Boolean = true
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(StrictHttpsAndNoRedirectInterceptor(validateHost = validateHost))
            .addNetworkInterceptor(
                PeerIpAndResponseSizeNetworkInterceptor(
                    maxResponseBytes = maxResponseBytes,
                    validatePeerIp = validatePeerIp
                )
            )
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)

        if (dns != null) {
            builder.dns(dns)
        }
        if (sslSocketFactory != null && trustManager != null) {
            builder.sslSocketFactory(sslSocketFactory, trustManager)
        }
        return builder.build()
    }
}
