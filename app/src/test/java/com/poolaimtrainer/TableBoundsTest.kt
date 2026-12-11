package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class TableBoundsTest {
    @Test fun observedPartialRegionPassesNewBounds(){assertNull(TableBounds.reason(452,316,960,432,.95))}
    @Test fun tinyOrWrongAspectRegionsFail(){assertEquals("width<min_350",TableBounds.reason(300,316,960,432,.95));assertEquals("aspect<min_0.9",TableBounds.reason(350,400,960,432,.95));assertNull(TableBounds.reason(392,316,960,432,.95))}
    @Test fun rankingUsesFillThenArea(){assertTrue(TableBounds.better(.95,100,.94,500));assertTrue(TableBounds.better(.95,200,.95,100));assertFalse(TableBounds.better(.94,500,.95,100))}
    @Test fun partialBlueRectangleRecognized(){
        val w=960;val h=432;val p=IntArray(w*h){0xff101010.toInt()}
        for(y in 58 until 374)for(x in 178 until 630)p[y*w+x]=0xff185e9a.toInt()
        val r=requireNotNull(FeltCalibration.locate(w,h,p,FeltCalibration.defaults))
        assertEquals("azul",r.range.name);assertEquals(452,r.table.right-r.table.left)
        assertNotNull(TableVision.detect(w,h,p))
    }
}
