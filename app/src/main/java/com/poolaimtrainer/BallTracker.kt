package com.poolaimtrainer
import kotlin.math.*
class BallTracker {
    private data class Track(var ball:ScreenBall,val history:ArrayDeque<BallKind>,var confirmed:BallKind=BallKind.UNKNOWN,var consecutive:Int=1,var missed:Int=0,var ambiguous:Int=1)
    private val tracks=mutableListOf<Track>()
    private var bounds:List<Int>?=null
    private var cue:ScreenBall?=null
    data class WhiteState(val ball:ScreenBall?,val source:String,val missed:Int)
    private var cueMisses=0
    private var cueSource="perdida"
    private var dx=0.0;private var dy=0.0
    private var lastMeasured:ScreenBall?=null
    fun whiteState()=WhiteState(cue,cueSource,cueMisses)
    fun reset(){tracks.clear();bounds=null;cue=null;cueMisses=0;cueSource="perdida";dx=0.0;dy=0.0;lastMeasured=null}
    private fun miss(){
        cueMisses=(cueMisses+1).coerceAtMost(Int.MAX_VALUE-1)
        val previous=cue
        if(previous!=null&&cueMisses<=3){
            cue=previous.copy(x=(previous.x+dx).coerceIn(.012,.988),y=(previous.y+dy).coerceIn(.024,.976))
            cueSource="retida"
        }else{cue=null;lastMeasured=null;dx=0.0;dy=0.0;cueSource="perdida"}
    }
    fun missingScene():WhiteState{
        // Keep the original colored-track reset behavior; only the white anchor survives.
        tracks.clear()
        miss()
        return whiteState()
    }
    private fun distance(a:ScreenBall,b:ScreenBall,w:Int,h:Int)=hypot((a.x-b.x)*w,(a.y-b.y)*h)
    fun update(scene:ScreenTable):ScreenTable {
        val w=scene.right-scene.left;val h=scene.bottom-scene.top
        val key=listOf(scene.left,scene.top,scene.right,scene.bottom)
        if(bounds?.zip(key)?.any{(a,b)->abs(a-b)>8}==true)reset()
        bounds=key
        val raw=scene.balls+scene.tentative
        val previous=cue
        val whites=raw.filter{it.kind==BallKind.WHITE&&!it.tentative}
        val gate=50.0*w/604.0
        var chosen=whites.singleOrNull()
        if(chosen==null&&whites.size>1&&previous!=null){
            val sorted=whites.sortedBy{distance(previous,it,w,h)}
            if(distance(previous,sorted[0],w,h)<gate&&distance(previous,sorted[1],w,h)-distance(previous,sorted[0],w,h)>w*.012)chosen=sorted[0]
        }
        var source=if(chosen!=null)"raw" else "perdida"
        if(chosen==null&&previous!=null&&whites.isEmpty()){
            val candidates=raw.filter{it.kind==BallKind.UNKNOWN&&!it.tentative&&it.neutral>=.72&&it.brightness>=135&&distance(previous,it,w,h)<gate*.35}
            if(candidates.size==1){chosen=candidates[0];source="fallback"}
        }
        if(chosen!=null){
            // SUPOSIÇÃO: consecutive samples of the same scene approximate one frame interval.
            // Bound extrapolation to avoid teleporting an unobserved cue.
            val last=lastMeasured
            if(last!=null){
                val interval=cueMisses+1.0
                val vx=(chosen.x-last.x)/interval;val vy=(chosen.y-last.y)/interval
                if(hypot(vx*w,vy*h)<=gate){dx=vx;dy=vy}else{dx=0.0;dy=0.0}
            }else{dx=0.0;dy=0.0}
            cue=chosen.copy(kind=BallKind.WHITE);lastMeasured=cue;cueMisses=0;cueSource=source
        }else{miss();source=cueSource}
        val observations=raw.filter{it!==chosen}.map{if(it.kind==BallKind.WHITE)it.copy(kind=BallKind.UNKNOWN)else it}
        data class Edge(val track:Int,val observation:Int,val distance:Double)
        val edges=tracks.flatMapIndexed{i,t->observations.mapIndexedNotNull{j,b->val d=distance(t.ball,b,w,h);if(d<w*.024)Edge(i,j,d)else null}}.sortedBy{it.distance}
        val usedTracks=mutableSetOf<Int>();val usedObs=mutableSetOf<Int>()
        for(e in edges){
            if(e.track in usedTracks||e.observation in usedObs)continue
            usedTracks.add(e.track);usedObs.add(e.observation)
            val t=tracks[e.track];val b=observations[e.observation]
            t.consecutive=if(t.missed==0)t.consecutive+1 else 1
            if(t.missed>0)t.history.clear()
            t.missed=0;t.ball=b;t.history.addLast(b.kind)
            while(t.history.size>10)t.history.removeFirst()
            val hist=t.history.toList()
            val colors=hist.filter{it==BallKind.SOLID||it==BallKind.STRIPE}
            val alternating=colors.size>=4&&colors.zipWithNext().count{it.first!=it.second}>=3
            val majority=hist.filter{it!=BallKind.UNKNOWN}.groupingBy{it}.eachCount().maxByOrNull{it.value}
            if(alternating){t.confirmed=BallKind.UNKNOWN;t.ambiguous++}
            else if(majority!=null&&majority.value>=6){t.confirmed=majority.key;t.ambiguous=0}
            else if(t.confirmed==BallKind.UNKNOWN||(b.kind!=BallKind.UNKNOWN&&b.kind!=t.confirmed))t.ambiguous++
            else t.ambiguous=0
        }
        tracks.forEachIndexed{i,t->if(i !in usedTracks){t.missed++;t.consecutive=0}}
        tracks.removeAll{it.missed>=3}
        observations.forEachIndexed{i,b->if(i !in usedObs)tracks.add(Track(b,ArrayDeque(listOf(b.kind))))}
        val visible=tracks.filter{it.missed==0&&(!it.ball.tentative||it.consecutive>=2)}
        val stable=visible.map{it.ball.copy(kind=it.confirmed)}.filter{b->cue?.let{distance(it,b,w,h)>w*.018}?:true}.toMutableList()
        val blacks=stable.indices.filter{stable[it].kind==BallKind.BLACK}.sortedByDescending{stable[it].confidence}
        for(i in blacks.drop(1))stable[i]=stable[i].copy(kind=BallKind.UNKNOWN)
        for(kind in listOf(BallKind.SOLID,BallKind.STRIPE)){
            val ids=stable.indices.filter{stable[it].kind==kind}.sortedByDescending{stable[it].confidence}
            for(i in ids.drop(7))stable[i]=stable[i].copy(kind=BallKind.UNKNOWN)
        }
        val ordered=listOfNotNull(cue)+stable.sortedWith(compareByDescending<ScreenBall>{it.kind!=BallKind.UNKNOWN}.thenByDescending{it.confidence}).take(if(cue==null)16 else 15)
        val unknown=ordered.count{it.kind==BallKind.UNKNOWN}
        val consistent=cue!=null&&cueMisses==0&&unknown<3&&visible.none{it.ambiguous>=10}
        val rawCounts=BallKind.values().joinToString{kind->"$kind=${scene.balls.count{it.kind==kind}}"}
        val stableCounts=BallKind.values().joinToString{kind->"$kind=${ordered.count{it.kind==kind}}"}
        val details=visible.take(16).mapIndexed{i,t->"#${i+1} raw=${t.ball.kind}, voto=${t.confirmed}, anel_ext=${if(t.ball.outerWhite<0) "N/D" else (100*t.ball.outerWhite).roundToInt().toString()+"%"}, raio=${String.format(java.util.Locale.ROOT,"%.1f",t.ball.radius)}"}.joinToString(" ; ")
        return scene.copy(balls=ordered,tentative=emptyList(),whiteSource=source,whiteMissed=cueMisses,consistent=consistent,diagnostics=scene.diagnostics+" | raw[$rawCounts] | voto[$stableCounts] | rastros=${tracks.size} | historico_max=${visible.maxOfOrNull{it.history.size}?:0} | duplicadas_black=${(blacks.size-1).coerceAtLeast(0)} | ambiguas_persistentes=${visible.count{it.ambiguous>=10}} | branca_fonte=$source | branca_ausente_frames=$cueMisses | classificacao_consistente=$consistent | por_bola=[$details]")
    }
}
