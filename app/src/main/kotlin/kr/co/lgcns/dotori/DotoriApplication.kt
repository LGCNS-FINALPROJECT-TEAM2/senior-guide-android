package kr.co.lgcns.dotori

import android.app.Application
import kr.co.lgcns.dotori.perception.privacy.RailFrame
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kr.co.lgcns.dotori.data.remote.GuideTransport

/** Process scope: a recreated Activity and the service share a single entry point. */
internal open class DotoriApplication : Application() {
    val runtime = GuideRuntime()
    val transport by lazy { GuideTransport { connection() } }
    protected open fun connection(): GuideTransport.Connection? = null

    var connected by mutableStateOf(false)
        private set
    var activeSource by mutableStateOf<GuideSource?>(null)
        private set
    private var complete: (() -> Unit)? = null

    private var read: (() -> RailFrame?)? = null

    fun readCurrentHome(): RailFrame? = if (connected && activeSource != null) read?.invoke() else null

    fun serviceChanged(available: Boolean, reader: (() -> RailFrame?)? = null) {
        read = if (available) reader else null
        connected = available
        if (!available) closeGuide()
    }

    // Engine handoff point. Starting the UI alone must never open a network session.
    fun startGuide(source: GuideSource): Boolean =
        connected && runtime.dispatch(source) { event, finish ->
            complete = finish
            activeSource = event
        }

    /**
     * 안내 중 토리 버튼을 누르면 306 열기 요청이 여기로 온다(3.2.1.1).
     * 306 화면(3.2.1.3)은 이 값이 늘어나는 것을 보고 메뉴를 연다. 안내 중이 아니면 받지 않는다.
     */
    var menuRequests by mutableStateOf(0)
        private set

    fun requestMenu(): Boolean {
        if (!GuideMenu.accepts(connected, activeSource)) return false
        menuRequests += 1
        return true
    }

    fun closeGuide() {
        complete?.invoke()
        complete = null
        activeSource = null
    }
}
