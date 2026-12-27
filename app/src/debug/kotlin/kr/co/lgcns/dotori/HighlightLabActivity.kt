package kr.co.lgcns.dotori

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightSession
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.interaction.overlay.HighlightScene
import kr.co.lgcns.dotori.interaction.overlay.HighlightView
import kr.co.lgcns.dotori.interaction.overlay.ToriAvoidance
import kr.co.lgcns.dotori.interaction.overlay.ToriButtonPlacement
import kr.co.lgcns.dotori.interaction.overlay.ToriMove
import kr.co.lgcns.dotori.interaction.overlay.ToriSpot

/**
 * debug 빌드 전용 「강조 시험」 화면(3.4.1.3). 접근성 서비스 연결 전에 강조 · 말풍선 모양과 순서를 눈으로 확인한다.
 *
 * 코레일+ 화면을 흉내 낸 회색 칸(출발 · 도착, 가는날 줄, 역 목록, 열차 목록, 토리 버튼 자리) 위에
 * main의 [HighlightView]를 그대로 얹어 그린다. 버튼으로 [HighlightSession]에 302 → 305 → 303, 스크롤 시작 · 멈춤,
 * 예상 밖 화면, WAIT, 취소를 보내고, 아래 기록 줄에 받은 명령과 「읽음」 횟수를 남긴다(실제 음성은 내지 않는다).
 * 가짜 토리 버튼은 main의 [ToriAvoidance]로 강조를 비켜 준다(위 → 왼쪽 끝 → 아래 → 숨김, 풀리면 원래 자리).
 * 좌표는 석주님 12/22 실측(1080 × 2340, 출발 [101, 496, 472, 631])을 기준으로 화면 크기에 맞춰 줄인 시험값이다.
 */
