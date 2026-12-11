package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class OverlayPixelFilterTest{
    @Test fun ownStrokeRemovedAndWhiteDiskPreserved(){
        val w=80;val h=60;val felt=0xff087b48.toInt();val p=IntArray(w*h){felt};val alpha=IntArray(w*h)
        for(x in 8..60){p[12*w+x]=0xffffffff.toInt();alpha[12*w+x]=0xffffffff.toInt()}
        for(y in 25..45)for(x in 20..40)if((x-30)*(x-30)+(y-35)*(y-35)<=81)p[y*w+x]=0xffffffff.toInt()
        val result=OverlayPixelFilter.remove(w,h,p,OverlayPixelFilter.fromAlpha(w,h,alpha))
        assertTrue(result.removed>=45);assertEquals(felt,p[12*w+30]);assertEquals(0xffffffff.toInt(),p[35*w+30])
    }
    @Test fun noMaskDoesNotEraseGameGuideOrBalls(){
        val w=20;val h=20;val p=IntArray(w*h){0xffffffff.toInt()};val before=p.copyOf()
        assertEquals(0,OverlayPixelFilter.remove(w,h,p,null).removed);assertArrayEquals(before,p)
    }
    @Test fun whiteDiskEvenInsideMaskIsNotErasedAtCenter(){
        val w=40;val h=40;val p=IntArray(w*h){0xff087b48.toInt()};val a=IntArray(w*h)
        for(y in 10..30)for(x in 10..30)if((x-20)*(x-20)+(y-20)*(y-20)<=81){p[y*w+x]=0xffffffff.toInt();a[y*w+x]=0xffffffff.toInt()}
        OverlayPixelFilter.remove(w,h,p,OverlayPixelFilter.fromAlpha(w,h,a))
        assertEquals(0xffffffff.toInt(),p[20*w+20])
    }
    @Test fun translucentStrokeIsRemovedWithoutPureColor(){
        val w=80;val h=60;val felt=0xff185e9a.toInt();val p=IntArray(w*h){felt};val alpha=IntArray(w*h)
        for(x in 8..60){p[12*w+x]=0xffaebfdc.toInt();alpha[12*w+x]=0xffffffff.toInt()}
        val result=OverlayPixelFilter.remove(w,h,p,OverlayPixelFilter.fromAlpha(w,h,alpha))
        assertEquals(0,result.rawColorPixels)
        assertTrue(result.removed>=45)
        assertEquals(felt,p[12*w+30])
    }
}
