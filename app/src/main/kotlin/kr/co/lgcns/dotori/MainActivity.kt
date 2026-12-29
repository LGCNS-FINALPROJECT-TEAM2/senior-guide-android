package kr.co.lgcns.dotori

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf

class MainActivity : ComponentActivity() {
    /** 토리 버튼으로 열릴 때마다 1씩 늘어난다. 화면은 이 값이 바뀌면 바로 듣기 시작한다. */
    private val toriEntry = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 시계와 배터리의 색을 도토리의 바탕에 맞춘다. auto는 내비게이션 바에 옅은 막을 깔아서 쓰지 않는다.
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val bar = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
        val app = application as DotoriApplication
        if (savedInstanceState == null) takeEntry(intent)
        setContent { DotoriApp(app, toriEntry.intValue) }
    }

    override fun onStart() {
        super.onStart()
        (application as DotoriApplication).inFront = true
    }

    override fun onStop() {
        super.onStop()
        (application as DotoriApplication).inFront = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeEntry(intent)
    }

    private fun takeEntry(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_ENTRY) == ENTRY_TORI) toriEntry.intValue++
    }

    internal companion object {
        private const val EXTRA_ENTRY = "kr.co.lgcns.dotori.ENTRY"
        private const val ENTRY_TORI = "tori"

        /** 다른 앱 위 토리 버튼에서 요청을 시작했을 때 202 말하기(마이크가 꺼져 있으면 203)로 연다. */
        fun openFromTori(context: Context) {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    .putExtra(EXTRA_ENTRY, ENTRY_TORI),
            )
        }
    }
}
