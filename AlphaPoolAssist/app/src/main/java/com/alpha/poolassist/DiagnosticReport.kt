package com.alpha.poolassist

data class DiagnosticSnapshot(
    val session:String="Parado",
    val frames:Long=0,
    val errors:Long=0,
    val width:Int=0,
    val height:Int=0,
    val rowStride:Int=0,
    val pixelStride:Int=0,
    val bufferBytes:Int=0,
    val processingMs:Long=0,
    val lastFrameMs:Long=0,
    val firstFrameMs:Long=0,
    val debugSaved:Boolean?=null,
    val calibration:String="Não disponível",
    val scene:String="Sem frame",
    val events:List<String> = emptyList()
)

object DiagnosticReport {
    fun format(version:String, timestamp:String, device:String, display:String,
               permission:Boolean, status:String, options:String,
               snapshot:DiagnosticSnapshot, nowMs:Long):String=buildString {
        appendLine("AlphaPoolAssist $version — Diagnóstico")
        appendLine("Data: $timestamp")
        appendLine("Dispositivo: $device")
        appendLine("Tela: $display")
        appendLine("Sobreposição autorizada: $permission")
        appendLine("Estado: $status")
        appendLine("Captura: ${snapshot.session}")
        appendLine("Quadros processados: ${snapshot.frames}")
        appendLine("Erros de processamento: ${snapshot.errors}")
        appendLine("Frame: ${snapshot.width}x${snapshot.height}")
        appendLine("Row stride: ${snapshot.rowStride} | Pixel stride: ${snapshot.pixelStride}")
        appendLine("Buffer: ${snapshot.bufferBytes} bytes")
        appendLine("Último processamento: ${snapshot.processingMs} ms")
        val age=if(snapshot.lastFrameMs>0) "${(nowMs-snapshot.lastFrameMs).coerceAtLeast(0)} ms" else "sem frame"
        appendLine("Idade do último frame: $age")
        val elapsed=snapshot.lastFrameMs-snapshot.firstFrameMs
        val fps=if(elapsed>0 && snapshot.frames>1) java.lang.String.format(java.util.Locale.ROOT,"%.2f",(snapshot.frames-1)*1000.0/elapsed) else "N/D"
        appendLine("FPS médio processado: $fps")
        appendLine("Debug PNG: ${snapshot.debugSaved?.toString()?:"não solicitado"}")
        appendLine("Opções: $options")
        appendLine("Resultado: ${snapshot.scene}")
        appendLine("Calibração: ${snapshot.calibration}")
        appendLine("Eventos recentes:")
        if(snapshot.events.isEmpty())appendLine("Nenhum")else snapshot.events.forEach{appendLine(it)}
    }.trimEnd()
}
