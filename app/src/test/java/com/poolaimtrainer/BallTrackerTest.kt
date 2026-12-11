package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class BallTrackerTest {
    private fun scene(vararg balls:ScreenBall)=ScreenTable(0,0,600,300,balls.toList())
    @Test fun whiteBypassesVote(){val t=BallTracker();val r=t.update(scene(ScreenBall(.4,.5,BallKind.WHITE,.95)));assertEquals(BallKind.WHITE,r.balls.single().kind);assertEquals("raw",r.whiteSource)}
    @Test fun whiteRetainedThreeFramesThenExpires(){val t=BallTracker();val b=ScreenBall(.4,.5,BallKind.WHITE,.95);t.update(scene(b));repeat(3){val r=t.update(scene());assertEquals(b,r.balls.single());assertEquals("retida",r.whiteSource)};assertTrue(t.update(scene()).balls.isEmpty())}
    @Test fun shadowFallbackNearPreviousCue(){val t=BallTracker();t.update(scene(ScreenBall(.4,.5,BallKind.WHITE,.95)));val r=t.update(scene(ScreenBall(.405,.5,BallKind.UNKNOWN,neutral=.9,brightness=175.0)));assertEquals("fallback",r.whiteSource);assertEquals(BallKind.WHITE,r.balls.single().kind)}
    @Test fun requiresSixObservations(){val t=BallTracker();val b=ScreenBall(.3,.5,BallKind.SOLID,.95);repeat(5){assertEquals(BallKind.UNKNOWN,t.update(scene(b)).balls.single().kind)};assertEquals(BallKind.SOLID,t.update(scene(b)).balls.single().kind)}
    @Test fun duplicateBlackBecomesUnknown(){val t=BallTracker();var r=scene();repeat(6){r=t.update(scene(ScreenBall(.3,.5,BallKind.BLACK,.96),ScreenBall(.7,.5,BallKind.BLACK,.7)))};assertEquals(1,r.balls.count{it.kind==BallKind.BLACK});assertEquals(1,r.balls.count{it.kind==BallKind.UNKNOWN})}
    @Test fun inconsistentWithThreeUnknown(){val t=BallTracker();val r=t.update(scene(ScreenBall(.1,.5,BallKind.WHITE,.95),ScreenBall(.3,.5,BallKind.UNKNOWN),ScreenBall(.5,.5,BallKind.UNKNOWN),ScreenBall(.7,.5,BallKind.UNKNOWN)));assertFalse(r.consistent)}
    @Test fun tentativeRequiresTwoFrames(){val t=BallTracker();val s=scene().copy(tentative=listOf(ScreenBall(.4,.4,BallKind.UNKNOWN,0.0,true)));assertTrue(t.update(s).balls.isEmpty());assertEquals(1,t.update(s).balls.size)}
    @Test fun ambiguousColorStaysUnknown(){assertEquals(BallKind.UNKNOWN,TableVision.classify(IntArray(100){if(it<30)0xffeeeeee.toInt()else 0xffdb3030.toInt()}))}
    private fun tableFixture():IntArray {
        val w=800;val h=450
        val p=IntArray(w*h){0xff292929.toInt()}
        for(y in 75 until 375)for(x in 100 until 700)p[y*w+x]=0xff087b48.toInt()
        return p
    }
    @Test fun tableCacheRetainsGeometry(){
        val p=tableFixture();val cache=TableCache()
        val first=requireNotNull(TableVision.detect(800,450,p,cache))
        assertTrue(first.diagnostics.contains("cache_mesa=false"))
        for(i in 1..20){
            val result=requireNotNull(TableVision.detect(800,450,p,cache))
            assertEquals(first.left,result.left)
            assertEquals(first.top,result.top)
            assertEquals(first.right,result.right)
            assertEquals(first.bottom,result.bottom)
            val expectedHit=i%10!=0
            assertTrue("frame=$i: "+result.diagnostics,result.diagnostics.contains("cache_mesa=$expectedHit"))
        }
    }
    @Test fun rollbackWithoutCacheRecomputesEveryFrame(){
        val p=tableFixture()
        repeat(3){
            val stages=mutableListOf<String>()
            val result=requireNotNull(TableVision.detect(800,450,p,cache=null){stage->stages.add(stage)})
            assertTrue(stages.contains("histograma_feltro"))
            assertTrue(result.diagnostics.contains("cache_mesa=false"))
        }
    }
    @Test fun preservesConfirmedTypeDuringAmbiguousSamples(){
        val t=BallTracker();val b=ScreenBall(.4,.5,BallKind.SOLID,.9)
        repeat(6){t.update(scene(b))}
        repeat(5){assertEquals(BallKind.SOLID,t.update(scene(b.copy(kind=BallKind.UNKNOWN))).balls.single().kind)}
    }
    @Test fun ringEvidenceDistinguishesSyntheticDisks(){
        val w=41;val p=IntArray(w*w){0xff087b48.toInt()}
        for(y in 0 until w)for(x in 0 until w)if(kotlin.math.hypot((x-20).toDouble(),(y-20).toDouble())<=12)p[y*w+x]=0xffdb3030.toInt()
        assertEquals(BallKind.SOLID,TableVision.ringEvidence(p,w,20.0,20.0,12.0).first)
        for(y in 0 until w)for(x in 0 until w){val d=kotlin.math.hypot((x-20).toDouble(),(y-20).toDouble());if(d>=9&&d<=12)p[y*w+x]=0xffeeeeee.toInt()}
        assertEquals(BallKind.STRIPE,TableVision.ringEvidence(p,w,20.0,20.0,12.0).first)
    }
}