class HighlightLabActivity : Activity() {
    private lateinit var stage: FrameLayout
    private lateinit var mock: MockScreen
    private lateinit var log: TextView
    private var session = HighlightSession()
    private var highlight: View? = null
    private var seq = 0L
    private var issued = 0L
    private var spokenCount = 0
    private var scrolled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        stage = FrameLayout(this)
        mock = MockScreen(this)
        stage.addView(mock, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(stage, LinearLayout.LayoutParams(MATCH, 0, 1f))
        log = TextView(this).apply {
            textSize = 14f
            // 줄 수를 고정한다. 기록이 늘어 칸 높이가 바뀌면 가짜 화면 크기가 달라져 강조 위치가 어긋난다.
            setLines(LOG_LINES)
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(24, 12, 24, 12)
            setBackgroundColor(Color.rgb(0xF2, 0xEE, 0xE3))
            setTextColor(Color.rgb(0x21, 0x1C, 0x18)) // 바탕이 늘 밝아서 어두운 화면의 흰 글이면 보이지 않는다
        }
        root.addView(log, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(row(
            "302 출발" to { confirm("302", mock.departure, "출발역을 눌러 주세요") },
            "305 대전" to { confirm("305", mock.daejeon(scrolled), "대전을 눌러 주세요") },
            "303 열차" to { confirm("303", mock.train(scrolled), "탈 열차를 눌러 주세요") },
            "같은 좌표 다시" to { resendLast() },
            "말풍선만" to { bubbleOnly() },
        ))
        root.addView(row(
            "스크롤 시작" to { scrollStart() },
            "스크롤 멈춤" to { scrollStop() },
            "늦은 응답" to { lateResponse() },
            "예상 밖 화면" to { run(session.unexpectedScreen(issued), "예상 밖 화면") },
            "WAIT" to { run(session.waiting(), "WAIT") },
            "취소" to { run(session.cancel(), "취소") },
            "처음부터" to { reset() },
        ))
        setContentView(root)
        report("준비됨 · 버튼으로 302 → 305 → 303을 눌러 보세요")
    }

    private var last: Triple<String, Box, String>? = null

    private fun confirm(step: String, target: Box, message: String) {
        val screen = mock.toScreen(target)
        last = Triple(step, target, message)
        issued = ++seq
        run(session.confirmed(step, screen, message, issued), "좌표 $step (#$issued)", neighbors = mock.neighborsOf(step, scrolled))
    }

    /** 강조는 보류하고 말풍선만(좌표가 없는 화면). 가짜 화면의 모든 칸을 피해 아래 · 위 빈 곳에 꼬리 없이 뜬다. */
    private fun bubbleOnly() {
        issued = ++seq
        run(session.bubble("300", "코레일톡 첫 화면이에요", issued), "말풍선만 (#$issued)")
    }

    private fun resendLast() {
        val (step, target, message) = last ?: return report("먼저 302 · 305 · 303 중 하나를 누르세요")
        confirm(step, target, message)
    }

    private fun scrollStart() {
        scrolled = !scrolled
        mock.scrolled = scrolled
        run(session.scrollStarted(issued), "스크롤 시작(목록 위치 바뀜)")
    }

    private fun scrollStop() {
        session.scrollSettled()
        report("스크롤 멈춤 · 새 좌표를 보내야 다시 보입니다")
    }

    /** 스크롤 전에 보낸 요청의 응답이 늦게 도착한 경우. 번호가 옛것이라 버려져야 한다. */
    private fun lateResponse() {
        val (step, target, message) = last ?: return report("먼저 좌표를 한 번 보내세요")
        val old = (issued - 1).coerceAtLeast(0)
        run(session.confirmed(step, mock.toScreen(target), message, old), "늦은 응답(#$old)")
    }

    private fun reset() {
        session = HighlightSession()
        seq = 0; issued = 0; spokenCount = 0; scrolled = false; last = null
        mock.scrolled = false
        clearHighlight()
        mock.invalidate()
        report("처음부터")
    }

    private fun run(command: HighlightCommand, what: String, neighbors: List<Box> = emptyList()) {
        when (command) {
            is HighlightCommand.Show -> {
                clearHighlight()
                val scene = HighlightScene(
                    command.target, command.message,
                    neighbors = neighbors.map { mock.toScreen(it) },
                    // 시험 화면에는 역 목록과 열차 목록이 한 화면에 같이 있어, 강조 대상 말고 모든 칸을 피하게 한다.
                    keepClear = mock.allCells().filter { mock.toScreen(it) != command.target }.map { mock.toScreen(it) },
                )
                val view = HighlightView(this, scene, onArea = ::avoidTori)
                stage.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
                highlight = view
                session.displayed(command.step)
                if (command.speak) spokenCount++
                report("$what → 표시 ${command.step}${if (command.speak) " · 읽음" else " · 읽지 않음(복구)"}")
            }
            is HighlightCommand.Hide -> {
                clearHighlight()
                report("$what → 지움(${command.reason})")
            }
            HighlightCommand.Keep -> report("$what → 그대로(무시)")
        }
        mock.invalidate()
    }

    private fun clearHighlight() {
        highlight?.let { stage.removeView(it) }
        highlight = null
        avoidTori(emptyList())
    }

    /** 가짜 토리 버튼을 강조가 차지한 곳([area], 화면 px)에서 비켜 준다. 자리만 옮기고 읽지 않는다. */
    private fun avoidTori(area: List<Box>) {
        val home = mock.toScreen(mock.tori)
        val screen = resources.displayMetrics
        val next = ToriAvoidance.decide(ToriSpot(home.left.toInt(), home.top.toInt()), screen.widthPixels, screen.heightPixels, screen.density, area)
        if (next == mock.toriMove) return
        mock.toriMove = next
        mock.invalidate()
        val line = if (next is ToriMove.Aside) "${next.way} 쪽으로 비킴" else if (next == ToriMove.Hidden) "잠시 숨김" else "원래 자리"
        log.text = log.text.toString().substringBefore("\n토리 버튼 →") + "\n토리 버튼 → $line"
    }

    @SuppressLint("SetTextI18n")
    private fun report(text: String) {
        log.text = "$text\n읽음 누적 ${spokenCount}회 · 보이는 중 ${if (highlight != null) "예" else "아니요"}${if (session.isClosed) " · 취소됨" else ""}"
    }

    private fun row(vararg buttons: Pair<String, () -> Unit>): View {
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.forEach { (label, action) ->
            line.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener { action() }
            })
        }
        return HorizontalScrollView(this).apply { addView(line) }
    }

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val LOG_LINES = 4
    }
}

/**
 * 코레일+ 화면을 흉내 낸 배경. 좌표는 1080 × 2340 기준 값을 이 칸 크기에 맞춰 줄여 쓴다.
 * 「스크롤 시작」마다 화면 내용 전체를 위로 300(기준 px) 옮겨 그린다. 토리 버튼은 다른 앱 위라 움직이지 않는다.
 */
