package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class CaptureMaskTest{
    @Test fun removesCoveredPixelsWithoutChangingOtherPixels(){
        val p=IntArray(9){0xff087b48.toInt()};p[4]=0xffffffff.toInt()
        val covered=BooleanArray(9);covered[4]=true
        CaptureMask(3,3,covered).removeDrawing(p)
        assertTrue(p.all{it==0xff087b48.toInt()})
    }
    @Test fun candidateBehindPanelIsNotAValidObservation(){
        val w=100;val h=60;val covered=BooleanArray(w*h)
        for(y in 20..40)for(x in 40..60)covered[y*w+x]=true
        val m=CaptureMask(w,h,covered)
        val t=ScreenTable(0,0,w,h,emptyList())
        assertTrue(m.heavilyCovered(t,ScreenBall(.5,.5,BallKind.WHITE)))
        assertFalse(m.heavilyCovered(t,ScreenBall(.2,.2,BallKind.WHITE)))
    }
}
