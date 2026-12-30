package kr.co.lgcns.dotori.data.remote

import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import java.util.concurrent.TimeUnit

internal fun HttpUrl.internalHealth() = pathSegments.filter { it.isNotEmpty() }
    .zipWithNext().any { (a, b) -> a.equals("actuator", true) && b.equals("health", true) }

internal fun endpoint(base: String, path: String): HttpUrl? {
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

internal fun bearer(raw: String): String? = raw.trim().replace(Regex("(?i)^Bearer +"), "")
    .takeIf { Regex("[A-Za-z0-9_-]+[.][A-Za-z0-9_-]+[.][A-Za-z0-9_-]+").matches(it) }

internal class GuideTransport(private val connection: () -> Connection?) {
    // No default server, stored credential or automatic retry.
    fun newCall(route: String, body: RequestBody): Call? =
        // Screen requests need a typed, validated snapshot (3.5.2.3). Reject raw bodies here.
        if (route == "next") null else connection()?.let { client.newCall(it.request(route, body)) }

    class Connection private constructor(private val base: String, private val token: String) {
        companion object {
            fun create(base: String, raw: String): Connection? {
                if (endpoint(base, "/v1/guide/intent") == null) return null
                return Connection(base, bearer(raw) ?: return null)
            }
        }

        fun request(route: String, body: RequestBody): Request {
            require(route in setOf("intent", "next", "end"))
            val url = requireNotNull(endpoint(base, "/v1/guide/$route"))
            return Request.Builder().url(url).header("Authorization", "Bearer $token")
                .header("Cache-Control", "no-store").header("Accept", "application/json")
                .post(body).build()
        }

        /** C3 `getAppSupport`. 패키지 이름 모양이 아니면 묻지 않는다. */
        fun appSupport(packageName: String): Request? {
            if (packageName.length > 255 || !packageShape.matches(packageName)) return null
            val url = endpoint(base, "/v1/apps/$packageName") ?: return null
            return Request.Builder().url(url).header("Authorization", "Bearer $token")
                .header("Cache-Control", "no-store").header("Accept", "application/json")
                .get().build()
        }
    }

    companion object {
        private val packageShape = Regex("[A-Za-z][A-Za-z0-9_]*([.][A-Za-z][A-Za-z0-9_]*)*")
        val client: Call.Factory by lazy {
            OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .retryOnConnectionFailure(false).callTimeout(13, TimeUnit.SECONDS)
                .connectTimeout(5, TimeUnit.SECONDS).readTimeout(11, TimeUnit.SECONDS).build()
        }
    }
}
