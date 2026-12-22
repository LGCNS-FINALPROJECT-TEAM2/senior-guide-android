package kr.co.lgcns.dotori.data.route

/**
 * 대상 앱의 versionName(예: 코레일톡 「7.1.5」)을 숫자 단위로 비교한다(3.5.1.2, 석주님 12/22 답변 5번).
 *
 * 점으로 나눈 칸이 모두 숫자일 때만 읽는다. 「7.1.5-beta」처럼 숫자가 아닌 칸이 있으면 버전을 모르는 것으로 보고,
 * 모르는 버전에서는 커넥톰을 쓰지 않는다. 칸 수가 다르면 빈 칸을 0으로 본다(7.1 = 7.1.0).
 */
internal class AppVersion private constructor(private val parts: List<Int>) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        val size = maxOf(parts.size, other.parts.size)
        for (i in 0 until size) {
            val diff = parts.getOrElse(i) { 0 }.compareTo(other.parts.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    override fun equals(other: Any?) = other is AppVersion && compareTo(other) == 0

    override fun hashCode() = parts.dropLastWhile { it == 0 }.hashCode()

    override fun toString() = parts.joinToString(".")

    companion object {
        private val NUMBER = Regex("\\d{1,9}")

        fun parse(name: String?): AppVersion? {
            val text = name?.trim().orEmpty()
            if (text.isEmpty()) return null
            val pieces = text.split('.')
            if (pieces.any { !NUMBER.matches(it) }) return null
            return AppVersion(pieces.map { it.toInt() })
        }
    }
}

/** 커넥톰의 app_version_range. [to]가 없으면 위 끝이 없다. 두 끝 모두 포함한다. */
internal data class AppVersionRange(val from: AppVersion, val to: AppVersion?) {
    operator fun contains(version: AppVersion): Boolean = version >= from && (to == null || version <= to)
}
