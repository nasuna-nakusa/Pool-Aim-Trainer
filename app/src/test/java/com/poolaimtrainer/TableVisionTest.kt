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
}
