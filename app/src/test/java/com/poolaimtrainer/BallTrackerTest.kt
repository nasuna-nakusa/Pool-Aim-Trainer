package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class BallTrackerTest {
    private fun scene(vararg balls:ScreenBall)=ScreenTable(0,0,600,300,balls.toList())
    @Test fun requiresSixObservations(){val tracker=BallTracker();val ball=ScreenBall(.3,.5,BallKind.SOLID,.95);repeat(5){assertEquals(BallKind.UNKNOWN,tracker.update(scene(ball)).balls.single().kind)};assertEquals(BallKind.SOLID,tracker.update(scene(ball)).balls.single().kind)}
    @Test fun duplicateBlackBecomesUnknown(){val tracker=BallTracker();var result=scene();repeat(6){result=tracker.update(scene(ScreenBall(.3,.5,BallKind.BLACK,.96),ScreenBall(.7,.5,BallKind.BLACK,.7)))};assertEquals(1,result.balls.count{it.kind==BallKind.BLACK});assertEquals(1,result.balls.count{it.kind==BallKind.UNKNOWN})}
    @Test fun tentativeRequiresTwoFrames(){val tracker=BallTracker();val s=scene().copy(tentative=listOf(ScreenBall(.4,.4,BallKind.UNKNOWN,0.0,true)));assertTrue(tracker.update(s).balls.isEmpty());assertEquals(1,tracker.update(s).balls.size)}
    @Test fun ambiguousColorStaysUnknown(){assertEquals(BallKind.UNKNOWN,TableVision.classify(IntArray(100){if(it<30)0xffeeeeee.toInt()else 0xffdb3030.toInt()}))}
    @Test fun noStaleBallPublished(){val tracker=BallTracker();repeat(6){tracker.update(scene(ScreenBall(.4,.4,BallKind.WHITE,.95)))};assertTrue(tracker.update(scene()).balls.isEmpty())}
    @Test fun tableCacheRetainsGeometry(){val w=800;val h=450;val p=IntArray(w*h){0xff292929.toInt()};for(y in 75 until 375)for(x in 100 until 700)p[y*w+x]=0xff087b48.toInt();val cache=TableCache();val first=requireNotNull(TableVision.detect(w,h,p,cache));val second=requireNotNull(TableVision.detect(w,h,p,cache));assertEquals(first.left,second.left);assertTrue(second.diagnostics.contains("cache_mesa=true"))}
}
