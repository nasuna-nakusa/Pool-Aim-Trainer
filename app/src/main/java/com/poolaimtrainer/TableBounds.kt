package com.poolaimtrainer
import kotlin.math.*
import java.util.Locale
internal object TableBounds {
    // SUPOSIÇÃO: thresholds refer to the 960px reference frame.
    fun reason(width:Int,height:Int,frameWidth:Int,frameHeight:Int,fill:Double):String?{
        val scale=max(frameWidth,frameHeight)/960.0
        val w=width/scale;val h=height/scale;val aspect=width.toDouble()/max(1,height)
        return when{
            w<350->"width<min_350"
            w>900->"width>max_900"
            h<200->"height<min_200"
            h>500->"height>max_500"
            aspect<0.9->"aspect<min_0.9"
            aspect>3.5->"aspect>max_3.5"
            fill<.70->"fill<min_0.70"
            width.toDouble()*height/(frameWidth.toDouble()*frameHeight)>.90->"area>max_0.90"
            else->null
        }
    }
    fun describe(w:Int,h:Int,fill:Double)=String.format(Locale.ROOT,"w=%d h=%d aspect=%.2f fill=%.2f",w,h,w.toDouble()/max(1,h),fill)
    fun better(fill:Double,area:Int,bestFill:Double,bestArea:Int)=fill>bestFill+1e-9||(abs(fill-bestFill)<=1e-9&&area>bestArea)
}
