package com.poolaimtrainer
import kotlin.math.*

/** Only touches pixels at the location of our own previous rendered strokes. */
object OverlayPixelFilter {
    fun isOverlayColor(c:Int):Boolean{
        val r=(c ushr 16) and 255;val g=(c ushr 8) and 255;val b=c and 255
        return (r<50&&g>200&&b<50)||(r>200&&g>200&&b<50)||(r>200&&g<80&&b<80)||(r>230&&g>230&&b>230)||(r in 55..95&&g in 205..235&&b in 105..150)
    }
    data class Mask(val w:Int,val h:Int,val covered:BooleanArray){
        init{require(w>0&&h>0&&covered.size==w*h)}
        fun fraction(l:Int,t:Int,r:Int,b:Int):Double{
            var n=0;var hit=0
            for(y in max(0,t) until min(h,b))for(x in max(0,l) until min(w,r)){n++;if(covered[y*w+x])hit++}
            return if(n==0)0.0 else hit.toDouble()/n
        }
        fun diskFraction(cx:Double,cy:Double,r:Double):Double{
            var n=0;var hit=0
            for(y in max(0,floor(cy-r).toInt())..min(h-1,ceil(cy+r).toInt()))for(x in max(0,floor(cx-r).toInt())..min(w-1,ceil(cx+r).toInt())){
                if(hypot(x-cx,y-cy)>r)continue
                n++;if(covered[y*w+x])hit++
            }
            return if(n==0)0.0 else hit.toDouble()/n
        }
    }
    data class Result(val mask:Mask,val removed:Int)
    // SUPOSIÇÃO: known stroke geometry plus a one-pixel tolerance is more reliable than global color removal.
    fun fromAlpha(w:Int,h:Int,argb:IntArray):Mask{
        require(argb.size==w*h)
        val m=BooleanArray(w*h)
        for(y in 0 until h)for(x in 0 until w)if(argb[y*w+x] ushr 24>0){
            for(dy in -1..1)for(dx in -1..1){val xx=x+dx;val yy=y+dy;if(xx in 0 until w&&yy in 0 until h)m[yy*w+xx]=true}
        }
        return Mask(w,h,m)
    }
    fun remove(w:Int,h:Int,pixels:IntArray,expected:Mask?):Result{
        require(w>0&&h>0&&pixels.size==w*h)
        val m=BooleanArray(pixels.size)
        if(expected==null||expected.w!=w||expected.h!=h)return Result(Mask(w,h,m),0)
        val src=pixels.copyOf()
        // White requires a narrow straight run. Preserve thick white discs even under a stroke.
        fun white(i:Int):Boolean{val c=src[i];return ((c ushr 16) and 255)>230&&((c ushr 8) and 255)>230&&(c and 255)>230}
        fun straightWhite(x:Int,y:Int):Boolean{
            for((dx,dy) in arrayOf(1 to 0,0 to 1,1 to 1,1 to -1,2 to 1,1 to 2,2 to -1,1 to -2)){
                val nx=-dy.sign;val ny=dx.sign
                fun on(xx:Int,yy:Int)=xx in 0 until w&&yy in 0 until h&&white(yy*w+xx)
                if(on(x+2*nx,y+2*ny)||on(x-2*nx,y-2*ny))continue
                var count=1
                for(sign in intArrayOf(-1,1))for(d in 1..4){if(!on(x+dx*d*sign,y+dy*d*sign))break;count++}
                if(count>=4)return true
            }
            return false
        }
        for(i in src.indices)if(expected.covered[i]&&isOverlayColor(src[i])&&(!white(i)||straightWhite(i%w,i/w)))m[i]=true
        var count=0
        for(i in m.indices)if(m[i]){
            val x=i%w;val y=i/w
            var replacement:Int?=null
            search@for(d in 1..4)for((dx,dy) in arrayOf(1 to 0,-1 to 0,0 to 1,0 to -1,1 to 1,-1 to 1,1 to -1,-1 to -1)){
                val xx=x+dx*d;val yy=y+dy*d
                if(xx !in 0 until w||yy !in 0 until h)continue
                val j=yy*w+xx
                if(!expected.covered[j]&&!isOverlayColor(src[j])){replacement=src[j];break@search}
            }
            if(replacement!=null){pixels[i]=replacement;count++}
        }
        return Result(Mask(w,h,m),count)
    }
}
