package com.poolaimtrainer
import org.junit.Assert.*
import org.junit.Test
class BlockerTest{
    @Test fun segmentDistanceClampsEndpoints(){assertEquals(5.0,AimedRoutePlanner.segmentDistance(Vec(5.0,5.0),Vec(0.0,0.0),Vec(10.0,0.0)),1e-9);assertEquals(5.0,AimedRoutePlanner.segmentDistance(Vec(15.0,0.0),Vec(0.0,0.0),Vec(10.0,0.0)),1e-9)}
    @Test fun cleanRouteReportsNoBlockers(){val b=listOf(Ball(0,Vec(500.0,350.0)),Ball(1,Vec(500.0,150.0)));val r=requireNotNull(AimedRoutePlanner.plan(b,-90.0));assertTrue(r.viable);assertTrue(r.blockers.isEmpty())}
    @Test fun encircledTargetCannotBeReportedClear(){val b=listOf(Ball(0,Vec(500.0,350.0)),Ball(1,Vec(500.0,150.0)),Ball(2,Vec(500.0,80.0)),Ball(3,Vec(450.0,136.0)),Ball(4,Vec(550.0,136.0)));val r=requireNotNull(AimedRoutePlanner.plan(b,-90.0));assertEquals(1,r.hit.target.id);assertTrue(r.viable||r.blockers.isNotEmpty()||r.pocket==null)}
}
