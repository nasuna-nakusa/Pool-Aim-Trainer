package com.poolaimtrainer

import kotlin.math.*

enum class BallKind { WHITE, BLACK, SOLID, STRIPE, UNKNOWN }
data class ScreenBall(val x:Double,val y:Double,val kind:BallKind,val confidence:Double=0.0,val tentative:Boolean=false,val neutral:Double=0.0,val brightness:Double=0.0,val outerWhite:Double=-1.0,val radius:Double=0.0)
data class ScreenTable(val left:Int,val top:Int,val right:Int,val bottom:Int,val balls:List<ScreenBall>,val diagnostics:String="",val tentative:List<ScreenBall> = emptyList(),val whiteSource:String="perdida",val whiteMissed:Int=0,val consistent:Boolean=false,val aimAngle:Double?=null,val aimMillis:Double=0.0,val feltCalibration:FeltRange?=null,val visualAim:VisualAimPlanner.Result?=null)
class TableCache { internal var table:ScreenTable?=null;internal var felt=-1;internal var w=0;internal var h=0;internal var frames=0;fun reset(){table=null;felt=-1;w=0;h=0;frames=0} }
/** Local heuristic for flat, overhead, uniformly colored pool tables. No network. */
object TableVision {
    private fun rgb(c:Int)=intArrayOf((c ushr 16) and 255,(c ushr 8) and 255,c and 255)
    private fun hue(c:Int):Int {
        val r=(c ushr 16) and 255; val g=(c ushr 8) and 255; val b=c and 255
        val hi=max(r,max(g,b));val lo=min(r,min(g,b));val d=hi-lo
        if(hi<40 || d<35 || d*100<hi*29)return -1
        val h=when(hi){r->60.0*(g-b)/d;g->120.0+60.0*(b-r)/d;else->240.0+60.0*(r-g)/d}
        return (((h+360.0)%360)/20).toInt()
    }
    private fun near(a:Int,b:Int):Boolean=a>=0 && b>=0 && min(abs(a-b),18-abs(a-b))<=1
    fun classify(pixels:IntArray):BallKind=classifyEvidence(pixels).first
    private fun classifyEvidence(pixels:IntArray):Pair<BallKind,Double>{
        if(pixels.isEmpty())return BallKind.UNKNOWN to 0.0
        var white=0;var black=0;var chromatic=0
        for(c in pixels){
            val r=(c ushr 16) and 255;val g=(c ushr 8) and 255;val b=c and 255
            val hi=max(r,max(g,b));val lo=min(r,min(g,b));val delta=hi-lo
            if(lo>145&&delta<65)white++
            else if(hi<40&&delta*255<=80*hi)black++
            else if(delta>40&&hi>85)chromatic++
        }
        val n=pixels.size.toDouble();val w=white/n;val k=black/n;val col=chromatic/n
        return when{
            w>.72&&col<.18->BallKind.WHITE to w
            k>.60->BallKind.BLACK to k
            w>.40&&col>=.18->BallKind.STRIPE to min(1.0,w+col)
            w<.20&&col>=.48->BallKind.SOLID to col
            else->BallKind.UNKNOWN to 0.0
        }
    }
    // Preserve the original classifier; only attach evidence used by the independent tracker.
    private fun observation(sample:IntArray,x:Double,y:Double,pixels:IntArray,w:Int,cx:Double,cy:Double,radius:Double):ScreenBall {
        val (baseKind,baseConfidence)=classifyEvidence(sample)
        val evidence=ringEvidence(pixels,w,cx,cy,radius)
        val kind=if(baseKind==BallKind.WHITE||baseKind==BallKind.BLACK)baseKind else evidence.first
        val confidence=if(kind==baseKind)baseConfidence else if(kind==BallKind.UNKNOWN)0.0 else .65
        var neutral=0;var sum=0L
        for(c in sample){
            val r=(c ushr 16) and 255;val g=(c ushr 8) and 255;val b=c and 255
            val hi=max(r,max(g,b));val lo=min(r,min(g,b))
            if(hi>0&&(hi-lo)*255<65*hi)neutral++
            sum+=hi
        }
        val n=sample.size.coerceAtLeast(1).toDouble()
        return ScreenBall(x,y,kind,confidence,neutral=neutral/n,brightness=sum/n,outerWhite=evidence.second,radius=radius)
    }
    // SUPOSIÇÃO: the detected radius approximates the visible disk; sample only its interior.
    internal fun ringEvidence(pixels:IntArray,w:Int,cx:Double,cy:Double,radius:Double):Pair<BallKind,Double>{
        if(w<=0||radius<2||pixels.size%w!=0)return BallKind.UNKNOWN to -1.0
        val h=pixels.size/w
        val totals=IntArray(3);val whites=IntArray(3);val hues=Array(3){IntArray(18)}
        for(y in max(0,floor(cy-radius).toInt())..min(h-1,ceil(cy+radius).toInt()))for(x in max(0,floor(cx-radius).toInt())..min(w-1,ceil(cx+radius).toInt())){
            val d=hypot(x-cx,y-cy)/radius
            if(d>1.0)continue
            val ring=if(d>=.75)0 else if(d>=.40)1 else 2
            val c=pixels[y*w+x];val rr=(c ushr 16) and 255;val g=(c ushr 8) and 255;val b=c and 255
            val hi=max(rr,max(g,b));val lo=min(rr,min(g,b))
            totals[ring]++
            if(lo>145&&hi-lo<65)whites[ring]++
            val k=hue(c);if(k>=0)hues[ring][k]++
        }
        if(totals.any{it==0})return BallKind.UNKNOWN to -1.0
        val outer=whites[0].toDouble()/totals[0]
        val dominant=(0..17).maxByOrNull{k->hues[1][k]+hues[2][k]}?:0
        val chromatic=(hues[1][dominant]+hues[2][dominant]).toDouble()/(totals[1]+totals[2])
        val kind=when{chromatic<.20->BallKind.UNKNOWN;outer>.40->BallKind.STRIPE;outer<.20->BallKind.SOLID;else->BallKind.UNKNOWN}
        return kind to outer
    }
    // Remove narrow connections before computing connected components.
    private fun openMask(mask:BooleanArray,w:Int,h:Int,left:Int,top:Int,right:Int,bottom:Int,radius:Int):BooleanArray {
        val offsets=mutableListOf<Pair<Int,Int>>()
        for(dy in -radius..radius)for(dx in -radius..radius)if(dx*dx+dy*dy<=radius*radius)offsets.add(dx to dy)
        val eroded=BooleanArray(mask.size)
        for(y in top+radius until bottom-radius)for(x in left+radius until right-radius){
            val i=y*w+x
            if(mask[i]&&offsets.all{(dx,dy)->mask[i+dy*w+dx]})eroded[i]=true
        }
        val opened=BooleanArray(mask.size)
        for(y in top+radius until bottom-radius)for(x in left+radius until right-radius){
            val i=y*w+x
            if(eroded[i])for((dx,dy) in offsets)opened[i+dy*w+dx]=true
        }
        return opened
    }
    fun detect(w:Int,h:Int,pixels:IntArray,cache:TableCache?=null,calibration:FeltRange?=null,autoCalibration:Boolean=false,overlayMask:OverlayPixelFilter.Mask?=null,report:(String)->Unit={}):ScreenTable? {
        report("validar_frame")
        if(w<160 || h<100 || pixels.size!=w*h)return null
        var selected:ScreenTable?=null
        var fallbackRange:FeltRange?=null
        var felt=-1
        var cacheHit=false
        if(cache!=null){
            if(cache.w!=w||cache.h!=h)cache.reset()
            val old=cache.table
            if(old!=null&&cache.frames<10){
                var matching=0;var samples=0
                val dx=max(4,(old.right-old.left)/12);val dy=max(4,(old.bottom-old.top)/8)
                for(y in old.top+dy until old.bottom-dy step dy)for(x in old.left+dx until old.right-dx step dx){samples++;if(near(hue(pixels[y*w+x]),cache.felt))matching++}
                if(samples>0&&matching*100>=samples*60){selected=old;felt=cache.felt;cacheHit=true;cache.frames++}
            }
        }
        // Saved range is used on a later session; keep original detector as baseline.
        if(selected==null&&autoCalibration&&calibration!=null){
            val saved=FeltCalibration.locate(w,h,pixels,listOf(calibration),report)
            if(saved!=null){selected=saved.table;fallbackRange=saved.range}
        }
        if(selected==null){
        report("histograma_feltro")
        val step=max(2,w/240);val gw=w/step;val gh=h/step
        val grid=IntArray(gw*gh){i->hue(pixels[(i/gw*step)*w+i%gw*step])}
        val counts=IntArray(18)
        for(y in gh/5 until gh*4/5)for(x in gw/8 until gw*7/8){val k=grid[y*gw+x];if(k>=0)counts[k]++}
        var best:ScreenTable?=null;var bestFill=-1.0;var bestArea=0;var acceptedDimensions=0;var largestRejectedArea=0;var largestRejected="nenhum"
        var examined=0;var rejectedDimensions=0;var rejectedRatio=0;var rejectedFill=0
        var largestArea=0;var largestInfo="nenhum"
        report("componentes_mesa")
        for(k in counts.indices.sortedByDescending{counts[it]}.take(5)){
            if(counts[k]<gw*gh/40)continue
            val seen=BooleanArray(grid.size);val q=IntArray(grid.size)
            for(start in grid.indices){
                if(seen[start] || !near(grid[start],k))continue
                var head=0;var tail=1;q[0]=start;seen[start]=true
                var x0=gw;var y0=gh;var x1=0;var y1=0
                while(head<tail){
                    val i=q[head++];val x=i%gw;val y=i/gw
                    x0=min(x0,x);x1=max(x1,x);y0=min(y0,y);y1=max(y1,y)
                    fun add(j:Int){if(!seen[j] && near(grid[j],k)){seen[j]=true;q[tail++]=j}}
                    if(x>0)add(i-1);if(x<gw-1)add(i+1);if(y>0)add(i-gw);if(y<gh-1)add(i+gw)
                }
                val bw=x1-x0+1;val bh=y1-y0+1;val ratio=bw.toDouble()/bh;val fill=tail.toDouble()/(bw*bh)
                examined++
                if(bw*bh>largestArea){largestArea=bw*bh;largestInfo="bin=$k,${bw*step}x${bh*step},preenchimento=${(fill*100).roundToInt()}%"}
                val reason=TableBounds.reason(bw*step,bh*step,w,h,fill)
                if(reason!=null){
                    when{reason.startsWith("aspect")->rejectedRatio++;reason.startsWith("fill")->rejectedFill++;else->rejectedDimensions++}
                    if(bw*bh>largestRejectedArea){largestRejectedArea=bw*bh;largestRejected=TableBounds.describe(bw*step,bh*step,fill)+" | motivo="+reason}
                    continue
                }
                acceptedDimensions++
                if(TableBounds.better(fill,bw*bh,bestFill,bestArea)){
                    bestFill=fill;bestArea=bw*bh;felt=k
                    best=ScreenTable(x0*step,y0*step,min(w-1,(x1+1)*step),min(h-1,(y1+1)*step),emptyList())
                }
            }
        }
        if(largestRejectedArea>0)report("detect.dimensao_rejeitada | "+largestRejected)
        report("detect.dimensao_contagem | aceitas=$acceptedDimensions rejeitadas=${rejectedDimensions+rejectedRatio+rejectedFill}")
        val found=best
        if(found!=null){
            report("detect.dimensao_aceita | "+TableBounds.describe(found.right-found.left,found.bottom-found.top,bestFill))
            selected=found
            cache?.let{it.table=found;it.felt=felt;it.w=w;it.h=h;it.frames=1}
        }else{
            val reason="examinados=$examined | rejeitados_dimensao=$rejectedDimensions | rejeitados_proporcao=$rejectedRatio | rejeitados_preenchimento=$rejectedFill | maior=$largestInfo | bins="+counts.indices.sortedByDescending{counts[it]}.take(3).joinToString{ "$it:${counts[it]}" }
            if(autoCalibration){
                report("detect.histograma_sem_mesa | "+reason)
                val fallback=FeltCalibration.locate(w,h,pixels,FeltCalibration.defaults,report)
                if(fallback!=null){selected=fallback.table;fallbackRange=fallback.range}
            }
            if(selected==null){report("mesa_sem_candidato | "+reason);return null}
        }
        }
        val t=selected?:return null
        fun isFelt(c:Int):Boolean=fallbackRange?.matches(FeltCalibration.hsv(c))?:near(hue(c),felt)
        if(overlayMask!=null&&overlayMask.fraction(t.left,t.top,t.right,t.bottom)>.10){
            var valid=0;var sampled=0
            for(y in t.top until t.bottom step 3)for(x in t.left until t.right step 3){if(overlayMask.covered[y*w+x])continue;sampled++;if(isFelt(pixels[y*w+x]))valid++}
            if(sampled==0||valid.toDouble()/sampled<.63){report("mesa_rejeitada_overlay");return null}
        }
        if(autoCalibration&&fallbackRange==null&&felt>=0){val name=FeltCalibration.defaults.firstOrNull{it.name!="cinza"&&(felt*10+5) in it.hMin..it.hMax}?.name?:"histograma";report("detect.mesa tentativas=[histograma] sucesso=$name area=${((t.right-t.left).toDouble()*(t.bottom-t.top)*100/(w*h)).roundToInt()}%")}
        report("mesa_validada")
        val width=t.right-t.left;val height=t.bottom-t.top
        val r=width*0.012; if(r<3)return null
        val left=t.left+1;val top=t.top+1;val right=t.right-1;val bottom=t.bottom-1
        val foreground=BooleanArray(w*h)
        for(y in top until bottom)for(x in left until right)foreground[y*w+x]=!isFelt(pixels[y*w+x])
        val kernelRadius=(r*.28).roundToInt().coerceIn(1,4)
        report("abertura_morfologica")
        val opened=openMask(foreground,w,h,left,top,right,bottom,kernelRadius)
        val visited=BooleanArray(w*h);val queue=IntArray(w*h);val out=mutableListOf<ScreenBall>()
        report("componentes_bolas")
        var components=0;var rejectedSize=0;var rejectedShape=0;var rejectedPocket=0
        val pocketPositions=listOf(t.left to t.top,(t.left+t.right)/2 to t.top,t.right to t.top,t.left to t.bottom,(t.left+t.right)/2 to t.bottom,t.right to t.bottom)
        // Segment non-felt regions; reject elongated cue sticks, guidelines and rail fragments.
        for(y in top until bottom)for(x in left until right){
            val start=y*w+x
            if(visited[start] || !opened[start])continue
            components++
            var head=0;var tail=1;queue[0]=start;visited[start]=true
            var x0=x;var x1=x;var y0=y;var y1=y
            while(head<tail){
                val i=queue[head++];val xx=i%w;val yy=i/w
                x0=min(x0,xx);x1=max(x1,xx);y0=min(y0,yy);y1=max(y1,yy)
                fun add(j:Int){if(!visited[j] && opened[j]){visited[j]=true;queue[tail++]=j}}
                if(xx>left)add(i-1);if(xx<right-1)add(i+1);if(yy>top)add(i-w);if(yy<bottom-1)add(i+w)
            }
            val bw=x1-x0+1;val bh=y1-y0+1
            if(bw !in (r*1.5).toInt()..(r*2.9).toInt() || bh !in (r*1.5).toInt()..(r*2.9).toInt()){rejectedSize++;continue}
            if(bw.toDouble()/bh !in 0.65..1.55 || tail.toDouble()/(bw*bh)<0.48){rejectedShape++;continue}
            val cx=(x0+x1)/2.0;val cy=(y0+y1)/2.0
            if(pocketPositions.any{hypot(cx-it.first,cy-it.second)<r*2.1}){rejectedPocket++;continue}
            val sample=ArrayList<Int>()
            val rr=min(bw,bh)*0.43
            if(overlayMask?.diskFraction(cx,cy,rr)?.let{it>.50}==true)continue
            for(yy in y0..y1)for(xx in x0..x1)if(hypot(xx-cx,yy-cy)<=rr)sample.add(pixels[yy*w+xx])
            out.add(observation(sample.toIntArray(),(cx-t.left)/width,(cy-t.top)/height,pixels,w,cx,cy,min(bw,bh)*.5))
        }
        val componentAccepted=out.size
        var rejectedRadius=0
        fun medianRadius(values:List<Double>):Double{val s=values.filter{it>0}.sorted();return if(s.isEmpty())r else (s[(s.size-1)/2]+s[s.size/2])/2}
        var radiusMedian=medianRadius(out.map{it.radius})
        if(out.size>=3){val before=out.size;out.removeAll{it.radius<.6*radiusMedian||it.radius>1.4*radiusMedian};rejectedRadius+=before-out.size}
        var circleCount=0;var added=0;var ambiguous=0;val tentative=mutableListOf<ScreenBall>()
        if(out.size<16){
            report("votacao_circular")
            val circles=CircleCandidates.find(w,h,pixels,left,top,right,bottom,r)
            circleCount=circles.size
            if(out.size<3)radiusMedian=medianRadius(out.map{it.radius}+circles.map{it.radius.toDouble()})
            for(c in circles){
                if(c.radius<.6*radiusMedian||c.radius>1.4*radiusMedian){rejectedRadius++;continue}
                if(pocketPositions.any{hypot((c.x-it.first).toDouble(),(c.y-it.second).toDouble())<r*2.1})continue
                if(out.any{hypot(it.x*width+t.left-c.x,it.y*height+t.top-c.y)<max(r,c.radius.toDouble())*1.4})continue
                val sample=ArrayList<Int>()
                val rr=c.radius*.70
                if(overlayMask?.diskFraction(c.x.toDouble(),c.y.toDouble(),rr)?.let{it>.50}==true)continue
                for(y in c.y-c.radius..c.y+c.radius)for(x in c.x-c.radius..c.x+c.radius)if(hypot((x-c.x).toDouble(),(y-c.y).toDouble())<=rr)sample.add(pixels[y*w+x])
                if(sample.isEmpty())continue
                val candidate=observation(sample.toIntArray(),(c.x-t.left).toDouble()/width,(c.y-t.top).toDouble()/height,pixels,w,c.x.toDouble(),c.y.toDouble(),c.radius.toDouble())
                if(sample.count{isFelt(it)}>.75*sample.size){ambiguous++;tentative.add(candidate.copy(kind=BallKind.UNKNOWN,confidence=0.0,tentative=true));continue}
                out.add(candidate);added++
                if(out.size>=16)break
            }
        }
        val invalidGroup=out.count{it.kind==BallKind.SOLID}>7||out.count{it.kind==BallKind.STRIPE}>7||out.count{it.kind==BallKind.BLACK}>1
        val learned=if(autoCalibration){
            val winner=fallbackRange?:FeltCalibration.defaults.firstOrNull{range->(felt*10+5) in range.hMin..range.hMax&&range.name!="cinza"}
            winner?.let{FeltCalibration.estimate(w,h,pixels,t,it)}
        }else null
        report("vision.raio_mediana="+String.format(java.util.Locale.ROOT,"%.2f",radiusMedian)+" | bolas_validas=${out.size} | bolas_rejeitadas_raio=$rejectedRadius")
        report("concluido")
        return t.copy(feltCalibration=learned,balls=out.take(16),tentative=tentative.take(16),diagnostics="cache_mesa=$cacheHit | felt_bin=$felt | opening_radius=$kernelRadius | components=$components | rejected_size=$rejectedSize | rejected_shape=$rejectedShape | rejected_pocket=$rejectedPocket | component_accepted=$componentAccepted | circle_candidates=$circleCount | circle_added=$added | circle_ambiguous=$ambiguous | accepted=${out.size} | vision.raio_mediana=$radiusMedian | bolas_validas=${out.size} | bolas_rejeitadas_raio=$rejectedRadius | raw_classificacao_consistente=${!invalidGroup}")
    }
}
