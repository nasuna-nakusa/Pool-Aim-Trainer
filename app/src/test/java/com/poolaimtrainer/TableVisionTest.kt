package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class TableVisionTest {
    @Test fun classifiesBasicColors(){
        assertEquals(BallKind.WHITE,TableVision.classify(IntArray(50){0xffeeeeee.toInt()}))
        assertEquals(BallKind.BLACK,TableVision.classify(IntArray(50){0xff222222.toInt()}))
        assertEquals(BallKind.SOLID,TableVision.classify(IntArray(50){0xffdb3030.toInt()}))
        assertEquals(BallKind.STRIPE,TableVision.classify(IntArray(50){if(it<22)0xffeeeeee.toInt() else 0xffdb3030.toInt()}))
    }
    @Test fun rejectsBlankFrame(){assertNull(TableVision.detect(800,450,IntArray(800*450){0xff000000.toInt()}))}
    @Test fun detectsSyntheticTable(){
        val w=800;val h=450;val p=IntArray(w*h){0xff292929.toInt()}
        for(y in 75 until 375)for(x in 100 until 700)p[y*w+x]=0xff087b48.toInt()
        for(y in 210..230)for(x in 290..310)if((x-300)*(x-300)+(y-220)*(y-220)<=49)p[y*w+x]=0xffeeeeee.toInt()
        val result=TableVision.detect(w,h,p)
        assertNotNull(result);assertTrue(result!!.balls.any{it.kind==BallKind.WHITE})
    }
    @Test fun separatesDisksConnectedByThinLine(){
        val w=800;val h=450;val p=IntArray(w*h){0xff292929.toInt()}
        for(y in 75 until 375)for(x in 100 until 700)p[y*w+x]=0xff087b48.toInt()
        for(x in 300..450)p[220*w+x]=0xffeeeeee.toInt()
        for((cx,color) in listOf(300 to 0xffeeeeee.toInt(),450 to 0xffdb3030.toInt())){
            for(y in 211..229)for(x in cx-9..cx+9)if((x-cx)*(x-cx)+(y-220)*(y-220)<=64)p[y*w+x]=color
        }
        val result=requireNotNull(TableVision.detect(w,h,p))
        assertEquals(result.diagnostics,1,result.balls.count{it.kind==BallKind.WHITE})
        assertEquals(result.diagnostics,1,result.balls.count{it.kind==BallKind.SOLID})
    }
    @Test fun gradientVotingFindsDisksDespiteConnectedLine(){
        val w=240;val h=140;val p=IntArray(w*h){0xff087b48.toInt()}
        for(x in 65..165)for(y in 68..72)p[y*w+x]=0xffeeeeee.toInt()
        for((cx,color) in listOf(65 to 0xffeeeeee.toInt(),165 to 0xffdb3030.toInt())){
            for(y in 61..79)for(x in cx-9..cx+9)if((x-cx)*(x-cx)+(y-70)*(y-70)<=81)p[y*w+x]=color
        }
        val circles=CircleCandidates.find(w,h,p,4,4,w-4,h-4,9.0)
        assertTrue(circles.any{ kotlin.math.abs(it.x-65)<=3 && kotlin.math.abs(it.y-70)<=3 })
        assertTrue(circles.any{ kotlin.math.abs(it.x-165)<=3 && kotlin.math.abs(it.y-70)<=3 })
    }
    @Test fun gradientVotingRejectsUniformImage(){
        assertTrue(CircleCandidates.find(200,100,IntArray(200*100){0xff087b48.toInt()},4,4,196,96,8.0).isEmpty())
    }
    @Test fun reportsWhyBlankFrameHasNoTable(){
        val stages=mutableListOf<String>()
        assertNull(TableVision.detect(800,450,IntArray(800*450){0xff000000.toInt()}){stages.add(it)})
        assertTrue(stages.last().startsWith("mesa_sem_candidato"))
        assertTrue(stages.last().contains("rejeitados_dimensao="))
    }
    @Test fun readsLeftwardGuideRatherThanDefaultRightward(){
        val w=500;val h=250;val p=IntArray(w*h){0xff087b48.toInt()}
        for(x in 70..390)for(y in 124..126)p[y*w+x]=0xffeeeeee.toInt()
        val guide=requireNotNull(GuideDirection.read(w,h,p,400.0,125.0,8.0,10,10,490,240))
        assertTrue("angle="+guide.degrees,kotlin.math.abs(guide.degrees-180.0)<2)
    }
    @Test fun doesNotInventDirectionWithoutGuide(){
        val w=500;val h=250;val p=IntArray(w*h){0xff087b48.toInt()}
        assertNull(GuideDirection.read(w,h,p,400.0,125.0,8.0,10,10,490,240))
    }
}
