package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class AimedRouteTest{
    @Test fun nearestCollisionWins(){val b=listOf(Ball(0,Vec(100.0,250.0)),Ball(1,Vec(300.0,250.0)),Ball(2,Vec(600.0,250.0)));val hit=requireNotNull(AimedRoutePlanner.hit(b,Vec(1.0,0.0)));assertEquals(1,hit.target.id);assertEquals(276.0,hit.contact.x,1e-7)}
    @Test fun targetChangesWithDirection(){val b=listOf(Ball(0,Vec(500.0,250.0)),Ball(1,Vec(700.0,250.0)),Ball(2,Vec(300.0,250.0)));assertEquals(1,AimedRoutePlanner.plan(b,0.0)?.hit?.target?.id);assertEquals(2,AimedRoutePlanner.plan(b,180.0)?.hit?.target?.id)}
    @Test fun noHitBeyondWallOrRange(){val b=listOf(Ball(0,Vec(100.0,250.0)),Ball(1,Vec(700.0,250.0)));assertNull(AimedRoutePlanner.hit(b,Vec(-1.0,0.0)));assertNull(AimedRoutePlanner.hit(b,Vec(1.0,0.0),100.0))}
}
