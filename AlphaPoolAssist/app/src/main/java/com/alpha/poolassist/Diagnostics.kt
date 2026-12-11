package com.alpha.poolassist

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Diagnostics {
    private var state=DiagnosticSnapshot()
    @Synchronized fun start(){state=DiagnosticSnapshot(session="Solicitando MediaProjection");event("Início da sessão")}
    @Synchronized fun session(value:String){state=state.copy(session=value);event(value)}
    @Synchronized fun event(value:String){
        state=state.copy(events=(state.events+("${SystemClock.elapsedRealtime()}ms: "+value.take(300))).takeLast(12))
    }
    @Synchronized fun error(stage:String,error:Throwable){
        state=state.copy(errors=state.errors+1)
        event("$stage: ${error.javaClass.simpleName}: ${error.message.orEmpty()}")
    }
    @Synchronized fun processed(width:Int,height:Int,row:Int,pixel:Int,bytes:Int,
        time:Long,scene:JSONObject,plans:JSONArray,calibration:String,debug:Boolean?){
        val now=SystemClock.elapsedRealtime()
        val balls=scene.optJSONArray("balls")?:JSONArray()
        val counts=linkedMapOf("CUE" to 0,"EIGHT" to 0,"SOLID" to 0,"STRIPE" to 0,"UNKNOWN" to 0)
        for(i in 0 until balls.length()){
            val key=balls.optJSONObject(i)?.optString("type")?: "UNKNOWN"
            if(key in counts)counts[key]=counts.getValue(key)+1 else counts["UNKNOWN"]=counts.getValue("UNKNOWN")+1
        }
        val summary="valid=${scene.optBoolean("valid")} | reason=${scene.optString("reason","não informado")} | bolas=${balls.length()} | $counts | planos=${plans.length()} | rejeitados=${scene.optJSONArray("rejected")?.length()?:0}"
        state=state.copy(frames=state.frames+1,width=width,height=height,rowStride=row,
            pixelStride=pixel,bufferBytes=bytes,processingMs=time,lastFrameMs=now,
            firstFrameMs=if(state.firstFrameMs==0L)now else state.firstFrameMs,
            calibration=calibration,scene=summary,debugSaved=debug?:state.debugSaved)
    }
    @Synchronized fun report(context:Context):String{
        val version=runCatching{@Suppress("DEPRECATION") context.packageManager.getPackageInfo(context.packageName,0).versionName}.getOrNull()?:"?"
        val dm=context.resources.displayMetrics
        val opts=PoolState.options.value
        val flags="desenho=${opts.drawing}, debug=${opts.debug}, congelado=${PoolState.debugFrozen}, configuração=${PoolState.configurationVisible}"
        return DiagnosticReport.format(version,SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z",Locale.ROOT).format(Date()),
            "${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} | API ${Build.VERSION.SDK_INT} | ABI ${Build.SUPPORTED_ABIS.joinToString()}",
            "${dm.widthPixels}x${dm.heightPixels} | dpi=${dm.densityDpi}",
            Settings.canDrawOverlays(context),PoolState.status.value,flags,state,SystemClock.elapsedRealtime())
    }
    fun copy(context:Context,report:String):Boolean=runCatching{
        val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Alpha diagnóstico",report))
    }.isSuccess
}
