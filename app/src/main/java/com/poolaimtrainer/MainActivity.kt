package com.poolaimtrainer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.*

private data class V2(val x: Float, val y: Float) {
    operator fun plus(o: V2) = V2(x + o.x, y + o.y)
    operator fun minus(o: V2) = V2(x - o.x, y - o.y)
    operator fun times(k: Float) = V2(x * k, y * k)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PoolAimApp() }
    }
}

@Composable
private fun PoolAimApp() {
    var angle by remember { mutableFloatStateOf(0f) }
    var power by remember { mutableFloatStateOf(0.72f) }
    var cue by remember { mutableStateOf(V2(0.28f, 0.52f)) }
    var target by remember { mutableStateOf(V2(0.68f, 0.42f)) }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF42D392),
        background = Color(0xFF101713),
        surface = Color(0xFF19231D)
    )) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF101713)) {
            Column(
                Modifier.fillMaxSize().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("POOL AIM TRAINER", color = Color(0xFF42D392), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text("Simulador de trajetória", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Treine ângulos, força e colisões em uma mesa virtual.", color = Color(0xFFB6C4BA), style = MaterialTheme.typography.bodyMedium)
                }

                PoolTable(
                    cue = cue,
                    target = target,
                    angle = angle,
                    power = power,
                    onCueChange = { cue = it },
                    onTargetChange = { target = it }
                )

                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF19231D))) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Ângulo", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("${angle.roundToInt()}°", color = Color(0xFF42D392), fontWeight = FontWeight.Bold)
                        }
                        Slider(value = angle, onValueChange = { angle = it }, valueRange = -180f..180f)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Força", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("${(power * 100).roundToInt()}%", color = Color(0xFF42D392), fontWeight = FontWeight.Bold)
                        }
                        Slider(value = power, onValueChange = { power = it }, valueRange = 0.1f..1f)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        cue = V2(0.28f, 0.52f)
                        target = V2(0.68f, 0.42f)
                        angle = 0f
                        power = 0.72f
                    }, modifier = Modifier.weight(1f)) { Text("Reiniciar") }
                    Button(onClick = {
                        val d = target - cue
                        angle = Math.toDegrees(atan2(d.y.toDouble(), d.x.toDouble())).toFloat()
                    }, modifier = Modifier.weight(1f)) { Text("Mirar alvo") }
                }
                Text(
                    "Arraste as bolas na mesa. Ajuste o ângulo e a força para observar a linha de tacada e a previsão simplificada.",
                    color = Color(0xFF89988E), style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun PoolTable(
    cue: V2,
    target: V2,
    angle: Float,
    power: Float,
    onCueChange: (V2) -> Unit,
    onTargetChange: (V2) -> Unit
) {
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    var active by remember { mutableStateOf("none") }
    val direction = V2(
        cos(Math.toRadians(angle.toDouble())).toFloat(),
        sin(Math.toRadians(angle.toDouble())).toFloat()
    )

    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1.72f)
            .pointerInput(canvasSize, cue, target) {
                detectDragGestures(
                    onDragStart = { p ->
                        val w = canvasSize.width.coerceAtLeast(1f)
                        val h = canvasSize.height.coerceAtLeast(1f)
                        val c = Offset(cue.x * w, cue.y * h)
                        val t = Offset(target.x * w, target.y * h)
                        active = if ((p - c).getDistance() < (p - t).getDistance()) "cue" else "target"
                    },
                    onDrag = { change, _ ->
                        val nx = (change.position.x / canvasSize.width.coerceAtLeast(1f)).coerceIn(0.06f, 0.94f)
                        val ny = (change.position.y / canvasSize.height.coerceAtLeast(1f)).coerceIn(0.08f, 0.92f)
                        if (active == "cue") onCueChange(V2(nx, ny)) else onTargetChange(V2(nx, ny))
                    },
                    onDragEnd = { active = "none" },
                    onDragCancel = { active = "none" }
                )
            }
    ) {
        canvasSize = this.size
        val w = this.size.width
        val h = this.size.height
        val rail = min(w, h) * 0.075f
        drawRoundRect(Color(0xFF5A351F), size = this.size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(22f))
        drawRoundRect(
            Color(0xFF176B46),
            topLeft = Offset(rail, rail),
            size = Size(w - rail * 2, h - rail * 2),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f)
        )
        val left = rail * 1.25f
        val top = rail * 1.25f
        val right = w - left
        val bottom = h - top
        val radius = min(w, h) * 0.022f
        val pockets = listOf(
            Offset(left, top), Offset(w / 2, top), Offset(right, top),
            Offset(left, bottom), Offset(w / 2, bottom), Offset(right, bottom)
        )
        pockets.forEach { drawCircle(Color(0xFF101713), radius * 1.65f, it) }

        val c = Offset(cue.x * w, cue.y * h)
        val t = Offset(target.x * w, target.y * h)
        val aim = Offset(direction.x, direction.y)
        val rayLength = min(w, h) * (0.35f + power * 0.8f)
        drawLine(Color(0xFFE6F2E9), c, c + aim * rayLength, strokeWidth = 2.5f)
        drawLine(Color(0xFFFFD166), c, t, strokeWidth = 4f)
        drawCircle(Color(0xFFF4F4F0), radius, c)
        drawCircle(Color(0xFFDF3F36), radius, t)
        drawCircle(Color(0xFF222222), radius * 0.35f, c)
        drawCircle(Color.White, radius * 0.28f, t)
        drawCircle(Color(0xFF42D392), radius * 1.45f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
    }
}
