package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test

class FeltCalibrationTest {
    private fun fixture(color:Int):IntArray{
        val w=960;val h=432;val p=IntArray(w*h){0xff101010.toInt()}
        for(y in 58 until 374)for(x in 178 until 782)p[y*w+x]=color
        return p
    }
    @Test fun mutedBlueDetectedByFallback(){
        val p=fixture(0xff52677a.toInt())
        assertNull(TableVision.detect(960,432,p))
        val t=requireNotNull(TableVision.detect(960,432,p,autoCalibration=true))
        assertEquals("azul",t.feltCalibration?.name)
        assertTrue(t.right-t.left in 596..612)
    }
    @Test fun greenAndGrayRanges(){
        assertEquals("verde",FeltCalibration.locate(960,432,fixture(0xff287947.toInt()),FeltCalibration.defaults)?.range?.name)
        assertEquals("cinza",FeltCalibration.locate(960,432,fixture(0xff787878.toInt()),FeltCalibration.defaults)?.range?.name)
    }
    @Test fun blackFrameNeverAccepted(){
        val p=IntArray(960*432){0xff000000.toInt()}
        assertNull(TableVision.detect(960,432,p,autoCalibration=true))
    }
    @Test fun wholeGrayScreenIsNotTable(){
        assertNull(FeltCalibration.locate(960,432,IntArray(960*432){0xff787878.toInt()},FeltCalibration.defaults))
    }
    @Test fun persistedRangeRoundTrip(){
        val r=FeltCalibration.defaults[1];assertEquals(r,FeltRange.decode(r.encode()))
        assertNull(FeltRange.decode("azul,130,90,40,255,30,255"))
    }
}
