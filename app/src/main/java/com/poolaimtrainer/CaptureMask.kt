package com.poolaimtrainer

import kotlin.math.*

/** Areas obscured by our own drawing. Filled for segmentation, never treated as observations. */
class CaptureMask(val width:Int,val height:Int,private val covered:BooleanArray){
    init{require(width>0&&height>0&&covered.size==width*height)}
    fun matches(w:Int,h:Int)=w==width&&h==height
    fun count()=covered.count{it}
    fun removeDrawing(pixels:IntArray){
        require(pixels.size==covered.size)
        for(y in 0 until height){
            var x=0
            while(x<width){
                if(!covered[y*width+x]){x++;continue}
                val start=x
                while(x<width&&covered[y*width+x])x++
                val end=x
                val left=if(start>0)pixels[y*width+start-1]else null
                val right=if(end<width)pixels[y*width+end]else null
                if(left==null&&right==null)continue
                for(k in start until end){
                    pixels[y*width+k]=if(left!=null&&(right==null||k-start<end-k))left else right!!
                }
            }
        }
    }
    fun heavilyCovered(scene:ScreenTable,ball:ScreenBall):Boolean{
        val w=scene.right-scene.left;val h=scene.bottom-scene.top
        val x=scene.left+ball.x*w;val y=scene.top+ball.y*h;val radius=(w*.012).coerceAtLeast(2.0)
        var hit=0;var n=0
        for(j in -2..2)for(i in -2..2){
            if(i*i+j*j>5)continue
            val px=(x+i*radius*.4).roundToInt();val py=(y+j*radius*.4).roundToInt()
            if(px !in 0 until width||py !in 0 until height)continue
            n++;if(covered[py*width+px])hit++
        }
        return n==0||hit*3>=n
    }
    companion object{
        fun fromAlpha(w:Int,h:Int,argb:IntArray):CaptureMask{
            require(argb.size==w*h)
            val mask=BooleanArray(w*h)
            for(y in 0 until h)for(x in 0 until w)if(argb[y*w+x] ushr 24>0){
                for(dy in -1..1)for(dx in -1..1){val xx=x+dx;val yy=y+dy;if(xx in 0 until w&&yy in 0 until h)mask[yy*w+xx]=true}
            }
            return CaptureMask(w,h,mask)
        }
    }
}
