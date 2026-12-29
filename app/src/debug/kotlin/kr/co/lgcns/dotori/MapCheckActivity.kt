package kr.co.lgcns.dotori

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.*
import kotlin.concurrent.thread
import kr.co.lgcns.dotori.data.remote.*

/** Debug launcher. Never accept connection parameters from intents or saved state. */
internal class MapCheckActivity : Activity() {
    private var running: RailMapCheck? = null
    private val cache = RailMapCheckCache()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        fun field(label: String) = EditText(this).apply {
            hint = label
            isSaveEnabled = false
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            column.addView(this)
        }
        val output = TextView(this).apply { textSize = 18f }
        column.addView(TextView(this).apply {
            textSize = 20f
            setText(R.string.map_check_intro)
        })
        val origin = field(getString(R.string.map_check_origin))
        val auth = field(getString(R.string.map_check_auth))
        val start = Button(this).apply { setText(R.string.map_check_run) }
        column.addView(start)
        column.addView(output)
        setContentView(ScrollView(this).apply { addView(column) })
        start.setOnClickListener {
            if (running != null) return@setOnClickListener
            val check = RailMapCheck(origin.text.toString(), auth.text.toString(), cache = cache)
            auth.text.clear()
            origin.text.clear()
            running = check
            start.isEnabled = false
            output.setText(R.string.map_check_running)
            thread(name = "rail-map-check") {
                val result = check.run(installedVersion())
                runOnUiThread {
                    if (running === check) {
                        running = null
                        start.isEnabled = true
                        output.text = describe(result, check.fileStage)
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun installedVersion() = try {
        packageManager.getPackageInfo(RAIL_PACKAGE, 0)
            .takeIf { it.applicationInfo?.enabled == true }?.versionName
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    override fun onDestroy() {
        running?.cancel()
        running = null
        super.onDestroy()
    }

    private fun describe(result: MapResult, file: Boolean): String {
        val stage = if (file) "목록 200 · 파일" else "목록"
        return when (result) {
            is MapResult.Match -> (if (result.revalidated) "목록 200 · 파일 304 · 확인한 판 유지\n"
                else "목록 200 · 파일 200 · 대조 통과\n") +
                "코레일톡 ${result.installedVersion} · ${result.revision}판\n" +
                "화면 ${result.screens}개 · 연결 ${result.edges}개"
            is MapResult.HttpError -> "$stage HTTP ${result.code} · 대조 중단"
            MapResult.Failure.NO_APP -> "코레일톡 설치 상태를 확인하세요."
            MapResult.Failure.NO_MAP -> "파일 404 · 현재 버전에 쓸 발행본이 없습니다. 구판을 사용하지 않습니다."
            MapResult.Failure.INVALID -> "$stage 검사 실패 · 주소, 인증 형식 또는 응답 규격을 확인하세요."
            MapResult.Failure.UNSUPPORTED -> "지원 버전 범위를 확인하세요."
            MapResult.Failure.NETWORK -> "$stage 통신 실패"
            MapResult.Failure.HEADERS -> "$stage 응답의 추적 번호 또는 파일 태그를 확인하세요."
            MapResult.Failure.CANCELLED -> "조회가 취소됐습니다."
        }
    }
}
