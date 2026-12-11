package com.poolaimtrainer

import kotlin.math.*

/** Grayscale Canny-style edges and cue-constrained line Hough voting, on the actual table ROI. */
object AimLineDetector {
    data class Line(val origin:Vec,val end:Vec,val direction:Vec,val length:Double)
    data class Reading(val line:Line?,val lines:Int,val filtered:Int)
    private data class Peak(val angle:Int,val rho:Int,val votes:Int)
    private val cosines=DoubleArray(180){cos(Math.toRadians(it.toDouble()))}
    private val sines=DoubleArray(180){sin(Math.toRadians(it.toDouble()))}

    // SUPOSIÇÃO: the visible guide is a bright stroke on the felt, not an arbitrary dark edge.
    // Standard grayscale Sobel, nonmaximum suppression, 50/150 hysteresis.
    fun read(w:Int,h:Int,pixels:IntArray,t:ScreenTable,cue:ScreenBall):Reading{
        val tw=t.right-t.left;val th=t.bottom-t.top
        if(w<3||h<3||pixels.size!=w*h||tw<60||th<60||t.left<0||t.top<0||t.right>w||t.bottom>h)return Reading(null,0,0)
        val cx=cue.x*tw;val cy=cue.y*th
        val gray=IntArray(tw*th)
        for(y in 0 until th)for(x in 0 until tw){
            val c=pixels[(y+t.top)*w+x+t.left]
            gray[y*tw+x]=(77*((c ushr 16)and 255)+150*((c ushr 8)and 255)+29*(c and 255)) ushr 8
        }
        val mag=IntArray(gray.size);val orientation=ByteArray(gray.size)
        for(y in 1 until th-1)for(x in 1 until tw-1){
            val i=y*tw+x
            val gx=gray[i-tw+1]+2*gray[i+1]+gray[i+tw+1]-gray[i-tw-1]-2*gray[i-1]-gray[i+tw-1]
            val gy=gray[i+tw-1]+2*gray[i+tw]+gray[i+tw+1]-gray[i-tw-1]-2*gray[i-tw]-gray[i-tw+1]
            val m=abs(gx)+abs(gy);if(m<50)continue
            if(max(gray[i],max(max(gray[i-1],gray[i+1]),max(gray[i-tw],gray[i+tw])))<140)continue
            mag[i]=m
            val a=((Math.toDegrees(atan2(gy.toDouble(),gx.toDouble()))+180.0)%180.0).roundToInt()%180
            orientation[i]=(((a+22)/45)%4).toByte()
        }
        val edge=ByteArray(gray.size);val q=IntArray(gray.size);var tail=0
        val offsets=intArrayOf(1,tw+1,tw,tw-1)
        for(y in 2 until th-2)for(x in 2 until tw-2){
            val i=y*tw+x;val m=mag[i];if(m<50)continue
            val d=offsets[orientation[i].toInt()]
            if(m<mag[i-d]||m<mag[i+d])continue
            edge[i]=if(m>=150)2 else 1
            if(edge[i].toInt()==2)q[tail++]=i
        }
        var head=0
        while(head<tail){
            val i=q[head++];val x=i%tw;val y=i/tw
            for(dy in -1..1)for(dx in -1..1){
                val xx=x+dx;val yy=y+dy
                if(xx !in 1 until tw-1||yy !in 1 until th-1)continue
                val j=yy*tw+xx;if(edge[j].toInt()==1){edge[j]=2;q[tail++]=j}
            }
        }
        // Line angle bins are direction angles; rho is normal distance to cue center.
        val stride=83;val acc=IntArray(180*stride);val rhoOffset=41
        for(k in 0 until tail){
            val i=q[k];val x=i%tw-cx;val y=i/tw-cy
            // SUPOSIÇÃO: rasterized shallow diagonals have staircase gradients, so
            // gradient orientation is not a reliable hard constraint on line angle.
            // Vote across the requested angle range, keeping only lines near the cue.
            for(a in 5..175){
                val rho=(-x*sines[a]+y*cosines[a]).roundToInt()
                if(abs(rho)<=40)acc[a*stride+rho+rhoOffset]++
            }
        }
        val peaks=mutableListOf<Peak>()
        for(a in 5..175)for(r in -40..40){
            val votes=acc[a*stride+r+rhoOffset]
            if(votes>=40)peaks.add(Peak(a,r,votes))
        }
        val unique=mutableListOf<Peak>()
        for(p in peaks.sortedByDescending{it.votes}){
            if(unique.any{abs(it.angle-p.angle)<=2&&abs(it.rho-p.rho)<=2})continue
            unique.add(p);if(unique.size>=48)break
        }
        val candidates=mutableListOf<Line>();var lineCount=0
        val maxProjection=ceil(hypot(tw.toDouble(),th.toDouble())).toInt()+2
        for(p in unique){
            val dx=cosines[p.angle];val dy=sines[p.angle]
            val support=BooleanArray(2*maxProjection+1)
            for(k in 0 until tail){
                val i=q[k];val x=i%tw-cx;val y=i/tw-cy
                if(abs(-x*dy+y*dx-p.rho)>1.5)continue
                val u=(x*dx+y*dy).roundToInt()+maxProjection
                if(u in support.indices)support[u]=true
            }
            var first=-1;var last=-1;var count=0
            fun finish(){
                if(first<0||last-first<=50||count<40)return
                lineCount++
                if(count.toDouble()/(last-first+1)<.55)return
                val a=Vec(cx-dy*p.rho+dx*(first-maxProjection),cy+dx*p.rho+dy*(first-maxProjection))
                val b=Vec(cx-dy*p.rho+dx*(last-maxProjection),cy+dx*p.rho+dy*(last-maxProjection))
                val center=Vec(cx,cy)
                val near=if((a-center).length()<=(b-center).length())a else b
                val far=if(near==a)b else a
                if((near-center).length()>=40)return
                if((far-center).length()<=(near-center).length()+30)return
                val direction=(far-near).unit()
                candidates.add(Line(near,far,direction,(far-near).length()))
            }
            for(i in support.indices)if(support[i]){
                if(last>=0&&i-last>11){finish();first=-1;count=0}
                if(first<0)first=i
                last=i;count++
            }
            finish()
        }
        val center=Vec(cx,cy)
        val best=candidates.sortedWith(compareByDescending<Line>{it.length}.thenBy{(it.origin-center).length()}).firstOrNull()
        return Reading(best,lineCount,candidates.size)
    }
}
