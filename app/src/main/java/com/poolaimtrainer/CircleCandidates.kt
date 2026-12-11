package com.poolaimtrainer

import kotlin.math.*

internal data class CircleCandidate(val x:Int,val y:Int,val radius:Int,val support:Int,val votes:Int)

/** Gradient-directed circle voting; independent of connected component dimensions. */
internal object CircleCandidates {
    fun find(w:Int,h:Int,pixels:IntArray,left:Int,top:Int,right:Int,bottom:Int,nominal:Double):List<CircleCandidate>{
        if(w<3||h<3||pixels.size!=w*h||nominal<3)return emptyList()
        val l=left.coerceIn(1,w-2);val t=top.coerceIn(1,h-2)
        val r=right.coerceIn(l+1,w-1);val b=bottom.coerceIn(t+1,h-1)
        val lo=(nominal*.75).roundToInt().coerceAtLeast(3)
        val hi=(nominal*1.55).roundToInt().coerceIn(lo,32)
        val n=w*h
        val gx=FloatArray(n);val gy=FloatArray(n);val strength=FloatArray(n)
        val accum=Array(hi-lo+1){IntArray(n)}
        for(y in t until b)for(x in l until r){
            val i=y*w+x
            var dx=0;var dy=0;var best=0
            for(shift in 0..16 step 8){
                val xx=((pixels[i+1] ushr shift) and 255)-((pixels[i-1] ushr shift) and 255)
                val yy=((pixels[i+w] ushr shift) and 255)-((pixels[i-w] ushr shift) and 255)
                val q=xx*xx+yy*yy
                if(q>best){best=q;dx=xx;dy=yy}
            }
            if(best<625)continue
            val m=sqrt(best.toFloat());strength[i]=m;gx[i]=dx/m;gy[i]=dy/m
            for(rad in lo..hi)for(sign in -1..1 step 2){
                val xx=(x+sign*rad*gx[i]).roundToInt();val yy=(y+sign*rad*gy[i]).roundToInt()
                if(xx>=l+rad+2&&xx<r-rad-2&&yy>=t+rad+2&&yy<b-rad-2){val votes=accum[rad-lo];for(dy in -1..1){val j=(yy+dy)*w+xx;votes[j-1]++;votes[j]++;votes[j+1]++}}
            }
        }
        val dirs=List(24){i->val a=i*2*PI/24;cos(a) to sin(a)}
        val proposals=ArrayList<CircleCandidate>()
        for(y in t+lo+2 until b-lo-2)for(x in l+lo+2 until r-lo-2){
            for(radius in lo..hi){
            val votes=accum[radius-lo]
            val v=votes[y*w+x]
            if(v<8||x-radius-1<l||x+radius+1>=r||y-radius-1<t||y+radius+1>=b)continue
            val center=y*w+x
            if(v<votes[center-1]||v<votes[center+1]||v<votes[center-w]||v<votes[center+w])continue
            var hits=0
            for((cx,sy) in dirs){
                var ok=false
                for(offset in -1..1){
                    val xx=(x+(radius+offset)*cx).roundToInt();val yy=(y+(radius+offset)*sy).roundToInt()
                    val j=yy*w+xx
                    if(strength[j]>=25&&abs(gx[j]*cx+gy[j]*sy)>=.65){ok=true;break}
                }
                if(ok)hits++
            }
            if(hits>=16)proposals.add(CircleCandidate(x,y,radius,hits,v))
            }
        }
        val out=ArrayList<CircleCandidate>()
        for(c in proposals.sortedWith(compareByDescending<CircleCandidate>{it.support}.thenByDescending{it.votes})){
            if(out.any{hypot((it.x-c.x).toDouble(),(it.y-c.y).toDouble())<=max(it.radius,c.radius)*1.3})continue
            out.add(c);if(out.size>=32)break
        }
        return out
    }
}
