package kr.co.lgcns.dotori.ui.home

internal data class HomeUiState(
    val activeGuideText: String?,
    val debugVersion: String?,
) {
    companion object {
        fun initial(isDebug: Boolean, versionName: String) = HomeUiState(
            activeGuideText = null,
            debugVersion = versionName.takeIf { isDebug && it.isNotBlank() },
        )
    }
}
