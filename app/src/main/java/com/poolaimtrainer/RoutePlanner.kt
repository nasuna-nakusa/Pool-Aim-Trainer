package com.poolaimtrainer
import kotlin.math.*
data class RoutePlan(val shot:Shot,val ghost:Vec,val target:Vec,val approach:List<Vec>,val cuePath:List<Vec>,val targetPath:List<Vec>,val cutAngle:Double,val difficulty:Double,val bank:Boolean)
object RoutePlanner {
    private const val R=PoolPhysics.R
    private data class Candidate(val target:Ball,val pocket:Int,val ghost:Vec,val approach:List<Vec>,val cut:Double,val difficulty:Double,val blockers:Int,val bank:Boolean)
    fun ghost(target:Vec,pocket:Vec)=target-(pocket-target).unit()*(2*R)
    fun cutAngle(approach:Vec,normal:Vec)=Math.toDegrees(acos(approach.unit().dot(normal.unit()).coerceIn(-1.0,1.0)))
    private fun segmentDistance(p:Vec,a:Vec,b:Vec):Double{val d=b-a;val l=d.dot(d);if(l<1e-12)return (p-a).length();return (p-(a+d*(((p-a).dot(d)/l).coerceIn(0.0,1.0)))).length()}
    private fun blockers(a:Vec,b:Vec,balls:List<Ball>,excluded:Set<Int>)=balls.count{!it.sunk&&it.id !in excluded&&segmentDistance(it.p,a,b)<2*R+.1}
    private fun inside(p:Vec)=p.x>=R&&p.x<=PoolPhysics.WIDTH-R&&p.y>=R&&p.y<=PoolPhysics.HEIGHT-R
    internal fun bankPoints(cue:Vec,ghost:Vec):List<Vec>{
        val out=mutableListOf<Vec>()
        for((axis,wall) in listOf(0 to R,0 to PoolPhysics.WIDTH-R,1 to R,1 to PoolPhysics.HEIGHT-R)){
            val mirror=if(axis==0)Vec(2*wall-ghost.x,ghost.y)else Vec(ghost.x,2*wall-ghost.y)
            val delta=mirror-cue;val den=if(axis==0)delta.x else delta.y
            if(abs(den)<1e-9)continue
            val t=(wall-(if(axis==0)cue.x else cue.y))/den
            if(t<=0||t>=1)continue
            val p=cue+delta*t
            if(p.x<R-1e-6||p.x>PoolPhysics.WIDTH-R+1e-6||p.y<R-1e-6||p.y>PoolPhysics.HEIGHT-R+1e-6)continue
            if(PoolPhysics.pockets.any{(it-p).length()<PoolPhysics.POCKET+R})continue
            out.add(PoolPhysics.clamp(p))
        }
        return out
    }
    fun calculateFullRoute(balls:List<Ball>,spin:Double=0.0,allowed:Set<Int>?=null,onlyPocket:Int?=null):List<RoutePlan>{
        val cue=balls.singleOrNull{it.id==0&&!it.sunk}?:return emptyList()
        val candidates=mutableListOf<Candidate>()
        for(target in balls.filter{it.id!=0&&!it.sunk&&(allowed==null||it.id in allowed)})for((i,pocket) in PoolPhysics.pockets.withIndex()){
            if(onlyPocket!=null&&i!=onlyPocket)continue
            val normal=(pocket-target.p).unit();if(normal.dot(normal)<.5)continue
            val ghost=ghost(target.p,pocket);if(!inside(ghost))continue
            val targetBlocks=blockers(target.p,pocket,balls,setOf(0,target.id))
            val paths=listOf(listOf(cue.p,ghost))+bankPoints(cue.p,ghost).map{listOf(cue.p,it,ghost)}
            for(path in paths){
                val bank=path.size==3;val approach=path.last()-path[path.lastIndex-1]
                if(approach.length()<1e-5)continue
                val cut=cutAngle(approach,normal);if(cut>78)continue
                var n=targetBlocks;var length=0.0
                for(j in 0 until path.lastIndex){length+=(path[j+1]-path[j]).length();n+=blockers(path[j],path[j+1],balls,if(j==path.lastIndex-1)setOf(0,target.id)else setOf(0))}
                val score=1.5*cut+.5*length+.3*(pocket-target.p).length()+50*n+(if(bank)35 else 0)
                candidates.add(Candidate(target,i,ghost,path,cut,score,n,bank))
            }
        }
        val routes=mutableListOf<RoutePlan>()
        for(c in candidates.sortedBy{it.difficulty}.filter{it.blockers==0}.take(18)){
            val dir=c.approach[1]-cue.p;val angle=Math.toDegrees(atan2(dir.y,dir.x))
            for(power in listOf(.65,.85,1.0,.45,.35)){
                val simulation=PoolPhysics.predict(balls,angle,power,spin)
                val target=simulation.balls.firstOrNull{it.id==c.target.id}?:continue
                if(!target.sunk||(target.p-PoolPhysics.pockets[c.pocket]).length()>=PoolPhysics.POCKET||simulation.balls.any{it.id==0&&it.sunk})continue
                routes.add(RoutePlan(Shot(angle,power,c.target.id,c.pocket),c.ghost,c.target.p,c.approach,simulation.tracks[0].orEmpty(),simulation.tracks[c.target.id].orEmpty(),c.cut,c.difficulty,c.bank));break
            }
            if(routes.size==4)break
        }
        return routes
    }
}
