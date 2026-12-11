package com.poolaimtrainer
import kotlin.math.*

/** Calculations in table-local pixels; convert to the existing model only for rendering. */
object VisualAimPlanner {
    data class Hit(val target:Int,val contact:Vec,val reason:String,val millis:Double)
    data class Result(val origin:Vec,val direction:Vec,val target:Int?,val contact:Vec?,val routes:List<PocketChoice>,val rayReason:String,val rayMillis:Double,val routeMillis:Double)
    fun raycast(t:ScreenTable,ordered:List<ScreenBall>,direction:Vec):Hit{
        val start=System.nanoTime()
        fun done(id:Int,p:Vec,why:String)=Hit(id,p,why,(System.nanoTime()-start)/1_000_000.0)
        val w=(t.right-t.left).toDouble();val h=(t.bottom-t.top).toDouble()
        val cue=ordered.firstOrNull()?:return done(-1,Vec(0.0,0.0),"no_target")
        val d=direction.unit();val origin=Vec(cue.x*w,cue.y*h)
        if(d.length()<.99||w<=0||h<=0)return done(-1,origin,"no_target")
        val r=cue.radius.takeIf{it>0}?:w*.012
        var previous=origin
        for(step in 3..700 step 3){
            val p=origin+d*step.toDouble()
            if(p.x<r||p.x>w-r||p.y<r||p.y>h-r)return done(-1,previous,"wall")
            var target=-1;var nearest=Double.POSITIVE_INFINITY
            for(i in 1 until ordered.size){
                val b=ordered[i];val br=b.radius.takeIf{it>0}?:w*.012
                val distance=(p-Vec(b.x*w,b.y*h)).length()
                if(distance<r+br&&distance<nearest){target=i;nearest=distance}
            }
            if(target>=0)return done(target,previous,"hit")
            previous=p
        }
        return done(-1,previous,"no_target")
    }
    fun plan(t:ScreenTable,ordered:List<ScreenBall>,line:AimLineDetector.Line):Result{
        val w=(t.right-t.left).toDouble();val h=(t.bottom-t.top).toDouble()
        val hit=raycast(t,ordered,line.direction)
        val start=System.nanoTime()
        fun model(p:Vec)=Vec(p.x/w*PoolPhysics.WIDTH,p.y/h*PoolPhysics.HEIGHT)
        val cue=ordered.first()
        val cr=cue.radius.takeIf{it>0}?:w*.012
        val cp=Vec(cue.x*w,cue.y*h)
        val routes=if(hit.target<0)emptyList()else{
            val target=ordered[hit.target];val tr=target.radius.takeIf{it>0}?:w*.012
            val tp=Vec(target.x*w,target.y*h)
            val pockets=listOf(Vec(cr,cr),Vec(w/2,cr),Vec(w-cr,cr),Vec(cr,h-cr),Vec(w/2,h-cr),Vec(w-cr,h-cr))
            pockets.mapIndexedNotNull{i,p->
                val normal=(p-tp).unit();if(normal.length()<.99)return@mapIndexedNotNull null
                val ghost=tp-normal*(cr+tr)
                if(ghost.x !in cr..(w-cr)||ghost.y !in cr..(h-cr))return@mapIndexedNotNull null
                val approach=ghost-cp;if(approach.length()<1e-6)return@mapIndexedNotNull null
                val cut=RoutePlanner.cutAngle(approach,normal);if(cut>78)return@mapIndexedNotNull null
                PocketChoice(i,model(ghost),cut,1.5*cut+.5*approach.length()+.3*(p-tp).length())
            }.sortedBy{it.difficulty}.take(3)
        }
        return Result(model(line.origin),line.direction,hit.target.takeIf{it>=0},model(hit.contact).takeIf{hit.target>=0},routes,hit.reason,hit.millis,(System.nanoTime()-start)/1_000_000.0)
    }
}
