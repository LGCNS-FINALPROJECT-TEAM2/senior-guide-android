package kr.co.lgcns.dotori

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class ProbeTest {
    @Test fun preservesPrefixAndPort() {
        assertEquals("https://example.org:8443/guide/actuator/health",
            endpoint(" https://example.org:8443/guide/ ", "/actuator/health").toString())
        assertEquals("https://example.org/", endpoint("https://example.org", "").toString())
    }

    @Test fun blocksUnsafeAddresses() {
        listOf("http://host", "https://user:pass@host", "https://", "https://host?token=x",
            "https://host#fragment", "bad").forEach { assertNull(endpoint(it, "/")) }
        listOf("//other", "https://other", "../ops", "%2e%2e/ops", "?token=x", "\\other")
            .forEach { assertNull(endpoint("https://example.org", it)) }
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
            fun runProbe() = Probe.execute(Probe.call(server.url("/guide/actuator/health")))
            val result = runProbe()
            assertTrue(result.contains("HTTP 200") && result.contains("UP"))
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/guide/actuator/health", request.path)
            assertNull(request.getHeader("Authorization"))
            assertTrue(runProbe().contains("HTTP 302"))
            assertTrue(runProbe().contains("HTTP 401"))
            assertEquals(3, server.requestCount)
        }
    }
}
