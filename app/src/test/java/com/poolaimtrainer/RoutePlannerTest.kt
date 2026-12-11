package com.poolaimtrainer
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test
class RoutePlannerTest {
    @Test fun straightShot(){val b=listOf(Ball(0,Vec(500.0,350.0)),Ball(1,Vec(500.0,150.0)));val r=RoutePlanner.calculateFullRoute(b,onlyPocket=1).first();assertFalse(r.bank);assertTrue(r.cutAngle<1e-6);assertTrue((r.targetPath.last()-PoolPhysics.pockets[1]).length()<PoolPhysics.POCKET)}
    @Test fun ghost45Degrees(){val g=RoutePlanner.ghost(Vec(500.0,150.0),PoolPhysics.pockets[1]);assertTrue((g-Vec(500.0,174.0)).length()<1e-8);assertEquals(45.0,RoutePlanner.cutAngle(Vec(1.0,-1.0),Vec(0.0,-1.0)),1e-8)}
    @Test fun oneCushion(){val b=listOf(Ball(0,Vec(300.0,360.0)),Ball(1,Vec(500.0,150.0)));assertTrue(RoutePlanner.calculateFullRoute(b,onlyPocket=1).any{it.bank&&it.approach.size==3})}
    @Test fun blockedDirectOffersBank(){val b=listOf(Ball(0,Vec(300.0,360.0)),Ball(1,Vec(500.0,150.0)),Ball(2,Vec(400.0,267.0)));val r=RoutePlanner.calculateFullRoute(b,allowed=setOf(1),onlyPocket=1);assertTrue(r.isNotEmpty()&&r.all{it.bank})}
    @Test fun surroundedEightHasNoRoute(){val b=listOf(Ball(0,Vec(100.0,250.0)),Ball(8,Vec(500.0,250.0)))+(0 until 8).map{i->val a=i*PI/4;Ball(i+20,Vec(500+24*cos(a),250+24*sin(a)))};assertTrue(RoutePlanner.calculateFullRoute(b,allowed=setOf(8)).isEmpty())}
}
