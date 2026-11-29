package com.mbinfoware.app.remoteconfig

import com.mbinfoware.app.data.remoteconfig.BannerSecurityException
import com.mbinfoware.app.data.remoteconfig.RemoteBannerNetworkSecurity
import com.mbinfoware.app.data.remoteconfig.SafeBannerDns
import okhttp3.Dns
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class RemoteBannerNetworkSecurityTest {

    private data class TlsTestFixture(
        val httpsServer: MockWebServer,
        val clientCertificates: HandshakeCertificates,
        val hostname: String
    ) {
        fun close() {
            httpsServer.shutdown()
        }
    }

    private fun fixedDns(addresses: List<InetAddress>): Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = addresses
    }

    /**
     * Spins up a real local TLS [MockWebServer] with a valid self-signed certificate for
     * `cdn.mbinfoware.test` (a valid public-syntax domain) mapped via custom test DNS to loopback.
     */
    private fun startTlsServer(hostname: String = "cdn.mbinfoware.test"): TlsTestFixture {
        val heldCert = HeldCertificate.Builder()
            .addSubjectAlternativeName(hostname)
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .commonName(hostname)
            .build()
        val serverCertificates = HandshakeCertificates.Builder()
            .heldCertificate(heldCert)
            .build()
        val clientCertificates = HandshakeCertificates.Builder()
            .addTrustedCertificate(heldCert.certificate)
            .build()

        val server = MockWebServer()
        server.useHttps(serverCertificates.sslSocketFactory(), tunnelProxy = false)
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        return TlsTestFixture(server, clientCertificates, hostname)
    }

    @Test
    fun hardenedClient_rejectsHttpsToHttpRedirectAndNeverContactsHttpTarget() {
        val tls = startTlsServer()
        val cleartextTarget = MockWebServer()
        cleartextTarget.start(InetAddress.getByName("127.0.0.1"), 0)

        try {
            val redirectTargetUrl = cleartextTarget.url("/leaked-banner.png").toString()
            tls.httpsServer.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .addHeader("Location", redirectTargetUrl)
            )
            cleartextTarget.enqueue(MockResponse().setResponseCode(200).setBody("SHOULD_NEVER_BE_FETCHED"))

            val client = RemoteBannerNetworkSecurity.createClientForTesting(
                sslSocketFactory = tls.clientCertificates.sslSocketFactory(),
                trustManager = tls.clientCertificates.trustManager,
                dns = fixedDns(listOf(InetAddress.getByName("127.0.0.1"))),
                validateHost = true,
                validatePeerIp = false // allow local MockWebServer socket to test redirect interceptor
            )

            val request = Request.Builder()
                .url("https://${tls.hostname}:${tls.httpsServer.port}/banner.webp")
                .build()

            try {
                client.newCall(request).execute().use {
                    fail("Expected BannerSecurityException for HTTPS->HTTP 302 redirect")
                }
            } catch (e: BannerSecurityException) {
                assertEquals("REDIRECT_BLOCKED", e.code)
            }

            // Confirm the cleartext HTTP server was NEVER contacted!
            assertEquals(0, cleartextTarget.requestCount)
        } finally {
            tls.close()
            cleartextTarget.shutdown()
        }
    }

    @Test
    fun hardenedClient_rejectsHttpsToPrivateIpAndMetadataRedirects() {
        val tls = startTlsServer()
        try {
            val dangerousTargets = listOf(
                301 to "https://127.0.0.1/internal-admin.png",
                302 to "https://169.254.169.254/latest/meta-data/",
                307 to "https://192.168.1.1/router.png",
                308 to "https://cdn.mbinfoware.test/other.webp"
            )

            val client = RemoteBannerNetworkSecurity.createClientForTesting(
                sslSocketFactory = tls.clientCertificates.sslSocketFactory(),
                trustManager = tls.clientCertificates.trustManager,
                dns = fixedDns(listOf(InetAddress.getByName("127.0.0.1"))),
                validateHost = true,
                validatePeerIp = false
            )

            for ((code, location) in dangerousTargets) {
                tls.httpsServer.enqueue(
                    MockResponse()
                        .setResponseCode(code)
                        .addHeader("Location", location)
                )
                val req = Request.Builder()
                    .url("https://${tls.hostname}:${tls.httpsServer.port}/redirect-$code.webp")
                    .build()
                try {
                    client.newCall(req).execute().use {
                        fail("Expected BannerSecurityException for HTTP $code redirect to $location")
                    }
                } catch (e: BannerSecurityException) {
                    assertEquals("REDIRECT_BLOCKED", e.code)
                }
            }
        } finally {
            tls.close()
        }
    }

    @Test
    fun hardenedClient_rejectsCleartextHttpAndPrivateHostRequestsBeforeConnection() {
        val productionClient = RemoteBannerNetworkSecurity.createProductionClient()

        val httpReq = Request.Builder().url("http://cdn.mbinfoware.in/banner.png").build()
        try {
            productionClient.newCall(httpReq).execute().use {
                fail("Expected INSECURE_SCHEME for HTTP request")
            }
        } catch (e: BannerSecurityException) {
            assertEquals("INSECURE_SCHEME", e.code)
        }

        val disallowedHosts = listOf(
            "https://127.0.0.1/banner.png",
            "https://10.0.0.5/banner.png",
            "https://169.254.169.254/latest/meta-data/",
            "https://localhost/banner.png",
            "https://printer.local/banner.png",
            "https://metadata.google.internal/v1/"
        )
        for (url in disallowedHosts) {
            try {
                productionClient.newCall(Request.Builder().url(url).build()).execute().use {
                    fail("Expected DISALLOWED_HOST for $url")
                }
            } catch (e: BannerSecurityException) {
                assertEquals("DISALLOWED_HOST", e.code)
            }
        }
    }

    @Test
    fun safeBannerDnsAndPeerIpInterceptor_blockDnsRebindingAndPrivateIps() {
        val blockedCases = listOf(
            "loopback" to listOf(InetAddress.getByName("127.0.0.1")),
            "rfc1918" to listOf(InetAddress.getByName("10.1.2.3")),
            "metadata" to listOf(InetAddress.getByName("169.254.169.254")),
            "cgnat" to listOf(InetAddress.getByName("100.64.0.10")),
            "ipv6_ula" to listOf(InetAddress.getByName("fd00::1")),
            "ipv4_mapped_loopback" to listOf(
                InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 127, 0, 0, 1))
            ),
            // Dual-record DNS rebinding: one public IP + one loopback IP -> entire lookup must fail closed!
            "dual_record_rebinding" to listOf(
                InetAddress.getByName("142.250.185.78"),
                InetAddress.getByName("127.0.0.1")
            )
        )

        for ((label, resolvedAddresses) in blockedCases) {
            val dns = SafeBannerDns(delegate = fixedDns(resolvedAddresses))
            try {
                dns.lookup("cdn.mbinfoware.in")
                fail("Expected SafeBannerDns to block $label ($resolvedAddresses)")
            } catch (_: UnknownHostException) {
                // Expected fail-closed rejection
            }
        }

        // Legitimate public IP passes SafeBannerDns
        val publicIp = InetAddress.getByName("142.250.185.78")
        val okDns = SafeBannerDns(delegate = fixedDns(listOf(publicIp)))
        assertEquals(listOf(publicIp), okDns.lookup("cdn.mbinfoware.in"))

        // Defense-in-depth: even if a rogue DNS bypassed SafeBannerDns and connected to 127.0.0.1,
        // PeerIpAndResponseSizeNetworkInterceptor blocks the connected loopback peer IP!
        val tls = startTlsServer()
        try {
            tls.httpsServer.enqueue(MockResponse().setResponseCode(200).setBody("secret"))
            val peerCheckedClient = RemoteBannerNetworkSecurity.createClientForTesting(
                sslSocketFactory = tls.clientCertificates.sslSocketFactory(),
                trustManager = tls.clientCertificates.trustManager,
                dns = fixedDns(listOf(InetAddress.getByName("127.0.0.1"))),
                validateHost = true,
                validatePeerIp = true
            )
            try {
                peerCheckedClient.newCall(
                    Request.Builder().url("https://${tls.hostname}:${tls.httpsServer.port}/banner.webp").build()
                ).execute().use {
                    fail("Expected DISALLOWED_PEER_IP when connected peer is 127.0.0.1")
                }
            } catch (e: BannerSecurityException) {
                assertEquals("DISALLOWED_PEER_IP", e.code)
            }
        } finally {
            tls.close()
        }
    }

    @Test
    fun hardenedClient_rejectsOversizedDeclaredAndChunkedResponsesAndAllowsValidBanner() {
        val tls = startTlsServer()
        val maxBytes = 64L * 1024L // 64 KiB cap for fast deterministic test execution
        try {
            val client = RemoteBannerNetworkSecurity.createClientForTesting(
                sslSocketFactory = tls.clientCertificates.sslSocketFactory(),
                trustManager = tls.clientCertificates.trustManager,
                dns = fixedDns(listOf(InetAddress.getByName("127.0.0.1"))),
                maxResponseBytes = maxBytes,
                validateHost = true,
                validatePeerIp = false
            )

            // 1. Oversized declared Content-Length (> 64 KiB) rejected immediately
            val oversizedBytes = ByteArray((maxBytes + 1024L).toInt()) { 0x42 }
            tls.httpsServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "image/webp")
                    .setBody(Buffer().write(oversizedBytes))
            )
            try {
                client.newCall(
                    Request.Builder().url("https://${tls.hostname}:${tls.httpsServer.port}/huge-cl.webp").build()
                ).execute().use {
                    fail("Expected RESPONSE_TOO_LARGE for oversized Content-Length")
                }
            } catch (e: BannerSecurityException) {
                assertEquals("RESPONSE_TOO_LARGE", e.code)
            }

            // 2. Oversized chunked response (no Content-Length header!) aborted mid-stream by BoundedResponseBody
            tls.httpsServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "image/webp")
                    .setChunkedBody(Buffer().write(oversizedBytes), 8192)
            )
            try {
                client.newCall(
                    Request.Builder().url("https://${tls.hostname}:${tls.httpsServer.port}/huge-chunked.webp").build()
                ).execute().use { resp ->
                    resp.body!!.bytes()
                    fail("Expected RESPONSE_TOO_LARGE while reading oversized chunked stream")
                }
            } catch (e: BannerSecurityException) {
                assertEquals("RESPONSE_TOO_LARGE", e.code)
            }

            // 3. Valid small HTTPS banner succeeds cleanly
            val validPayload = ByteArray(1024) { 0x1A }
            tls.httpsServer.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "image/webp")
                    .setBody(Buffer().write(validPayload))
            )
            client.newCall(
                Request.Builder().url("https://${tls.hostname}:${tls.httpsServer.port}/valid.webp").build()
            ).execute().use { resp ->
                assertTrue(resp.isSuccessful)
                assertEquals(1024, resp.body!!.bytes().size)
            }
        } finally {
            tls.close()
        }
    }
}
