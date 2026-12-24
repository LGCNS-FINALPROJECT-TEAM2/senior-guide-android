package kr.co.lgcns.dotori.data.remote

import java.io.IOException
import java.util.UUID
import kr.co.lgcns.dotori.BuildConfig
import okhttp3.Call
import okhttp3.Request

internal const val RAIL_PACKAGE = "com.korail.talk"

// Only the comparison result leaves this check. Never install or persist a downloaded map.
internal sealed interface MapResult {
    data class Match(val packageName: String, val installedVersion: String, val revision: Long,
        val screens: Int, val edges: Int) : MapResult
    data class HttpError(val code: Int, val file: Boolean) : MapResult
    enum class Failure : MapResult { NO_APP, NO_MAP, INVALID, WRONG_REVISION, UNSUPPORTED, NETWORK, HEADERS, CANCELLED }
}

internal class RailMapCheck(
    private val base: String,
    private val credential: String,
    private val calls: Call.Factory = GuideTransport.client,
) {
    @Volatile private var active: Call? = null
    @Volatile private var cancelled = false
    var fileStage = false
        private set

    fun cancel() {
        cancelled = true
        active?.cancel()
    }

    fun run(version: String?): MapResult {
        if (cancelled) return MapResult.Failure.CANCELLED
        fileStage = false
        if (version.isNullOrBlank()) return MapResult.Failure.NO_APP
        if (!numericVersion(version)) return MapResult.Failure.UNSUPPORTED
        return try {
            val entry = indexRevision(fetch().body, version) ?: return MapResult.Failure.NO_MAP
            fileStage = true
            val file = fetch(version)
            val result = verifyMap(file.body, version, entry)
            if (result is MapResult.Match && file.tag != expectedTag(result)) throw InvalidHeader()
            if (cancelled) MapResult.Failure.CANCELLED else result
        } catch (e: HttpFailure) {
            MapResult.HttpError(e.code, fileStage)
        } catch (_: InvalidHeader) {
            MapResult.Failure.HEADERS
        } catch (_: java.nio.charset.CharacterCodingException) {
            MapResult.Failure.INVALID
        } catch (_: IOException) {
            if (cancelled) MapResult.Failure.CANCELLED else MapResult.Failure.NETWORK
        } catch (_: IllegalArgumentException) {
            MapResult.Failure.INVALID
        } finally {
            active = null
        }
    }

    private class HttpFailure(val code: Int) : IOException()
    private class InvalidHeader : IOException()
    private data class Payload(val body: String, val tag: String?)

    // C3 encodes the raw version as UTF-8, preserving only RFC 3986 unreserved bytes.
    private fun expectedTag(result: MapResult.Match): String {
        val version = java.net.URLEncoder.encode(result.installedVersion, "UTF-8")
            .replace("+", "%20").replace("*", "%2A").replace("%7E", "~")
        return "\"$RAIL_PACKAGE-v${result.revision}-$version\""
    }

    private fun fetch(version: String? = null): Payload {
        val origin = requireNotNull(endpoint(base, "/v1/maps"))
        require(origin.encodedPath == "/v1/maps" && base.trim().substringAfter("://").trimEnd('/').none { it == '/' })
        val url = origin.newBuilder()
        if (version != null) url.addPathSegment(RAIL_PACKAGE).addQueryParameter("appVersion", version)
        val token = requireNotNull(bearer(credential))
        val request = Request.Builder().url(url.build())
            .header("Authorization", "Bearer $token")
            .header("X-App-Version", BuildConfig.VERSION_CODE.toString())
            .header("X-Trace-Id", UUID.randomUUID().toString())
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .build()
        val call = calls.newCall(request)
        active = call
        if (cancelled) throw IOException()
        return call.execute().use { response ->
            if (response.code != 200) throw HttpFailure(response.code)
            if (response.header("X-Trace-Id").isNullOrBlank()) throw InvalidHeader()
            val tag = response.headers("ETag").singleOrNull()
            if (fileStage && tag.isNullOrBlank()) throw InvalidHeader()
            val body = requireNotNull(response.body)
            // Bound even chunked or compressed responses before allocating a JSON tree.
            val limit = 4L * 1024 * 1024
            require(body.contentLength() <= limit && !body.source().request(limit + 1))
            Payload(body.bytes().decodeToString(throwOnInvalidSequence = true), tag)
        }
    }
}
