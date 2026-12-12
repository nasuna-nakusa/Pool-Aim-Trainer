package com.poolaimtrainer

import android.os.Bundle
import android.app.Activity
import android.os.Build
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.*

class MainActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PoolApp() }
    }
}
private val colors=mapOf(0 to Color.White,1 to Color(0xFFFFD166),2 to Color(0xFFE64B4B),3 to Color(0xFF4895EF),8 to Color(0xFF151515))
@Composable
private fun PoolApp(){
    var balls by remember { mutableStateOf(PoolPhysics.initial()) }
    var angle by remember { mutableDoubleStateOf(0.0) }
    var power by remember { mutableDoubleStateOf(0.65) }
    var spin by remember { mutableDoubleStateOf(0.0) }
    var running by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var aim by remember { mutableStateOf(true) }
    var prediction by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf("Toque na mesa para mirar. Arraste uma bola para treinar outra posição.") }
    val scope=rememberCoroutineScope()
    val context=LocalContext.current
    val diagnosticPrefs=remember(context){context.getSharedPreferences("capture_diagnostics",android.content.Context.MODE_PRIVATE)}
    var savedLabel by remember { mutableStateOf(diagnosticPrefs.getString("label_teste_atual","outro")?:"outro") }
    var testLabel by remember { mutableStateOf(savedLabel) }
    var showDiagnostics by remember { mutableStateOf(false) }
    val projectionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
        if(result.resultCode==Activity.RESULT_OK && result.data!=null){
            context.startForegroundService(Intent(context,AimOverlayService::class.java).setAction("VISION").putExtra("code",result.resultCode).putExtra("projection",result.data))
        }
    }
    val forecast=remember(balls,angle,power,spin,running,busy,aim,prediction){
        if(!running && !busy && (aim || prediction)) PoolPhysics.predict(balls,angle,power,spin) else null
    }
    LaunchedEffect(running) {
        if(running){
            var last=withFrameNanos{it}; var accumulator=0.0
            while(running){
                val now=withFrameNanos{it}
                accumulator+=((now-last)/1e9).coerceIn(0.0,0.05);last=now
                var next=balls
                while(accumulator>=PoolPhysics.DT){next=PoolPhysics.step(next);accumulator-=PoolPhysics.DT}
                balls=next
                if(!PoolPhysics.moving(next)){
                    val scratch=next.any{it.id==0 && it.sunk}
                    balls=PoolPhysics.respot(next);running=false
                    message=if(scratch) "Bola branca encaçapada. Reposicionada." else "Tacada concluída."
                }
            }
        }
    }
    MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFF65E4A3),background=Color(0xFF101713),surface=Color(0xFF19231D))){
        Surface(Modifier.fillMaxSize()){
            Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("POOL AIM PRO",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
                Text("Treinador offline • Física 2D",style=MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick={showDiagnostics=!showDiagnostics},modifier=Modifier.fillMaxWidth()){Text(if(showDiagnostics)"Fechar contexto de diagnóstico" else "Contexto de diagnóstico")}
                if(showDiagnostics){
                    Text("Rótulo manual salvo: $savedLabel",style=MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value=testLabel,onValueChange={testLabel=it.take(40)},label={Text("label_teste_atual")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        listOf("galeria","video").forEach{label->OutlinedButton(onClick={testLabel=label},modifier=Modifier.weight(1f)){Text(label)}}
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        listOf("animacao","outro").forEach{label->OutlinedButton(onClick={testLabel=label},modifier=Modifier.weight(1f)){Text(label)}}
                    }
                    Button(onClick={
                        val normalized=testLabel.trim().replace(Regex("[^a-zA-Z0-9_-]"),"_").take(40).ifBlank{"outro"}
                        diagnosticPrefs.edit().putString("label_teste_atual",normalized).apply()
                        savedLabel=normalized
                        testLabel=normalized
                    },modifier=Modifier.fillMaxWidth()){Text("Salvar label")}
                    Text("Rótulo informado pelo usuário; não identifica o aplicativo capturado.",style=MaterialTheme.typography.bodySmall)
                }
                Button(onClick={
                    val launchIntent=context.packageManager.getLaunchIntentForPackage("com.miniclip.eightballpool")
                    if(launchIntent==null){
                        message="8 Ball Pool não encontrado. Instale o jogo oficial."
                        android.widget.Toast.makeText(context,message,android.widget.Toast.LENGTH_LONG).show()
                    }else{
                        context.stopService(Intent(context,AimOverlayService::class.java))
                        try{
                            context.startActivity(launchIntent)
                        }catch(e:android.content.ActivityNotFoundException){
                            message="Não foi possível abrir o 8 Ball Pool."
                            android.widget.Toast.makeText(context,message,android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                },modifier=Modifier.fillMaxWidth()){Text("Executar • Abrir 8 Ball Pool")}
                OutlinedButton(onClick={
                    context.stopService(Intent(context,AimOverlayService::class.java))
                    message="Captura e sobreposição encerradas. Prints disponíveis em telas não protegidas."
                    android.widget.Toast.makeText(context,message,android.widget.Toast.LENGTH_SHORT).show()
                },modifier=Modifier.fillMaxWidth()){Text("Parar sobreposição / liberar prints")}
                Button(onClick={
                    if(!Settings.canDrawOverlays(context)) context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+context.packageName)))
                    else context.startForegroundService(Intent(context, AimOverlayService::class.java))
                },modifier=Modifier.fillMaxWidth()){Text("Ativar mira flutuante")}
                Button(onClick={
                    if(!Settings.canDrawOverlays(context))context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+context.packageName)))
                    else {
                        val manager=context.getSystemService(MediaProjectionManager::class.java)
                        val captureIntent=if(Build.VERSION.SDK_INT>=34)manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()) else manager.createScreenCaptureIntent()
                        projectionLauncher.launch(captureIntent)
                    }
                },modifier=Modifier.fillMaxWidth()){Text("Ativar visão automática")}
                Text("Autorize sobreposição e captura de tela. Abra a mesa e toque em Detectar no painel. A análise é local e experimental.",style=MaterialTheme.typography.bodySmall)
                val latestBalls by rememberUpdatedState(balls)
                val locked by rememberUpdatedState(running || busy)
                Canvas(Modifier.fillMaxWidth().aspectRatio(2.0f).pointerInput(Unit){
                    detectTapGestures{p->
                        if(!locked){
                            val cue=latestBalls.first{it.id==0}
                            val target=Vec(p.x/size.width.toDouble()*PoolPhysics.WIDTH,p.y/size.height.toDouble()*PoolPhysics.HEIGHT)
                            val d=target-cue.p
                            if(d.length()>1.0) angle=Math.toDegrees(atan2(d.y,d.x))
                        }
                    }
                }.pointerInput(Unit){
                    var selected:Int?=null
                    detectDragGestures(onDragStart={p->
                        if(!locked){
                            val pos=Vec(p.x/size.width.toDouble()*PoolPhysics.WIDTH,p.y/size.height.toDouble()*PoolPhysics.HEIGHT)
                            selected=latestBalls.filter{!it.sunk}.minByOrNull{(it.p-pos).length()}?.takeIf{(it.p-pos).length()<45}?.id
                        }
                    },onDragEnd={selected=null},onDragCancel={selected=null}){change,_->
                        val id=selected
                        if(!locked && id!=null){
                            change.consume()
                            val pos=Vec(change.position.x/size.width.toDouble()*PoolPhysics.WIDTH,change.position.y/size.height.toDouble()*PoolPhysics.HEIGHT)
                            balls=PoolPhysics.moveBall(balls,id,pos)
                        }
                    }
                }){
                    val scale=size.width/PoolPhysics.WIDTH.toFloat()
                    fun px(v:Vec)=Offset(v.x.toFloat()*scale,v.y.toFloat()*scale)
                    drawRect(Color(0xFF086448))
                    drawRect(Color(0xFF18543E),size=Size(size.width,size.height),style=androidx.compose.ui.graphics.drawscope.Stroke(8*scale))
                    PoolPhysics.pockets.forEach{drawCircle(Color(0xFF101713),PoolPhysics.POCKET.toFloat()*scale,px(it))}
                    forecast?.tracks?.forEach{(id,track)->
                        if((id==0 && aim) || (id!=0 && prediction)){
                            for(i in 1 until track.size){
                                if((track[i]-track[i-1]).length()>0.1) drawLine(if(id==0) Color.White.copy(alpha=0.8f) else (colors[id]?:Color.Yellow).copy(alpha=0.9f),px(track[i-1]),px(track[i]),strokeWidth=2.5f*scale,pathEffect=PathEffect.dashPathEffect(floatArrayOf(6*scale,4*scale)))
                            }
                        }
                    }
                    balls.filter{!it.sunk}.forEach{b->
                        val p=px(b.p)
                        drawCircle(Color.Black.copy(alpha=0.35f),13*scale,p+Offset(2*scale,3*scale))
                        drawCircle(colors[b.id]?:Color.Cyan,PoolPhysics.R.toFloat()*scale,p)
                        drawCircle(Color.White.copy(alpha=0.55f),3*scale,p-Offset(4*scale,4*scale))
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    Text("Encaçapadas: "+balls.count{it.id!=0 && it.sunk})
                    Text("Ângulo: "+((angle+360)%360).roundToInt()+"°")
                }
                Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
                    Checkbox(checked=aim,onCheckedChange={aim=it});Text("Mira estendida")
                    Checkbox(checked=prediction,onCheckedChange={prediction=it});Text("Trajetórias")
                }
                Text("Ângulo • "+angle.roundToInt()+"°")
                Slider(angle.toFloat(),{angle=it.toDouble()},enabled=!running && !busy,valueRange=-180f..180f)
                Text("Força • "+(power*100).roundToInt()+"%")
                Slider(power.toFloat(),{power=it.toDouble()},enabled=!running && !busy,valueRange=0.1f..1f)
                Text("Efeito lateral • "+(spin*100).roundToInt()+"%")
                Slider(spin.toFloat(),{spin=it.toDouble()},enabled=!running && !busy,valueRange=-1f..1f)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Button(onClick={
                        busy=true
                        val snapshot=balls;val effect=spin
                        scope.launch{
                            try{
                                val best=withContext(Dispatchers.Default){PoolPhysics.autoAim(snapshot,effect)}
                                if(best!=null){angle=best.angle;power=best.power;message="Tacada calculada: bola "+best.target+", caçapa "+(best.pocket+1)+"."}
                                else message="Nenhuma tacada direta segura encontrada. Tente outro efeito ou posição."
                            }finally{busy=false}
                        }
                    },enabled=!running && !busy,modifier=Modifier.weight(1f)){Text(if(busy) "Calculando…" else "Auto Aim")}
                    Button(onClick={balls=PoolPhysics.launch(balls,angle,power,spin);running=true},enabled=!running && !busy,modifier=Modifier.weight(1f)){Text("Tacar")}
                }
                OutlinedButton(onClick={balls=PoolPhysics.initial();angle=0.0;power=0.65;spin=0.0;running=false;message="Mesa reiniciada."},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Reiniciar mesa")}
                Text(message,style=MaterialTheme.typography.bodySmall)
                Text("Simulação aproximada de treino. Efeito lateral aplicado nas tabelas. Sobreposição manual opcional.",style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
