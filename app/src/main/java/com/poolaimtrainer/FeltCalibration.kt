package com.poolaimtrainer
import kotlin.math.*

/** HSV uses OpenCV's 0..179 hue scale and 0..255 saturation/value scale. */
data class FeltRange(val name:String,val hMin:Int,val hMax:Int,val sMin:Int,val sMax:Int,val vMin:Int,val vMax:Int){
    fun values()=listOf(hMin,hMax,sMin,sMax,vMin,vMax)
    fun encode()=(listOf(name)+values().map{it.toString()}).joinToString(",")
    fun matches(hsv:Int):Boolean{
        val h=(hsv ushr 16) and 255;val s=(hsv ushr 8) and 255;val v=hsv and 255
        return h in hMin..hMax&&s in sMin..sMax&&v in vMin..vMax
    }
    companion object{
        fun decode(value:String?):FeltRange?{
            val p=value?.split(",")?:return null
            if(p.size!=7||p[0] !in listOf("verde","azul","cinza"))return null
            val n=p.drop(1).map{it.toIntOrNull()?:return null}
            if(n[0] !in 0..179||n[1] !in n[0]..179||n[2] !in 0..255||n[3] !in n[2]..255||n[4] !in 0..255||n[5] !in n[4]..255)return null
            return FeltRange(p[0],n[0],n[1],n[2],n[3],n[4],n[5])
        }
    }
}
object FeltCalibration {
    val defaults=listOf(
        FeltRange("verde",35,85,40,255,30,255),
        FeltRange("azul",90,130,40,255,30,255),
        FeltRange("cinza",0,179,0,79,60,180)
    )
    fun hsv(c:Int):Int{
        val r=(c ushr 16) and 255;val g=(c ushr 8) and 255;val b=c and 255
        val hi=max(r,max(g,b));val lo=min(r,min(g,b));val d=hi-lo
        val hue=if(d==0)0.0 else when(hi){r->60.0*(g-b)/d;g->120.0+60.0*(b-r)/d;else->240.0+60.0*(r-g)/d}
        val h=(((hue+360)%360)/2).toInt().coerceIn(0,179)
        val s=if(hi==0)0 else d*255/hi
        return (h shl 16) or (s shl 8) or hi
    }
    data class Located(val table:ScreenTable,val range:FeltRange,val area:Double)
    /** Fallback only. A uniform whole-screen patch is not a verified table. */
    fun locate(w:Int,h:Int,pixels:IntArray,ranges:List<FeltRange>,report:(String)->Unit={}):Located?{
        if(w<160||h<100||pixels.size!=w*h)return null
        val step=max(2,w/240);val gw=w/step;val gh=h/step
        val grid=IntArray(gw*gh){i->hsv(pixels[(i/gw*step)*w+i%gw*step])}
        val tried=mutableListOf<String>()
        for(range in ranges){
            tried.add(range.name)
            val seen=BooleanArray(grid.size);val queue=IntArray(grid.size)
            var best:Located?=null;var bestFill=-1.0;var bestArea=0;var accepted=0;var rejected=0;var largestRejectedArea=0;var largestRejected="nenhum"
            for(start in grid.indices){
                if(seen[start]||!range.matches(grid[start]))continue
                var head=0;var tail=1;queue[0]=start;seen[start]=true
                var x0=gw;var y0=gh;var x1=0;var y1=0
                while(head<tail){
                    val i=queue[head++];val x=i%gw;val y=i/gw
                    x0=min(x0,x);x1=max(x1,x);y0=min(y0,y);y1=max(y1,y)
                    fun add(j:Int){if(!seen[j]&&range.matches(grid[j])){seen[j]=true;queue[tail++]=j}}
                    if(x>0)add(i-1);if(x<gw-1)add(i+1);if(y>0)add(i-gw);if(y<gh-1)add(i+gw)
                }
                val bw=x1-x0+1;val bh=y1-y0+1
                val ratio=bw.toDouble()/bh;val fill=tail.toDouble()/(bw*bh)
                val area=bw.toDouble()*bh/(gw*gh)
                // SUPOSIÇÃO: table is inside the capture and does not cover its entire area.
                val reason=TableBounds.reason(bw*step,bh*step,w,h,fill)
                if(reason!=null){
                    rejected++
                    if(bw*bh>largestRejectedArea){largestRejectedArea=bw*bh;largestRejected=TableBounds.describe(bw*step,bh*step,fill)+" | motivo="+reason}
                    continue
                }
                accepted++
                if(TableBounds.better(fill,bw*bh,bestFill,bestArea)){
                    bestFill=fill;bestArea=bw*bh
                    best=Located(ScreenTable(x0*step,y0*step,min(w-1,(x1+1)*step),min(h-1,(y1+1)*step),emptyList()),range,area)
                }
            }
            if(largestRejectedArea>0)report("detect.dimensao_rejeitada | range=${range.name} | "+largestRejected)
            report("detect.dimensao_contagem | range=${range.name} aceitas=$accepted rejeitadas=$rejected")
            if(best!=null){report("detect.dimensao_aceita | range=${range.name} | "+TableBounds.describe(best.table.right-best.table.left,best.table.bottom-best.table.top,bestFill));report("detect.mesa tentativas=${tried} sucesso=${range.name} area=${(best.area*100).roundToInt()}%");return best}
        }
        report("detect.mesa tentativas=$tried sucesso=nenhum area=0%")
        return null
    }
    fun estimate(w:Int,h:Int,pixels:IntArray,t:ScreenTable,range:FeltRange):FeltRange?{
        if(w<=0||h<=0||pixels.size!=w*h)return null
        val hs=mutableListOf<Int>();val ss=mutableListOf<Int>();val vs=mutableListOf<Int>()
        for(y in max(0,t.top+3) until min(h,t.bottom-3) step 3)for(x in max(0,t.left+3) until min(w,t.right-3) step 3){
            val v=hsv(pixels[y*w+x]);if(!range.matches(v))continue
            hs.add((v ushr 16) and 255);ss.add((v ushr 8) and 255);vs.add(v and 255)
        }
        if(hs.size<100)return null
        fun percentiles(a:MutableList<Int>):Pair<Int,Int>{a.sort();return a[((a.size-1)*.05).roundToInt()] to a[((a.size-1)*.95).roundToInt()]}
        val hh=percentiles(hs);val s=percentiles(ss);val v=percentiles(vs)
        return FeltRange(range.name,if(range.name=="cinza")0 else hh.first,if(range.name=="cinza")179 else hh.second,s.first,s.second,v.first,v.second)
    }
}
