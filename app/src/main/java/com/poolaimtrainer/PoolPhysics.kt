package com.poolaimtrainer
import kotlin.math.*
data class Vec(val x: Double,val y: Double){
    operator fun plus(b:Vec)=Vec(x+b.x,y+b.y)
    operator fun minus(b:Vec)=Vec(x-b.x,y-b.y)
    operator fun times(s:Double)=Vec(x*s,y*s)
    fun dot(b:Vec)=x*b.x+y*b.y
    fun length()=hypot(x,y)
    fun unit():Vec{val n=length();return if(n>1e-9)this*(1/n) else Vec(0.0,0.0)}
}
data class Ball(val id:Int,val p:Vec,val v:Vec=Vec(0.0,0.0),val sunk:Boolean=false,val spin:Double=0.0)
data class Shot(val angle:Double,val power:Double,val target:Int,val pocket:Int)
data class Prediction(val tracks:Map<Int,List<Vec>>,val balls:List<Ball>)
object PoolPhysics{
    const val WIDTH=1000.0
    const val HEIGHT=500.0
    const val R=12.0
    const val POCKET=1.6*R
    const val DT=1.0/240.0
    const val DECAY=.9985
    const val WALL_RESTITUTION=.92
    const val MAX_STEPS=2000
    private const val MAX_SPEED=1000.0
    private const val MIN_SPEED=MAX_SPEED*.05
    val pockets=listOf(Vec(R,R),Vec(WIDTH/2,R),Vec(WIDTH-R,R),Vec(R,HEIGHT-R),Vec(WIDTH/2,HEIGHT-R),Vec(WIDTH-R,HEIGHT-R))
    fun initial()=listOf(Ball(0,Vec(240.0,250.0)),Ball(1,Vec(560.0,150.0)),Ball(2,Vec(710.0,340.0)),Ball(3,Vec(760.0,105.0)),Ball(8,Vec(480.0,360.0)))
    fun moving(b:List<Ball>)=b.any{!it.sunk&&it.v.dot(it.v)>.01}
    fun launch(b:List<Ball>,angle:Double,power:Double,spin:Double):List<Ball>{val a=Math.toRadians(angle);return b.map{if(it.id==0&&!it.sunk)it.copy(v=Vec(cos(a),sin(a))*(MAX_SPEED*power.coerceIn(.1,1.0)),spin=spin.coerceIn(-1.0,1.0))else it}}
    fun step(input:List<Ball>):List<Ball>{
        val b=input.map{ball->
            if(ball.sunk||ball.v.dot(ball.v)<.01)ball else {
                var p=ball.p+ball.v*DT
                var v=ball.v*DECAY;var spin=ball.spin
                if(pockets.any{val d=p-it;d.dot(d)<POCKET*POCKET})ball.copy(p=p,v=Vec(0.0,0.0),sunk=true,spin=0.0)
                else{
                    if(p.x<R||p.x>WIDTH-R){p=Vec(p.x.coerceIn(R,WIDTH-R),p.y);v=Vec(if(p.x<=R)abs(v.x) else -abs(v.x),v.y+spin*abs(v.x)*.18)*WALL_RESTITUTION;spin*=.55}
                    if(p.y<R||p.y>HEIGHT-R){p=Vec(p.x,p.y.coerceIn(R,HEIGHT-R));v=Vec(v.x+spin*abs(v.y)*.18,if(p.y<=R)abs(v.y)else -abs(v.y))*WALL_RESTITUTION;spin*=.55}
                    if(v.dot(v)<MIN_SPEED*MIN_SPEED)v=Vec(0.0,0.0)
                    ball.copy(p=p,v=v,spin=spin*.999)
                }
            }
        }.toMutableList()
        repeat(2){for(i in b.indices)for(j in i+1 until b.size){
            val a=b[i];val c=b[j];if(a.sunk||c.sunk)continue
            val dx=c.p.x-a.p.x;val dy=c.p.y-a.p.y;val d2=dx*dx+dy*dy
            if(d2>=4*R*R)continue
            val d=sqrt(d2);val n=if(d>1e-8)Vec(dx/d,dy/d)else Vec(1.0,0.0)
            val correction=n*((2*R-d+.001)/2)
            val impulse=max(0.0,(a.v-c.v).dot(n))
            b[i]=a.copy(p=clamp(a.p-correction),v=a.v-n*impulse)
            b[j]=c.copy(p=clamp(c.p+correction),v=c.v+n*impulse)
        }}
        return b
    }
    fun clamp(p:Vec)=Vec(p.x.coerceIn(R,WIDTH-R),p.y.coerceIn(R,HEIGHT-R))
    fun predict(b:List<Ball>,angle:Double,power:Double,spin:Double,record:Boolean=true):Prediction{
        var state=launch(b,angle,power,spin)
        val tracks=state.associate{it.id to mutableListOf(it.p)}
        for(i in 0 until MAX_STEPS){if(!moving(state))break;val next=step(state);if(record)next.forEachIndexed{idx,ball->if(!state[idx].sunk&&(i%12==0||ball.sunk))tracks.getValue(ball.id).add(ball.p)};state=next}
        if(record)state.forEach{tracks.getValue(it.id).add(it.p)}
        return Prediction(tracks,state)
    }
    fun autoAim(b:List<Ball>,spin:Double,allowed:Set<Int>?=null):Shot?=RoutePlanner.calculateFullRoute(b,spin,allowed).firstOrNull()?.shot
    fun moveBall(b:List<Ball>,id:Int,p:Vec):List<Ball>{val pos=clamp(p);if(pockets.any{(pos-it).length()<POCKET+R}||b.any{it.id!=id&&!it.sunk&&(it.p-pos).length()<2*R})return b;return b.map{if(it.id==id&&!it.sunk)it.copy(p=pos)else it}}
    fun respot(b:List<Ball>):List<Ball>{if(b.none{it.id==0&&it.sunk})return b;val pos=(1..9).flatMap{x->(1..4).map{y->Vec(x*100.0,y*100.0)}}.firstOrNull{p->b.none{!it.sunk&&(it.p-p).length()<2*R+1}}?:return b;return b.map{if(it.id==0)Ball(0,pos)else it}}
}