private class MockScreen(context: Context) : View(context) {
    private val departureBase = Box(101f, 496f, 472f, 631f)
    private val arrivalBase = Box(608f, 496f, 979f, 631f)
    private val dateRowBase = Box(40f, 700f, 1040f, 830f)
    val departure get() = departureBase.moved(scrolled)
    private val arrival get() = arrivalBase.moved(scrolled)
    val dateRow get() = dateRowBase.moved(scrolled)
    private val stations = listOf("서울", "대전", "동대구", "부산")
    private val trains = listOf("KTX 101 · 09:00", "KTX 103 · 09:30", "KTX 105 · 10:00")
    val tori = Box(912f, 1600f, 1077f, 1765f)
    var scrolled = false
    var toriMove: ToriMove = ToriMove.Home
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0x33, 0x33, 0x33) }

    private fun shift(s: Boolean) = if (s) -300f else 0f
    private fun Box.moved(s: Boolean) = Box(left, top + shift(s), right, bottom + shift(s))
    private fun station(i: Int, s: Boolean) = Box(40f, 900f + i * 140f + shift(s), 1040f, 1030f + i * 140f + shift(s))
    private fun trainBox(i: Int, s: Boolean) = Box(40f, 1500f + i * 170f + shift(s), 1040f, 1660f + i * 170f + shift(s))
    fun daejeon(s: Boolean) = station(1, s)

    /** 화면에 그린 모든 칸(토리 버튼 포함). */
    fun allCells(): List<Box> = listOf(departure, arrival, dateRow, tori) +
        stations.indices.map { station(it, scrolled) } + trains.indices.map { trainBox(it, scrolled) }
    fun train(s: Boolean) = trainBox(0, s)

    /** 같은 목록의 다른 줄. 303(열차)은 줄이 10(기준 px)만 떨어져 있어 바깥 테두리가 이웃을 덮는다. */
    fun neighborsOf(step: String, s: Boolean): List<Box> = when (step) {
        "305" -> stations.indices.map { station(it, s) }
        "303" -> trains.indices.map { trainBox(it, s) }
        else -> listOf(departure, arrival)
    }

    private val scale get() = minOf(width / 1080f, height / 2340f).coerceAtLeast(0.01f)

    private fun Box.local() = Box(left * scale, top * scale, right * scale, bottom * scale)

    /** 기준 좌표 → 화면 좌표(px). [HighlightView]는 화면 좌표를 받는다. */
    fun toScreen(box: Box): Box {
        val origin = IntArray(2)
        getLocationOnScreen(origin)
        val l = box.local()
        return Box(l.left + origin[0], l.top + origin[1], l.right + origin[0], l.bottom + origin[1])
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.rgb(0xFF, 0xFB, 0xF2))
        text.textSize = 40f * scale
        fun cell(b: Box, label: String, fill: Int) {
            val l = b.local()
            paint.color = fill
            canvas.drawRoundRect(l.left, l.top, l.right, l.bottom, 16f * scale, 16f * scale, paint)
            canvas.drawText(label, l.left + 24f * scale, (l.top + l.bottom) / 2 + 14f * scale, text)
        }
        val gray = Color.rgb(0xE6, 0xE1, 0xD6)
        cell(departure, "출발 서울", gray)
        cell(arrival, "도착 대전", gray)
        cell(dateRow, "가는날 12월 24일(목) · 어른 1명", Color.rgb(0xD8, 0xE8, 0xDF))
        stations.forEachIndexed { i, name -> cell(station(i, scrolled), name, gray) }
        trains.forEachIndexed { i, name -> cell(trainBox(i, scrolled), name, gray) }
        val move = toriMove
        if (move != ToriMove.Hidden) {
            // 비켜 간 자리는 화면 기준 px라 이 칸 기준으로 바꾸고, 크기는 실제 토리 버튼(60dp)으로 그린다.
            val origin = IntArray(2)
            getLocationOnScreen(origin)
            val size = ToriButtonPlacement.sizePx(resources.displayMetrics.density).toFloat()
            val t = if (move is ToriMove.Aside) {
                Box(move.spot.x - origin[0].toFloat(), move.spot.y - origin[1].toFloat(), move.spot.x - origin[0] + size, move.spot.y - origin[1] + size)
            } else {
                val l = tori.local()
                Box(l.left, l.top, l.left + size, l.top + size)
            }
            paint.color = Color.rgb(0x1F, 0x5A, 0x45)
            canvas.drawCircle((t.left + t.right) / 2, (t.top + t.bottom) / 2, (t.right - t.left) / 2, paint)
            text.textSize = 28f * scale
            text.color = Color.WHITE
            val label = "토리"
            canvas.drawText(label, (t.left + t.right) / 2 - text.measureText(label) / 2, (t.top + t.bottom) / 2 + 10f * scale, text)
            text.color = Color.rgb(0x33, 0x33, 0x33)
        }
    }
}
