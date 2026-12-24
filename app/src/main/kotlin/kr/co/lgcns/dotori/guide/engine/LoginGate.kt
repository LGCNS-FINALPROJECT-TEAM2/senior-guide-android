package kr.co.lgcns.dotori.guide.engine

/** 대상 앱(코레일+ 등)의 로그인 상태. 도토리 계정 로그인과 다르다. */
internal enum class LoginState { LOGGED_IN, LOGGED_OUT, UNKNOWN }

/**
 * 다음 단계에 대상 앱 로그인이 필요한지와 지금 상태.
 * [required]가 null이면 필요한지 모르는 것이다.
 */
internal data class LoginFacts(val required: Boolean?, val state: LoginState) {
    companion object {
        val UNKNOWN = LoginFacts(required = null, state = LoginState.UNKNOWN)
    }
}

/**
 * 로그인 대기(화면 314) 판단.
 * 로그인이 필요하다고 확정됐고 로그아웃도 확실할 때만 314를 먼저 보인다.
 * 불명이면 로그아웃으로 짐작하지 않고 안내를 계속한다.
 */
internal object LoginGate {
    fun mustWait(facts: LoginFacts): Boolean =
        facts.required == true && facts.state == LoginState.LOGGED_OUT
}
