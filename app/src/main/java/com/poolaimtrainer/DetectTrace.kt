package com.poolaimtrainer

import android.os.SystemClock
import android.util.Log

/** Bounded, textual lifecycle trace; no screen contents or personal data. */
class DetectTrace {
    private val start = SystemClock.elapsedRealtime()
    private val events = ArrayDeque<String>()
    private var buttonEntry = "Nenhum clique registrado"
    @Synchronized fun add(message: String) {
        val line = "+${SystemClock.elapsedRealtime()-start}ms [${Thread.currentThread().name}] $message"
        if (message.startsWith("botao_detectar: iniciando")) buttonEntry = line
        if (events.size >= 160) events.removeFirst()
        events.addLast(line)
        Log.d("PoolDetectTrace", line)
    }
    @Synchronized fun snapshot(): String =
        "Último clique: $buttonEntry\n" + events.joinToString("\n")
}
