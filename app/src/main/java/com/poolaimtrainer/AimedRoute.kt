package com.poolaimtrainer
import kotlin.math.*

data class AimHit(val target:Ball,val contact:Vec)
data class PocketChoice(val id:Int,val ghost:Vec,val cut:Double,val difficulty:Double)
data class AimedRoute(val cue:Vec,val hit:AimHit,val pocket:PocketChoice?,val aimDegrees:Double)
object AimedRoutePlanner {
    private const val R=PoolPhysics.R
    // Exact ray-circle intersection avoids missing a collision between discrete samples.
    fun hit(balls:List<Ball>,direction:Vec,maxDistance:Double=1000.0):AimHit? {
        val cue=balls.singleOrNull{it.id==0&&!it.sunk}?:return null
        val d=direction.unit();if(d.length()<.99)return null
        val limit=min(maxDistance,min(
            if(d.x>1e-9)(PoolPhysics.WIDTH-R-cue.p.x)/d.x else if(d.x< -1e-9)(R-cue.p.x)/d.x else Double.POSITIVE_INFINITY,
            if(d.y>1e-9)(PoolPhysics.HEIGHT-R-cue.p.y)/d.y else if(d.y< -1e-9)(R-cue.p.y)/d.y else Double.POSITIVE_INFINITY))
        return balls.asSequence().filter{it.id!=0&&!it.sunk}.mapNotNull{ball->
            val delta=ball.p-cue.p;val along=delta.dot(d)
            val discriminant=4*R*R-(delta.dot(delta)-along*along)
            if(along<=0||discriminant<0)null else {
                val distance=along-sqrt(discriminant)
                if(distance< -1e-6||distance>limit)null else distance.coerceAtLeast(0.0) to ball
            }
        }.minByOrNull{it.first}?.let{AimHit(it.second,cue.p+d*it.first)}
    }
    fun segmentDistance(p:Vec,a:Vec,b:Vec):Double {
        val d=b-a;val l=d.dot(d)
        return if(l<1e-9)(p-a).length() else (p-(a+d*(((p-a).dot(d)/l).coerceIn(0.0,1.0)))).length()
    }
    fun pocketChoices(balls:List<Ball>,cue:Vec,target:Ball):List<PocketChoice> {
        return PoolPhysics.pockets.mapIndexedNotNull{i,p->
            val normal=(p-target.p).unit()
            if(normal.length()<.99)return@mapIndexedNotNull null
            val ghost=RoutePlanner.ghost(target.p,p)
            if(ghost.x !in R..(PoolPhysics.WIDTH-R)||ghost.y !in R..(PoolPhysics.HEIGHT-R))return@mapIndexedNotNull null
            val approach=ghost-cue
            if(approach.length()<1e-6)return@mapIndexedNotNull null
            val cut=RoutePlanner.cutAngle(approach,normal)
            if(cut>78)return@mapIndexedNotNull null
            val blockers=balls.count{!it.sunk&&it.id!=0&&it.id!=target.id&&(segmentDistance(it.p,cue,ghost)<2*R||segmentDistance(it.p,target.p,p)<2*R)}
            PocketChoice(i,ghost,cut,1.5*cut+.5*approach.length()+.3*(p-target.p).length()+50*blockers)
        }.sortedBy{it.difficulty}
    }
    fun plan(balls:List<Ball>,angle:Double,maxDistance:Double=1000.0):AimedRoute? {
        if(!angle.isFinite())return null
        val cue=balls.singleOrNull{it.id==0&&!it.sunk}?:return null
        val a=Math.toRadians(angle);val hit=hit(balls,Vec(cos(a),sin(a)),maxDistance)?:return null
        val best=pocketChoices(balls,cue.p,hit.target).firstOrNull{choice->
            balls.none{!it.sunk&&it.id!=0&&it.id!=hit.target.id&&(segmentDistance(it.p,cue.p,choice.ghost)<2*R||segmentDistance(it.p,hit.target.p,PoolPhysics.pockets[choice.id])<2*R)}
        }
        return AimedRoute(cue.p,hit,best,angle)
    }
}
