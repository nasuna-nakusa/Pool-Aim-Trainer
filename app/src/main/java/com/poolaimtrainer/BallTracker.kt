package com.poolaimtrainer

import kotlin.math.*

/** A session owns its tracks; a match is one-to-one and old observations expire. */
class BallTracker {
    private data class Track(val id:Int,var ball:ScreenBall,val history:ArrayDeque<BallKind>,var consecutive:Int=1,var missed:Int=0)
    private val tracks=mutableListOf<Track>()
    private var nextId=1
    private var bounds:List<Int>?=null
    fun reset(){tracks.clear();nextId=1;bounds=null}
    private fun distance(a:ScreenBall,b:ScreenBall,w:Int,h:Int)=hypot((a.x-b.x)*w,(a.y-b.y)*h)
    fun update(scene:ScreenTable):ScreenTable {
        val w=scene.right-scene.left;val h=scene.bottom-scene.top
        val key=listOf(scene.left,scene.top,scene.right,scene.bottom)
        if(bounds?.zip(key)?.any{(a,b)->abs(a-b)>8}==true)reset()
        bounds=key
        val raw=scene.balls+scene.tentative
        data class Edge(val track:Int,val observation:Int,val distance:Double)
        val gate=w*.024
        val edges=tracks.flatMapIndexed{i,t->raw.mapIndexedNotNull{j,b->val d=distance(t.ball,b,w,h);if(d<gate)Edge(i,j,d)else null}}.sortedBy{it.distance}
        val usedTracks=mutableSetOf<Int>();val usedObservations=mutableSetOf<Int>()
        for(e in edges){
            if(e.track in usedTracks||e.observation in usedObservations)continue
            usedTracks.add(e.track);usedObservations.add(e.observation)
            val t=tracks[e.track];val b=raw[e.observation]
            t.consecutive=if(t.missed==0)t.consecutive+1 else 1
            t.missed=0;t.ball=b
            t.history.addLast(b.kind);while(t.history.size>10)t.history.removeFirst()
        }
        tracks.forEachIndexed{i,t->if(i !in usedTracks){t.missed++;t.consecutive=0}}
        tracks.removeAll{it.missed>=3}
        raw.forEachIndexed{i,b->if(i !in usedObservations)tracks.add(Track(nextId++,b,ArrayDeque(listOf(b.kind))))}
        val visible=tracks.filter{it.missed==0&&(!it.ball.tentative||it.consecutive>=2)}
        val stable=visible.map{t->
            val counts=t.history.groupingBy{it}.eachCount()
            val winner=counts.maxByOrNull{it.value}
            val kind=if(winner!=null&&winner.value>=6)winner.key else BallKind.UNKNOWN
            t.ball.copy(kind=kind,confidence=t.ball.confidence*(winner?.value?:0)/10.0)
        }.toMutableList()
        val duplicateBlack=stable.indices.filter{stable[it].kind==BallKind.BLACK}.sortedByDescending{stable[it].confidence}
        for(i in duplicateBlack.drop(1))stable[i]=stable[i].copy(kind=BallKind.UNKNOWN)
        val duplicateWhite=stable.indices.filter{stable[it].kind==BallKind.WHITE}.sortedByDescending{stable[it].confidence}
        if(duplicateWhite.size>1)for(i in duplicateWhite)stable[i]=stable[i].copy(kind=BallKind.UNKNOWN)
        for(kind in listOf(BallKind.SOLID,BallKind.STRIPE)){
            val ids=stable.indices.filter{stable[it].kind==kind}.sortedByDescending{stable[it].confidence}
            for(i in ids.drop(7))stable[i]=stable[i].copy(kind=BallKind.UNKNOWN)
        }
        val ordered=stable.sortedWith(compareByDescending<ScreenBall>{it.kind!=BallKind.UNKNOWN}.thenByDescending{it.confidence}).take(16)
        val rawCounts=BallKind.values().joinToString{kind->"$kind=${scene.balls.count{it.kind==kind}}"}
        val stableCounts=BallKind.values().joinToString{kind->"$kind=${ordered.count{it.kind==kind}}"}
        return scene.copy(balls=ordered,tentative=emptyList(),diagnostics=scene.diagnostics+" | raw[$rawCounts] | voto[$stableCounts] | rastros=${tracks.size} | historico_max=${visible.maxOfOrNull{it.history.size}?:0} | duplicadas_black=${duplicateBlack.size.coerceAtLeast(1)-1} | ambiguas_persistentes=${visible.count{it.ball.tentative}}")
    }
}
