package kr.co.lgcns.dotori

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class ProbeTest {
    @Test fun preservesPrefixAndPort() {
        assertEquals("https://example.org:8443/guide/v1/health",
            endpoint(" https://example.org:8443/guide/ ", "/v1/health").toString())
        assertEquals("https://example.org/", endpoint("https://example.org", "").toString())
    }

    @Test fun blocksUnsafeAddresses() {
        listOf("http://host", "https://user:pass@host", "https://", "https://host?token=x",
            "https://host#fragment", "bad").forEach { assertNull(endpoint(it, "/")) }
        listOf("//other", "https://other", "../ops", "%2e%2e/ops", "?token=x", "\\other")
            .forEach { assertNull(endpoint("https://example.org", it)) }
    }

    @Test fun externalHealthOnly() {
        assertEquals("/v1/health", restoredPath(null))
        assertEquals("/v1/health", restoredPath("/actuator/health"))
        assertEquals("/other", restoredPath("/other"))
        assertNull(endpoint("https://example.org", "/actuator/health"))
        assertNull(endpoint("https://example.org/actuator/health", ""))
        assertNull(endpoint("https://example.org/actuator", "/health"))
    }

    @Test fun mapsErrors() {
        assertEquals(statusLabel(401), statusLabel(403))
        assertEquals("경로 확인 필요", statusLabel(404))
        assertEquals("서비스 이용 불가", statusLabel(503))
    }

    @Test fun getWithoutCredentialsAndNoRedirect() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse().setBody("""{"status":"UP"}"""))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/login"))
            server.enqueue(MockResponse().setResponseCode(401))
            fun runProbe() = Probe.execute(Probe.call(server.url("/guide/v1/health")))
            val result = runProbe()
            assertTrue(result.contains("HTTP 200 · 서버 정상 (UP)"))
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/guide/v1/health", request.path)
            assertNull(request.getHeader("Authorization"))
            assertTrue(runProbe().contains("HTTP 302"))
            assertTrue(runProbe().contains("HTTP 401"))
            server.enqueue(MockResponse().setBody("""{"status":"DOWN"}"""))
            server.enqueue(MockResponse().setBody("<html>proxy</html>"))
            server.enqueue(MockResponse().setResponseCode(503).setBody("""{"status":"UP"}"""))
            repeat(3) { assertTrue(runProbe().contains("상태 확인 실패")) }
            assertEquals(6, server.requestCount)
        }
    }
}
