package kr.co.lgcns.dotori

import com.google.gson.JsonParser
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

const val HEALTH_PATH = "/v1/health"

fun restoredPath(saved: String?): String = when {
    saved == null || saved.trim().trim('/').equals("actuator/health", true) -> HEALTH_PATH
    else -> saved
}

private fun HttpUrl.internalHealth() = pathSegments.filter { it.isNotEmpty() }
    .zipWithNext().any { (a, b) -> a.equals("actuator", true) && b.equals("health", true) }

fun endpoint(base: String, path: String): HttpUrl? {
    val host = base.trim().trimEnd('/')
    val route = path.trim()
    if (!host.startsWith("https://", ignoreCase = true) || route.startsWith("//") ||
        "://" in route || '@' in host || (host + route).any { it.isWhitespace() || it in "?#\\%" }
    ) return null
    val full = host + "/" + route.removePrefix("/")
    if (full.split('/').any { it == "." || it == ".." }) return null
    val parsed = host.toHttpUrlOrNull() ?: return null
    return full.toHttpUrlOrNull()?.takeIf { it.host == parsed.host && it.port == parsed.port && !it.internalHealth() }
}

// NetworkPoC GuideNet.mapStatus, with routing and redirect diagnostics.
fun statusLabel(code: Int) = when (code) {
    in 200..299 -> "응답 수신"
    in 300..399 -> "리디렉션 중단"
    400 -> "잘못된 요청"
    401, 403 -> "인증 또는 권한 필요"
    404 -> "경로 확인 필요"
    405 -> "GET 미지원"
    429 -> "요청 한도 초과"
    503 -> "서비스 이용 불가"
    in 500..599 -> "서버 오류"
    else -> "응답 확인 필요"
}

object Probe {
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(5, TimeUnit.SECONDS).callTimeout(10, TimeUnit.SECONDS)
        .build()

    fun call(url: HttpUrl) = client.newCall(
        Request.Builder().url(url.also { require(!it.internalHealth()) }).header("Accept", "application/json")
            .header("Cache-Control", "no-cache").get().build()
    )

    fun execute(call: okhttp3.Call): String {
        val start = System.nanoTime()
        val result = try {
            call.execute().use { response ->
                val preview = response.peekBody(4097).string()
                val body = preview.take(4096).ifBlank { "본문 없음" }
                val health = call.request().url.encodedPath.trimEnd('/').endsWith(HEALTH_PATH)
                val label = when {
                    !health -> statusLabel(response.code)
                    response.code != 200 -> statusLabel(response.code) + " · 상태 확인 실패"
                    preview.length <= 4096 && runCatching {
                        JsonParser.parseString(preview).asJsonObject.get("status")?.asString == "UP"
                    }.getOrDefault(false) -> "서버 정상 (UP)"
                    else -> "상태 확인 실패 · status 값과 JSON 본문 확인"
                }
                "HTTP ${response.code} · $label\n\n" +
                    body + if (preview.length > 4096) "…" else ""
            }
        } catch (e: IOException) {
            when (e) {
                is SSLException -> "TLS 인증서 또는 보안 연결 확인 필요"
                is UnknownHostException -> "도메인 또는 네트워크 확인 필요"
                is InterruptedIOException -> "응답 시간 초과"
                else -> "연결 실패 · 인터넷과 서버 포트 확인 필요"
            }
        }
        return "${(System.nanoTime() - start) / 1_000_000} ms · $result"
    }
}
