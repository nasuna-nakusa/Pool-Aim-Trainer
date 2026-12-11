package com.alpha.poolassist
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.*
import android.graphics.BitmapFactory
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

class MainActivity:AppCompatActivity(){
    private var displayedReport:String?=null
    private val permission=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){
        if(Settings.canDrawOverlays(this)) requestCapture() else {PoolState.status("Sobreposição não autorizada");Diagnostics.event("Sobreposição negada") }
    }
    private val capture=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
        val data=r.data
        if(r.resultCode!=Activity.RESULT_OK||data==null){PoolState.status("Captura cancelada");Diagnostics.event("Captura cancelada pelo usuário");return@registerForActivityResult}
        try{
            ContextCompat.startForegroundService(this,Intent(this,VisionService::class.java).putExtra("result",r.resultCode).putExtra("data",data))
            startService(Intent(this,OverlayService::class.java))
        }catch(e:Exception){stopSession();PoolState.status("Falha ao iniciar: ${e.javaClass.simpleName}")}
    }
    private val notifications=registerForActivityResult(ActivityResultContracts.RequestPermission()){startPermissionFlow()}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,32,32,32)}
        val page=ScrollView(this).apply{addView(layout)}
        val title=TextView(this).apply{text="AlphaPoolAssist";textSize=26f}
        val status=TextView(this).apply{textSize=16f;text=PoolState.status.value}
        layout.addView(title);layout.addView(status)
        fun button(label:String,action:()->Unit){layout.addView(Button(this).apply{text=label;setOnClickListener{action()}},ViewGroup.LayoutParams(-1,-2))}
        button("Iniciar captura"){
            if(Build.VERSION.SDK_INT>=33&&ContextCompat.checkSelfPermission(this,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else startPermissionFlow()
        }
        button("Encerrar captura"){stopSession()}
        button("Calibrar visão"){showVisionConfig()}
        button("Config"){
            val labels=arrayOf("Grupo aberto","Lisas","Listradas","Bola 8")
            AlertDialog.Builder(this).setTitle("Grupo de treino").setSingleChoiceItems(labels,PoolState.options.value.group){d,n->PoolState.config{it.copy(group=n)};d.dismiss()}.setNegativeButton("Cancelar",null).show()
        }
        button("Diagnóstico"){
            val report=Diagnostics.report(this);displayedReport=report
            val body=TextView(this).apply{text=report;setTextIsSelectable(true);textSize=12f;setPadding(20,16,20,16)}
            val scroll=ScrollView(this).apply{addView(body)}
            AlertDialog.Builder(this).setTitle("Diagnóstico Alpha").setView(scroll).setPositiveButton("Fechar",null).setNeutralButton("Copiar"){_,_->copyReport(report)}.show()
        }
        button("Copiar diagnóstico"){copyReport(displayedReport?:Diagnostics.report(this))}
        setContentView(page)
        lifecycleScope.launch{PoolState.status.collect{status.text=it}}
    }
    private fun copyReport(report:String){Toast.makeText(this,if(Diagnostics.copy(this,report))"Diagnóstico copiado" else "Não foi possível copiar",Toast.LENGTH_SHORT).show()}
    override fun onStart(){super.onStart();PoolState.configurationVisible=true}
    override fun onStop(){PoolState.configurationVisible=false;super.onStop()}
    private fun showVisionConfig(){
        val scroll=ScrollView(this);val content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,16,24,16)};scroll.addView(content)
        val preview=ImageView(this).apply{adjustViewBounds=true;contentDescription="Máscara do feltro"};content.addView(preview,ViewGroup.LayoutParams(-1,220))
        val status=TextView(this).apply{text="A prévia utiliza a última captura Debug salva em memória."};content.addView(status)
        var job:Job?=null
        fun refresh(){
            job?.cancel();job=lifecycleScope.launch{
                val bitmap=withContext(Dispatchers.Default){NativeBridge.nativeGetMaskPreview()?.let{BitmapFactory.decodeByteArray(it,0,it.size)}}
                preview.setImageBitmap(bitmap);status.text=if(bitmap==null)"Sem frame de referência. Ative Debug no painel antes de abrir esta tela." else "Máscara da última captura Debug"
            }
        }
        val current=JSONObject(NativeBridge.nativeGetCalibration())
        val controls=listOf(Triple("h_min",0,179),Triple("h_max",0,179),Triple("s_min",0,255),Triple("s_max",0,255),Triple("v_min",0,255),Triple("v_max",0,255),Triple("hough_p2",10,50),Triple("r_min",5,30),Triple("r_max",5,30))
        controls.forEach{(key,lo,hi)->
            val label=TextView(this);val bar=SeekBar(this).apply{max=hi-lo;progress=current.optInt(key,lo).coerceIn(lo,hi)-lo}
            label.text="$key: ${bar.progress+lo}";content.addView(label);content.addView(bar)
            bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onStartTrackingTouch(b:SeekBar){}
                override fun onProgressChanged(b:SeekBar,p:Int,fromUser:Boolean){if(!fromUser)return;NativeBridge.nativeSetVisionParam(key,(p+lo).toFloat());val actual=JSONObject(NativeBridge.nativeGetCalibration()).optInt(key,p+lo);label.text="$key: $actual";refresh()}
                override fun onStopTrackingTouch(b:SeekBar){CalibrationStore.save(this@MainActivity)}
            })
        }
        AlertDialog.Builder(this).setTitle("Calibração HSV").setView(scroll).setPositiveButton("Salvar"){_,_->CalibrationStore.save(this)}.setOnDismissListener{job?.cancel();CalibrationStore.save(this)}.show()
        refresh()
    }
    private fun startPermissionFlow(){
        if(!Settings.canDrawOverlays(this))permission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))else requestCapture()
    }
    private fun requestCapture(){
        val manager=getSystemService(MediaProjectionManager::class.java)
        val intent=manager.createScreenCaptureIntent()
        capture.launch(intent)
    }
    private fun stopSession(){stopService(Intent(this,VisionService::class.java));stopService(Intent(this,OverlayService::class.java));PoolState.publish(null);PoolState.status("Parado")}
}
