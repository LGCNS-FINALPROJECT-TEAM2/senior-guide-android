package kr.co.lgcns.dotori

import android.accessibilityservice.AccessibilityService
import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityWindowInfo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kr.co.lgcns.dotori.perception.DotoriAccessibilityService
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.resolver.RailChoiceCollector
import kr.co.lgcns.dotori.perception.resolver.RailRoomAvailability
import kr.co.lgcns.dotori.perception.resolver.RailTrainCard
import kr.co.lgcns.dotori.perception.resolver.RailTrainLabel
import kr.co.lgcns.dotori.perception.resolver.RailTrainRoute
import kr.co.lgcns.dotori.perception.resolver.RailTrainStops

internal fun interface TrainReader {
    // null invalidates the entire frame, empty means no confirmed OCR rows.
    fun find(window: Int, route: RailTrainRoute, rows: List<RailTrainCard>, isCurrent: () -> Boolean, result: (List<PixelBox>?) -> Unit)
}

/** Checks journey and availability within each current card, on device. */
internal class RailTrainReader(private val service: DotoriAccessibilityService) : TrainReader {
    private val handler = Handler(Looper.getMainLooper())
    private var queued: Runnable? = null
    private var busy = false

    override fun find(
        window: Int, route: RailTrainRoute, rows: List<RailTrainCard>, isCurrent: () -> Boolean,
        result: (List<PixelBox>?) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < 34) return result(emptyList())
        queued?.let(handler::removeCallbacks)
        val task = object : Runnable {
            override fun run() {
                if (!isCurrent()) return
                if (busy) handler.postDelayed(this, 350)
                else {
                    queued = null
                    capture(window, route, rows, isCurrent, result)
                }
            }
        }
        queued = task
        handler.postDelayed(task, 350)
    }

    @TargetApi(34)
    private fun capture(
        window: Int, route: RailTrainRoute, rows: List<RailTrainCard>, isCurrent: () -> Boolean,
        result: (List<PixelBox>?) -> Unit,
    ) {
        fun failed() {
            busy = false
            if (isCurrent()) result(if (service.railTrainWindowIsCurrent(window, checkProtection = true)) emptyList() else null)
        }
        if (!service.railTrainWindowIsCurrent(window, checkProtection = true)) return failed()
        val active = service.windows.singleOrNull {
            it.id == window && it.isActive && it.type == AccessibilityWindowInfo.TYPE_APPLICATION
        } ?: return failed()
        if (active.root?.packageName?.toString() != PrivacyGuard.RAIL) return failed()
        val bounds = Rect().also(active::getBoundsInScreen)
        if (rows.any { !bounds.contains(it.box.rect()) }) return failed()
        busy = true
        try {
            service.takeScreenshotOfWindow(window, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onFailure(errorCode: Int) = failed()

                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    val crop = Rect().apply {
                        rows.forEach { union(it.box.rect()) }
                        offset(-bounds.left, -bounds.top)
                    }
                    val bitmap = screenshot.hardwareBuffer.use { buffer ->
                        if (!isCurrent() || buffer.width != bounds.width() || buffer.height != bounds.height() ||
                            !service.railTrainWindowIsCurrent(window, checkProtection = true))
                            return@use null
                        val full = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace) ?: return@use null
                        try {
                            val part = Bitmap.createBitmap(full, crop.left, crop.top, crop.width(), crop.height())
                            try { part.copy(Bitmap.Config.ARGB_8888, false) }
                            finally { if (part !== full) part.recycle() }
                        } finally { full.recycle() }
                    }
                    if (bitmap == null) return failed()
                    val client = try {
                        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
                    } catch (_: RuntimeException) {
                        bitmap.recycle()
                        return failed()
                    }
                    try {
                        client.process(InputImage.fromBitmap(bitmap, 0))
                            .addOnCompleteListener(service.mainExecutor) { task ->
                                try {
                                    if (isCurrent() && task.isSuccessful && service.railTrainWindowIsCurrent(window, checkProtection = true)) {
                                        val lines = task.result.textBlocks.flatMap { it.lines }
                                        result(rows.mapNotNull { row ->
                                            val local = row.box.rect()
                                            local.offset(-bounds.left - crop.left, -bounds.top - crop.top)
                                            val inside = lines.filter { it.boundingBox?.let(local::contains) == true }
                                            val words = inside.flatMap { it.elements }
                                            val labels = words.mapNotNull { it.boundingBox?.label(it.text) }
                                            val descriptions = inside.map { it.text }
                                            val stops = RailTrainStops.read(labels, descriptions)
                                            row.box.takeIf {
                                                confirmsTrain(
                                                    row, route, stops, descriptions.joinToString(" "),
                                                    words.map { it.text },
                                                    inside.mapNotNull { it.boundingBox?.label(it.text) },
                                                )
                                            }
                                        })
                                    } else failed()
                                } finally {
                                    bitmap.recycle()
                                    client.close()
                                    busy = false
                                }
                            }
                    } catch (_: RuntimeException) {
                        bitmap.recycle()
                        client.close()
                        failed()
                    }
                }
            })
        } catch (_: SecurityException) {
            failed()
        }
    }
}

private fun PixelBox.rect() = Rect(left, top, right, bottom)
private fun Rect.label(text: String) = RailTrainLabel(text, PixelBox(left, top, right, bottom))

private val fare = Regex("""(?<![\d,])(?:[1-9]\d{0,2}(?:,\d{3})+|[1-9]\d{3,})\s*원""")

internal fun availableTrain(text: String, words: List<String>): Boolean =
    !RailChoiceCollector.unavailable.containsMatchIn(text) &&
        words.count(RailTrainStops.clock::matches) == 2 && fare.containsMatchIn(text)

internal fun confirmsTrain(
    card: RailTrainCard, route: RailTrainRoute, visualStops: RailTrainStops, text: String, words: List<String>,
    visualLabels: List<RailTrainLabel> = listOf(RailTrainLabel(text, card.box)),
): Boolean {
    if (!(card.stops + visualStops).matches(route)) return false
    val visualBlocked = RailChoiceCollector.unavailable.containsMatchIn(text)
    if (card.rooms.blocked.isEmpty() && !visualBlocked) {
        return card.available || availableTrain(text, words)
    }
    val visualPrice = fare.takeIf { words.count(RailTrainStops.clock::matches) == 2 }
    val visualRooms = RailRoomAvailability.read(visualLabels, visualPrice)
    if (visualBlocked && visualRooms.blocked.isEmpty()) return false
    return (card.rooms + visualRooms).available
}
