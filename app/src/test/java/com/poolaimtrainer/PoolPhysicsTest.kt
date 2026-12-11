package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class PoolPhysicsTest {
    @Test fun collisionTransfersMomentum(){
        val b=listOf(Ball(0,Vec(100.0,250.0),Vec(300.0,0.0)),Ball(1,Vec(125.0,250.0)))
        val end=PoolPhysics.step(b)
        assertTrue(end[1].v.x>200)
        assertTrue(end[0].v.x<30)
    }
    @Test fun cushionReflects(){
        val b=Ball(0,Vec(13.0,250.0),Vec(-500.0,0.0))
        assertTrue(PoolPhysics.step(listOf(b))[0].v.x>0)
    }
    @Test fun pocketStopsBall(){
        val b=Ball(1,Vec(500.0,33.0),Vec(0.0,-500.0))
        assertTrue(PoolPhysics.step(listOf(b))[0].sunk)
    }
    @Test fun autoAimFindsStraightShot(){
        val b=listOf(Ball(0,Vec(500.0,350.0)),Ball(1,Vec(500.0,150.0)))
        val shot=PoolPhysics.autoAim(b,0.0)
        assertNotNull(shot)
        val end=PoolPhysics.predict(b,shot!!.angle,shot.power,0.0).balls
        assertTrue(end[1].sunk)
        assertFalse(end[0].sunk)
    }
    @Test fun dragCannotOverlap(){
        val b=PoolPhysics.initial()
        assertEquals(b,PoolPhysics.moveBall(b,0,b[1].p))
    }
}
