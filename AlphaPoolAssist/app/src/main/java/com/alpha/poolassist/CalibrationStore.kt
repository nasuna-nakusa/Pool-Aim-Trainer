package com.alpha.poolassist
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import org.json.JSONObject

object CalibrationStore {
    private const val PREF="vision_runtime"
    private val names=listOf("00_raw.png","01_mesa_mask.png","02_mesa_retificada.png","03_bolas_detectadas.png","04_cacapas.png")
    fun load(context:Context){
        val json=context.getSharedPreferences(PREF,0).getString("calibration",null)?:return
        runCatching{NativeBridge.nativeSetCalibration(json)}
    }
    fun save(context:Context){
        val json=NativeBridge.nativeGetCalibration()
        context.getSharedPreferences(PREF,0).edit().putString("calibration",json).apply()
    }
    private fun dir(c:Context)=File(c.getExternalFilesDir(null)?:c.filesDir,"debug")
    @Synchronized fun saveDebug(c:Context):Boolean{
        val data=names.indices.map{NativeBridge.nativeGetDebugImage(it)?:return false}
        val d=dir(c);if(!d.exists()&&!d.mkdirs())return false
        return runCatching{names.zip(data).forEach{(name,bytes)->File(d,name).writeBytes(bytes)};true}.getOrDefault(false)
    }
    @Synchronized fun share(c:Context):Boolean{
        val files=names.map{File(dir(c),it)}
        if(files.any{!it.isFile})return false
        val uris=ArrayList(files.map{FileProvider.getUriForFile(c,c.packageName+".debugfiles",it)})
        val send=Intent(Intent.ACTION_SEND_MULTIPLE).apply{
            type="image/png";putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData=android.content.ClipData.newRawUri("debug",uris.first()).apply{uris.drop(1).forEach{addItem(android.content.ClipData.Item(it))}}
        }
        c.startActivity(Intent.createChooser(send,"Exportar diagnóstico").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
