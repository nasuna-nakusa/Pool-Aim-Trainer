package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
class VisualAimTest{
    @Test fun detectsDiagonalGuideAndRejectsBlank(){
        val w=604;val h=308;val p=IntArray(w*h){0xff185e9a.toInt()}
        val cue=ScreenBall(100.0/w,130.0/h,BallKind.WHITE,.99,radius=9.0)
        val table=ScreenTable(0,0,w,h,listOf(cue))
        assertNull(AimLineDetector.read(w,h,p,table,cue).line)
        for(x in 115..250){val y=(130+(x-100)*.35).roundToInt();for(dy in -1..1)p[(y+dy)*w+x]=0xffeeeeee.toInt()}
        val line=requireNotNull(AimLineDetector.read(w,h,p,table,cue).line)
        assertTrue(line.direction.x>.9);assertTrue(line.direction.y>.2);assertTrue(line.length>50)
    }
    @Test fun targetAndThreeRoutesUsePixelRadii(){
        val w=604;val h=308
        val cue=ScreenBall(100.0/w,150.0/h,BallKind.WHITE,.99,radius=9.0)
        val ball=ScreenBall(250.0/w,150.0/h,BallKind.UNKNOWN,.9,radius=10.0)
        val table=ScreenTable(0,0,w,h,listOf(cue,ball))
        val result=VisualAimPlanner.raycast(table,table.balls,Vec(1.0,0.0))
        assertEquals(1,result.target);assertEquals("hit",result.reason)
        assertTrue(result.contact.x in 228.0..232.0)
        assertEquals("wall",VisualAimPlanner.raycast(table,table.balls,Vec(-1.0,0.0)).reason)
        val plan=VisualAimPlanner.plan(table,table.balls,AimLineDetector.Line(Vec(110.0,150.0),Vec(200.0,150.0),Vec(1.0,0.0),90.0))
        assertEquals(1,plan.target);assertTrue(plan.routes.size in 1..3);assertTrue(plan.routes.zipWithNext().all{it.first.difficulty<=it.second.difficulty})
    }
}
