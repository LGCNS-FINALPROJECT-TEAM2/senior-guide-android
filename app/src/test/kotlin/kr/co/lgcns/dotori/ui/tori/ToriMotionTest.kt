package kr.co.lgcns.dotori.ui.tori

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToriMotionTest {
    private fun ToriMotion.run(seconds: Float) = repeat((seconds * 60).toInt()) { step(1f / 60f) }

    @Test fun everyPoseComesToRestAndStopsAskingForFrames() {
        for (from in ToriPose.entries) for (to in ToriPose.entries) {
            val motion = ToriMotion(from)
            motion.aim(to, offline = to == ToriPose.Lost)
            motion.run(5f)
            assertTrue("$from → $to", motion.atRest)
        }
    }

    @Test fun aNewPoseWakesItUpButTheSameOneDoesNot() {
        val motion = ToriMotion(ToriPose.Calm)
        assertTrue(motion.atRest)
        motion.aim(ToriPose.Calm, offline = false)
        assertTrue(motion.atRest)
        motion.aim(ToriPose.Down, offline = false)
        assertFalse(motion.atRest)
    }

    @Test fun snapGoesStraightToTheLastFrame() {
        val motion = ToriMotion(ToriPose.Calm)
        motion.aim(ToriPose.Joy, offline = true)
        motion.shake()
        motion.blink()
        motion.snap()
        assertTrue(motion.atRest)
        assertEquals(1f, motion[Joint.Joy])
        assertEquals(1f, motion[Joint.Fade])
        assertEquals(0f, motion.lid)
    }

    @Test fun blinkClosesOnceAndOpensAgain() {
        val motion = ToriMotion()
        motion.blink()
        motion.run(.1f)
        assertEquals(1f, motion.lid)
        motion.run(.3f)
        assertEquals(0f, motion.lid)
        assertTrue(motion.atRest)
    }

    @Test fun aLateFrameDoesNotBlowUp() {
        val motion = ToriMotion()
        motion.aim(ToriPose.Lost, offline = false)
        motion.step(3f)
        motion.run(5f)
        assertTrue(motion.atRest)
    }

    @Test fun fadeMixesTheColourInsteadOfFiltering() {
        val brown = 0xFFC8732C.toInt()
        assertEquals(brown, ToriPainter.muted(brown, 0f))
        val pale = ToriPainter.muted(brown, 1f)
        val spread = { c: Int -> maxOf(c shr 16 and 255, c shr 8 and 255, c and 255) - minOf(c shr 16 and 255, c shr 8 and 255, c and 255) }
        assertTrue(spread(pale) < spread(brown) / 2)
    }
}
