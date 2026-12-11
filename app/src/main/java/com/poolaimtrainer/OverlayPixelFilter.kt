package com.poolaimtrainer
import kotlin.math.*

/** Only touches pixels at the location of our own previous rendered strokes. */
object OverlayPixelFilter {
    fun isOverlayColor(c:Int):Boolean{
        val r=(c ushr 16) and 255;val g=(c ushr 8) and 255;val b=c and 255
        return (r<80&&g>180&&b<80)||(r>200&&g>180&&b<80)||(r>200&&g<100&&b<100)||(b>180&&g>180&&r<100)||(r>230&&g>230&&b>230)||(r in 55..95&&g in 205..235&&b in 105..150)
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
    data class Result(val mask:Mask,val removed:Int,val expectedPixels:Int=0,val rawColorPixels:Int=0,val verified:Boolean=false)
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
        val expectedCount=expected.covered.count{it}
        if(expectedCount==0)return Result(Mask(w,h,m),0,0,0,true)
        // SUPOSIÇÃO: the alpha mask records our own strokes before capture.
        // Do not use a global color mask: it would erase actual balls and cyan felt.
        val rawColorCount=src.indices.count{expected.covered[it]&&isOverlayColor(src[it])}
        val dirs=arrayOf(1 to 0,-1 to 0,0 to 1,0 to -1,1 to 1,-1 to 1,1 to -1,-1 to -1)
        fun white(c:Int)=((c ushr 16) and 255)>200&&((c ushr 8) and 255)>200&&(c and 255)>200
        fun whiteDisk(x:Int,y:Int):Boolean{
            var n=0;var hit=0
            for(dy in -3..3)for(dx in -3..3){
                if(dx*dx+dy*dy>9)continue
                val xx=x+dx;val yy=y+dy
                if(xx !in 0 until w||yy !in 0 until h)continue
                n++;if(white(src[yy*w+xx]))hit++
            }
            return n>0&&hit*100>=n*80
        }
        // Inpaint known stroke geometry using surrounding unmasked pixels.
        // Mask includes 3x3 dilation performed by fromAlpha. This also covers blended colors.
        var count=0
        for(i in src.indices){
            if(!expected.covered[i])continue
            val x=i%w;val y=i/w
            if(white(src[i])&&whiteDisk(x,y))continue
            var rr=0.0;var gg=0.0;var bb=0.0;var weights=0.0
            for((dx,dy) in dirs){
                for(d in 1..6){
                    val xx=x+dx*d;val yy=y+dy*d
                    if(xx !in 0 until w||yy !in 0 until h)break
                    val j=yy*w+xx
                    if(expected.covered[j])continue
                    val c=src[j];val wt=1.0/d
                    rr+=((c ushr 16) and 255)*wt;gg+=((c ushr 8) and 255)*wt;bb+=(c and 255)*wt;weights+=wt
                    break
                }
            }
            if(weights==0.0)continue
            val replacement=0xff000000.toInt() or ((rr/weights).roundToInt() shl 16) or ((gg/weights).roundToInt() shl 8) or (bb/weights).roundToInt()
            if(replacement!=src[i]){pixels[i]=replacement;m[i]=true;count++}
        }
        return Result(Mask(w,h,m),count,expectedCount,rawColorCount,true)
    }
}
