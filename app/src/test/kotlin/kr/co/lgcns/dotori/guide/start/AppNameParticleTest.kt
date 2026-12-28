package kr.co.lgcns.dotori.guide.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppNameParticleTest {
    @Test fun korailPlusTakesNoFinalParticles() {
        assertEquals("코레일+를", AppNameParticle.object_("코레일+"))
        assertEquals("코레일+가", AppNameParticle.subject("코레일+"))
    }

    @Test fun baeminTakesFinalParticles() {
        assertEquals("배민을", AppNameParticle.object_("배민"))
        assertEquals("배민이", AppNameParticle.subject("배민"))
        assertEquals("배달의민족을", AppNameParticle.object_("배달의민족"))
    }

    @Test fun korailTalkEndsWithFinal() {
        assertEquals("코레일톡을", AppNameParticle.object_("코레일톡"))
    }

    @Test fun vowelEndingName() {
        assertEquals("카카오를", AppNameParticle.object_("카카오"))
        assertEquals("카카오가", AppNameParticle.subject("카카오"))
    }

    @Test fun digitsAndLetters() {
        assertEquals("앱1을", AppNameParticle.object_("앱1"))
        assertEquals("앱2를", AppNameParticle.object_("앱2"))
        assertEquals("KTX가", AppNameParticle.subject("KTX"))
        assertEquals("CGV를", AppNameParticle.object_("CGV"))
        assertEquals("SSM을", AppNameParticle.object_("SSM"))
    }

    @Test fun unknownEndingShowsBoth() {
        assertEquals("앱!을(를)", AppNameParticle.object_("앱!"))
        assertEquals("이(가)", AppNameParticle.subject(""))
        assertNull(AppNameParticle.hasFinal("앱)"))
    }

    @Test fun trailingSpaceIgnoredForChoice() {
        assertEquals("배민 을", AppNameParticle.object_("배민 "))
    }
}
