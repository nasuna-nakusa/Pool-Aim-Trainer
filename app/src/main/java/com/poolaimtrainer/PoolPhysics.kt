package com.poolaimtrainer

import kotlin.math.*

data class Vec(val x: Double, val y: Double) {
    operator fun plus(b: Vec) = Vec(x+b.x,y+b.y)
    operator fun minus(b: Vec) = Vec(x-b.x,y-b.y)
    operator fun times(s: Double) = Vec(x*s,y*s)
    fun dot(b: Vec) = x*b.x+y*b.y
    fun length() = hypot(x,y)
    fun unit(): Vec { val n=length(); return if(n>1e-9) this*(1/n) else Vec(0.0,0.0) }
}
data class Ball(val id: Int, val p: Vec, val v: Vec = Vec(0.0,0.0), val sunk: Boolean = false, val spin: Double = 0.0)
data class Shot(val angle: Double, val power: Double, val target: Int, val pocket: Int)
data class Prediction(val tracks: Map<Int,List<Vec>>, val balls: List<Ball>)

object PoolPhysics {
    const val WIDTH=1000.0
    const val HEIGHT=500.0
    const val R=12.0
    const val POCKET=24.0
    const val DT=1.0/240.0
    private const val DRAG=88.0
    private const val MAX_SPEED=1000.0
    val pockets=listOf(Vec(R,R),Vec(WIDTH/2,R),Vec(WIDTH-R,R),Vec(R,HEIGHT-R),Vec(WIDTH/2,HEIGHT-R),Vec(WIDTH-R,HEIGHT-R))
    fun initial()=listOf(Ball(0,Vec(240.0,250.0)),Ball(1,Vec(560.0,150.0)),Ball(2,Vec(710.0,340.0)),Ball(3,Vec(760.0,105.0)),Ball(8,Vec(480.0,360.0)))
    fun moving(b: List<Ball>)=b.any{!it.sunk && it.v.length()>0.1}
    fun launch(b: List<Ball>,angle: Double,power: Double,spin: Double): List<Ball> {
        val rad=Math.toRadians(angle)
        return b.map{if(it.id==0 && !it.sunk) it.copy(v=Vec(cos(rad),sin(rad))*(MAX_SPEED*power.coerceIn(0.1,1.0)),spin=spin.coerceIn(-1.0,1.0)) else it}
    }
    fun step(input: List<Ball>): List<Ball> {
        val b=input.map{ ball ->
            if(ball.sunk) ball else {
                var p=ball.p+ball.v*DT
                val speed=ball.v.length()
                var v=ball.v.unit()*max(0.0,speed-DRAG*DT)
                var spin=ball.spin
                if(pockets.any{(p-it).length()<POCKET}) ball.copy(p=p,v=Vec(0.0,0.0),sunk=true,spin=0.0)
                else {
                    if(p.x<R || p.x>WIDTH-R) {
                        p=Vec(p.x.coerceIn(R,WIDTH-R),p.y)
                        v=Vec(if(p.x<=R) abs(v.x)*0.83 else -abs(v.x)*0.83,v.y+spin*abs(v.x)*0.18)
                        spin*=0.55
                    }
                    if(p.y<R || p.y>HEIGHT-R) {
                        p=Vec(p.x,p.y.coerceIn(R,HEIGHT-R))
                        v=Vec(v.x+spin*abs(v.y)*0.18,if(p.y<=R) abs(v.y)*0.83 else -abs(v.y)*0.83)
                        spin*=0.55
                    }
                    ball.copy(p=p,v=v,spin=spin*0.999)
                }
            }
        }.toMutableList()
        repeat(2) {
            for(i in b.indices) for(j in i+1 until b.size) {
                val a=b[i]; val c=b[j]
                if(a.sunk || c.sunk) continue
                val delta=c.p-a.p; val d=delta.length()
                if(d>=2*R) continue
                val n=if(d>1e-8) delta*(1/d) else Vec(1.0,0.0)
                val correction=n*((2*R-d+0.001)/2)
                val impulse=max(0.0,(a.v-c.v).dot(n))*0.97
                b[i]=a.copy(p=clamp(a.p-correction),v=a.v-n*impulse)
                b[j]=c.copy(p=clamp(c.p+correction),v=c.v+n*impulse)
            }
        }
        return b
    }
    fun clamp(p:Vec)=Vec(p.x.coerceIn(R,WIDTH-R),p.y.coerceIn(R,HEIGHT-R))
    fun predict(b:List<Ball>,angle:Double,power:Double,spin:Double,record:Boolean=true):Prediction {
        var state=launch(b,angle,power,spin)
        val tracks=state.associate{it.id to mutableListOf(it.p)}
        for(i in 0 until 3600) {
            if(!moving(state)) break
            val next=step(state)
            if(record) next.forEachIndexed{idx,ball ->
                if(!state[idx].sunk && (i%12==0 || ball.sunk)) tracks.getValue(ball.id).add(ball.p)
            }
            state=next
        }
        if(record) state.forEach{tracks.getValue(it.id).add(it.p)}
        return Prediction(tracks,state)
    }
    private fun clear(a:Vec,b:Vec,balls:List<Ball>,excluded:Set<Int>):Boolean {
        val d=b-a; val len=d.dot(d)
        if(len<1e-9) return false
        return balls.none{ball ->
            if(ball.sunk || ball.id in excluded) false else {
                val t=((ball.p-a).dot(d)/len).coerceIn(0.0,1.0)
                (ball.p-(a+d*t)).length()<2*R+0.2
            }
        }
    }
    fun autoAim(b:List<Ball>,spin:Double,allowed:Set<Int>?=null):Shot? {
        val cue=b.firstOrNull{it.id==0 && !it.sunk} ?: return null
        data class Candidate(val angle:Double,val target:Int,val pocket:Int,val score:Double)
        val candidates=mutableListOf<Candidate>()
        for(ball in b.filter{it.id!=0 && !it.sunk && (allowed==null || it.id in allowed)}) for((idx,pocket) in pockets.withIndex()){
            val dir=(pocket-ball.p).unit()
            val ghost=ball.p-dir*(2*R)
            if(clamp(ghost)!=ghost) continue
            val approach=(ghost-cue.p).unit()
            if(approach.dot(dir)<0.22) continue
            if(!clear(cue.p,ghost,b,setOf(0,ball.id)) || !clear(ball.p,pocket,b,setOf(0,ball.id))) continue
            candidates.add(Candidate(Math.toDegrees(atan2(approach.y,approach.x)),ball.id,idx,(ghost-cue.p).length()+(pocket-ball.p).length()+250*(1-approach.dot(dir))))
        }
        for(c in candidates.sortedBy{it.score}.take(12)) {
            for(power in listOf(0.35,0.5,0.65,0.8,1.0)) {
                val end=predict(b,c.angle,power,spin,false).balls
                if(end.any{it.id==c.target && it.sunk && (it.p-pockets[c.pocket]).length()<POCKET} && end.none{it.id==0 && it.sunk}) return Shot(c.angle,power,c.target,c.pocket)
            }
        }
        return null
    }
    fun moveBall(b:List<Ball>,id:Int,p:Vec):List<Ball>{
        val pos=clamp(p)
        if(pockets.any{(pos-it).length()<POCKET+R} || b.any{it.id!=id && !it.sunk && (it.p-pos).length()<2*R}) return b
        return b.map{if(it.id==id && !it.sunk) it.copy(p=pos) else it}
    }
    fun respot(b:List<Ball>):List<Ball>{
        if(b.none{it.id==0 && it.sunk}) return b
        val pos=(1..9).flatMap{x->(1..4).map{y->Vec(x*100.0,y*100.0)}}.firstOrNull{p->b.none{!it.sunk && (it.p-p).length()<2*R+1}} ?: return b
        return b.map{if(it.id==0) Ball(0,pos) else it}
    }
}
