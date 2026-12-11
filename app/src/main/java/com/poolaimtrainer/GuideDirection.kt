package com.poolaimtrainer

import kotlin.math.*

/** Reads a visible, continuous light guide from a still image. No input injection. */
internal object GuideDirection {
    data class Reading(val degrees:Double,val length:Int,val coverage:Double)
    private data class Score(val angle:Double,val count:Int,val end:Int,val samples:Int)
    fun read(w:Int,h:Int,pixels:IntArray,cx:Double,cy:Double,radius:Double,
        left:Int,top:Int,right:Int,bottom:Int):Reading? {
        if(w<3||h<3||pixels.size!=w*h||radius<3||!cx.isFinite()||!cy.isFinite())return null
        val start=max(10,(radius*2.4).roundToInt())
        val limit=min(300,((right-left)*.45).roundToInt())
        if(limit<start+24)return null
        fun score(deg:Double):Score{
            val rad=Math.toRadians(deg);val dx=cos(rad);val dy=sin(rad)
            var count=0;var gap=0;var end=start-1;var samples=0
            for(d in start..limit){
                val x=cx+d*dx;val y=cy+d*dy
                if(x<max(2,left+2)||x>=min(w-2,right-2)||y<max(2,top+2)||y>=min(h-2,bottom-2))break
                var light=false
                for(k in -1..1){
                    val xx=(x-dy*k).roundToInt();val yy=(y+dx*k).roundToInt()
                    val c=pixels[yy*w+xx]
                    val rr=(c ushr 16) and 255;val gg=(c ushr 8) and 255;val bb=c and 255
                    if((min(rr,min(gg,bb))>160&&max(rr,max(gg,bb))-min(rr,min(gg,bb))<65)||(rr>180&&gg>165&&abs(rr-gg)<65&&bb<min(rr,gg)-40)){light=true;break}
                }
                samples++
                if(light){count++;gap=0;end=d}else if(++gap>5)break
            }
            return Score(deg,count,end,samples)
        }
        fun separation(a:Double,b:Double)=abs((a-b+540)%360-180)
        val coarse=(0 until 360).map{score(it.toDouble())}
        val best=coarse.maxByOrNull{it.count}?:return null
        val second=coarse.filter{separation(it.angle,best.angle)>12}.maxOfOrNull{it.count}?:0
        if(best.count<24||second>best.count*.72)return null
        val refined=(-10..10).map{score(best.angle+it*.1)}.maxWithOrNull(compareBy<Score>{it.count}.thenBy{it.end})?:return null
        val length=refined.end-start+1
        val coverage=refined.count.toDouble()/max(1,length)
        if(length<24||coverage<.72)return null
        return Reading((refined.angle+360)%360,length,coverage.coerceIn(0.0,1.0))
    }
}
