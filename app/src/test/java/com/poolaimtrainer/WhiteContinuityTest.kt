package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class WhiteContinuityTest {
    private fun scene(x:Double)=ScreenTable(0,0,604,316,listOf(ScreenBall(x,.5,BallKind.WHITE,.98)))
    @Test fun acceptsWithoutVoteAndRetainsAcrossMissingTable(){
        val t=BallTracker()
        assertEquals("raw",t.update(scene(.4)).whiteSource)
        assertEquals(0,t.whiteState().missed)
        for(i in 1..3){val s=t.missingScene();assertEquals(i,s.missed);assertEquals("retida",s.source);assertNotNull(s.ball)}
        val s=t.missingScene();assertEquals(4,s.missed);assertEquals("perdida",s.source);assertNull(s.ball)
        assertEquals("raw",t.update(scene(.6)).whiteSource);assertEquals(0,t.whiteState().missed)
    }
    @Test fun extrapolatesSmallMeasuredMotion(){
        val t=BallTracker();t.update(scene(.4));t.update(scene(.42))
        assertEquals(.44,requireNotNull(t.missingScene().ball).x,1e-8)
        assertEquals(.46,requireNotNull(t.missingScene().ball).x,1e-8)
    }
    @Test fun initialMissingFrameIsCounted(){val t=BallTracker();val s=t.missingScene();assertEquals(1,s.missed);assertEquals("perdida",s.source)}
}
