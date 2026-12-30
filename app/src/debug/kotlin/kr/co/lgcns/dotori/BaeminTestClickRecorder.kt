package kr.co.lgcns.dotori

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kr.co.lgcns.dotori.data.remote.BaeminTestClicks
import kr.co.lgcns.dotori.data.remote.bearer

private const val BAEMIN_TEST_ACCOUNT = "acc_dev_1"

/** Local Debug opt-in only. The guide server authenticates the same token before accepting requests. */
internal fun baeminTestClickRecorder(
    credential: String,
    optedIn: Boolean,
    write: (String) -> Unit,
): BaeminTestClicks? {
    if (!optedIn) return null
    val payload = bearer(credential)?.substringAfter('.')?.substringBefore('.') ?: return null
    val claims = runCatching {
        Json.parseToJsonElement(Base64.getUrlDecoder().decode(payload).decodeToString(throwOnInvalidSequence = true))
    }.getOrNull() as? JsonObject ?: return null
    val subject = claims["sub"] as? JsonPrimitive ?: return null
    if (!subject.isString || subject.content != BAEMIN_TEST_ACCOUNT) return null
    return BaeminTestClicks(write)
}
