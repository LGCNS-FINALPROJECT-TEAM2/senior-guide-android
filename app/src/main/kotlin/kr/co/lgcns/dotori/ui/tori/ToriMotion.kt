package kr.co.lgcns.dotori.ui.tori

import kotlin.math.abs
import kotlin.math.ceil

/**
 * 토리의 자세. 표정만으로는 잘 안 읽히므로(65 ~ 85세가 캐릭터의 화남을 읽은 정확도 5%) 늘 글과 함께 쓴다.
 *
 * - [Calm] 사용자를 봄 · [Down] 아래의 버튼이나 값을 내려다봄(카드의 기본) · [Lost] 모르겠음, 끊김
 * - [Joy] 끝남 · [Nap] 눈을 감음(보지 않음, 꺼짐) · [Listen] 듣는 중 · [Think] 생각 중
 */
enum class ToriPose { Calm, Down, Lost, Joy, Nap, Listen, Think }

/** 움직이는 값. 순서는 [ToriMotion]의 배열 자리다. */
internal enum class Joint(val pull: Float, val calm: Float) {
    Roll(62f, 3.1f), Squash(260f, 13f), Bend(120f, 13f), Stem(150f, 6.2f), StemY(210f, 9f), Turn(85f, 15f), Pitch(110f, 15f),
    LookX(420f, 38f), LookY(420f, 38f), Joy(300f, 30f), Wide(260f, 20f), Flat(220f, 26f), Nap(240f, 30f),

    /** 색이 빠진 정도. 0 보통, 1 끊김. */
    Fade(60f, 15.5f),
}

/**
 * 토리의 움직임 계산. 자세마다 가고 싶은 값을 정해 두고 용수철로 따라간다. 꼭지는 몸보다 늦게 흔들린다.
 * 그리는 코드와 나눠 두어 JVM 단위 시험에서 쓸 수 있다. 멈추면 [atRest]가 true가 되고, 그 뒤로는 다시 그릴 일이 없다.
 */
internal class ToriMotion(pose: ToriPose = ToriPose.Calm, offline: Boolean = false) {
    private val now = FloatArray(Joint.entries.size)
    private val speed = FloatArray(Joint.entries.size)
    private val goal = FloatArray(Joint.entries.size)
    private var blinkTime = BLINK_END

    /** 눈꺼풀. 0 뜸, 1 감음. */
    var lid = 0f
        private set

    init {
        aim(pose, offline)
        snap()
    }

    operator fun get(joint: Joint): Float = now[joint.ordinal]

    val atRest: Boolean
        get() = blinkTime >= BLINK_END && now.indices.all { abs(speed[it]) < 0.01f && abs(goal[it] - now[it]) < 0.002f }

    fun aim(pose: ToriPose, offline: Boolean) {
        goal.fill(0f)
        to(Joint.Squash, 1f)
        to(Joint.Fade, if (offline) 1f else 0f)
        when (pose) {
            ToriPose.Calm -> Unit
            ToriPose.Down -> { to(Joint.LookY, .95f); to(Joint.Pitch, .75f) }
            ToriPose.Lost -> {
                to(Joint.Roll, -.13f); to(Joint.Turn, -.3f); to(Joint.Bend, -.16f); to(Joint.Flat, 1f); to(Joint.LookY, .45f)
            }
            ToriPose.Joy -> to(Joint.Joy, 1f)
            ToriPose.Nap -> to(Joint.Nap, 1f)
            ToriPose.Listen -> {
                to(Joint.Bend, .2f); to(Joint.Roll, .08f); to(Joint.Turn, .3f); to(Joint.LookY, .1f); to(Joint.Wide, .4f)
            }
            ToriPose.Think -> {
                to(Joint.LookX, -.5f); to(Joint.LookY, -.9f); to(Joint.Turn, -.4f); to(Joint.Pitch, -.6f); to(Joint.Bend, -.08f)
            }
        }
    }

    private fun to(joint: Joint, value: Float) { goal[joint.ordinal] = value }

    /** 고개를 한 번 젓는다. 다시 시도했는데 안 됐을 때만 쓴다. */
    fun shake() { speed[Joint.Turn.ordinal] += 9f }

    /** 눈을 한 번 깜빡인다. 버튼을 눌렀을 때 쓴다. 저절로 깜빡이지는 않는다. */
    fun blink() { blinkTime = 0f }

    /** 움직이지 않고 바로 끝 모습으로(폰에서 애니메이션을 껐을 때, 미리보기). */
    fun snap() {
        goal.copyInto(now)
        speed.fill(0f)
        blinkTime = BLINK_END
        lid = 0f
    }

    fun step(seconds: Float) {
        val parts = ceil(seconds * STEPS_PER_SECOND).toInt().coerceIn(1, MAX_PARTS)
        val h = seconds.coerceAtMost(MAX_PARTS / STEPS_PER_SECOND) / parts
        repeat(parts) {
            // 꼭지는 몸이 기운 반대쪽으로 밀렸다가 따라온다.
            speed[Joint.Stem.ordinal] -= speed[Joint.Roll.ordinal] * 5.2f * h * 9f
            for (joint in Joint.entries) {
                val i = joint.ordinal
                speed[i] += (joint.pull * (goal[i] - now[i]) - joint.calm * speed[i]) * h
                now[i] += speed[i] * h
            }
            now[Joint.Squash.ordinal] = now[Joint.Squash.ordinal].coerceIn(.72f, 1.22f)
        }
        if (blinkTime < BLINK_END) blinkTime += seconds
        lid = when {
            blinkTime < .075f -> blinkTime / .075f
            blinkTime < .12f -> 1f
            blinkTime < BLINK_END -> 1f - (blinkTime - .12f) / .12f
            else -> 0f
        }
    }

    private companion object {
        const val STEPS_PER_SECOND = 240f
        const val MAX_PARTS = 12
        const val BLINK_END = .24f
    }
}
