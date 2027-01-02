package kr.co.lgcns.dotori.data.remote

import java.io.IOException
import java.util.UUID
import kr.co.lgcns.dotori.BuildConfig
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.Request

internal const val RAIL_PACKAGE = "com.korail.talk"

// Only the comparison result leaves this check. Never install or persist a downloaded map.
internal sealed interface MapResult {
    data class Match(val packageName: String, val installedVersion: String, val revision: Long,
        val screens: Int, val edges: Int, val revalidated: Boolean = false) : MapResult
    data class HttpError(val code: Int, val file: Boolean) : MapResult
    enum class Failure : MapResult { NO_APP, NO_MAP, INVALID, UNSUPPORTED, NETWORK, HEADERS, CANCELLED }
}

/** Holds only a verified comparison and its ETag, for repeat checks on the same test screen. */
internal class RailMapCheckCache {
    data class Checked(val indexUrl: HttpUrl, val result: MapResult.Match, val tag: String)

    var checked: Checked? = null
}

internal class RailMapCheck(
    private val base: String,
    private val credential: String,
    private val calls: Call.Factory = GuideTransport.client,
    private val cache: RailMapCheckCache = RailMapCheckCache(),
) {
    @Volatile private var active: Call? = null
    @Volatile private var cancelled = false
    var fileStage = false
        private set

    fun cancel() {
        cancelled = true
        active?.cancel()
    }

    fun run(version: String?): MapResult = synchronized(cache) { check(version) }

    private fun check(version: String?): MapResult {
        if (cancelled) return MapResult.Failure.CANCELLED
        fileStage = false
        if (version.isNullOrBlank() || !numericVersion(version)) {
            cache.checked = null
            return if (version.isNullOrBlank()) MapResult.Failure.NO_APP else MapResult.Failure.UNSUPPORTED
        }
        return try {
            val indexUrl = requireNotNull(endpoint(base, "/v1/maps"))
            require(indexUrl.encodedPath == "/v1/maps" && base.trim().substringAfter("://").trimEnd('/').none { it == '/' })
            val previous = cache.checked?.takeIf { it.indexUrl == indexUrl && it.result.installedVersion == version }
            cache.checked = previous
            validateMapIndex(fetch(indexUrl).body)
            fileStage = true
            // The list describes the latest release overall. Only this endpoint selects a release for the installed version.
            val fileUrl = indexUrl.newBuilder().addPathSegment(RAIL_PACKAGE).addQueryParameter("appVersion", version).build()
            val file = fetch(fileUrl, previous?.tag)
            if (cancelled) return MapResult.Failure.CANCELLED
            if (file.notModified) return requireNotNull(previous).result.copy(revalidated = true)

            cache.checked = null
            val result = verifyMap(file.body, version)
            if (result is MapResult.Match) {
                val tag = expectedTag(result)
                if (file.tag != tag) throw InvalidHeader()
                cache.checked = RailMapCheckCache.Checked(indexUrl, result, tag)
            }
            result
        } catch (e: HttpFailure) {
            if (fileStage && e.code == 404) {
                // No saved or bundled map may stand in for a withdrawn release.
                cache.checked = null
                MapResult.Failure.NO_MAP
            } else MapResult.HttpError(e.code, fileStage)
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
    private data class Payload(val body: String, val tag: String?, val notModified: Boolean = false)

    // C3 encodes the raw version as UTF-8, preserving only RFC 3986 unreserved bytes.
    private fun expectedTag(result: MapResult.Match): String {
        val version = java.net.URLEncoder.encode(result.installedVersion, "UTF-8")
            .replace("+", "%20").replace("*", "%2A").replace("%7E", "~")
        return "\"$RAIL_PACKAGE-v${result.revision}-$version\""
    }

    private fun fetch(url: HttpUrl, previousTag: String? = null): Payload {
        val token = requireNotNull(bearer(credential))
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .header("X-App-Version", BuildConfig.VERSION_CODE.toString())
            .header("X-Trace-Id", UUID.randomUUID().toString())
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .apply { if (previousTag != null) header("If-None-Match", previousTag) }
            .build()
        val call = calls.newCall(request)
        active = call
        if (cancelled) throw IOException()
        return call.execute().use { response ->
            if (response.code == 304 && previousTag != null) {
                val tags = response.headers("ETag")
                if (response.header("X-Trace-Id").isNullOrBlank() ||
                    (tags.isNotEmpty() && tags.singleOrNull() != previousTag)) throw InvalidHeader()
                return@use Payload("", previousTag, notModified = true)
            }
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
