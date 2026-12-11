package com.alpha.poolassist

import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticReportTest {
    private fun report(s:DiagnosticSnapshot)=DiagnosticReport.format("1.2.2","data","Android","2400x1080",true,"ativo","debug=false",s,3000)
    @Test fun noFrameIsExplicit(){
        val text=report(DiagnosticSnapshot())
        assertTrue(text.contains("Idade do último frame: sem frame"))
        assertTrue(text.contains("FPS médio processado: N/D"))
    }
    @Test fun includesCountsAndTiming(){
        val text=report(DiagnosticSnapshot(frames=3,errors=1,width=2400,height=1080,lastFrameMs=2000,firstFrameMs=1000,scene="branca=0",events=listOf("falha")))
        assertTrue(text.contains("FPS médio processado: 2.00"))
        assertTrue(text.contains("Idade do último frame: 1000 ms"))
        assertTrue(text.contains("branca=0"))
        assertTrue(text.contains("falha"))
    }
}
