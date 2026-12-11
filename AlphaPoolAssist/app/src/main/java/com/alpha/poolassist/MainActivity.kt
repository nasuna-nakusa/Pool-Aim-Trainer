package com.alpha.poolassist
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

class MainActivity:AppCompatActivity(){
    private val permission=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){
        if(Settings.canDrawOverlays(this)) requestCapture() else PoolState.status("Sobreposição não autorizada")
    }
    private val capture=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){r->
        val data=r.data
        if(r.resultCode!=Activity.RESULT_OK||data==null){PoolState.status("Captura cancelada");return@registerForActivityResult}
        try{
            ContextCompat.startForegroundService(this,Intent(this,VisionService::class.java).putExtra("result",r.resultCode).putExtra("data",data))
            startService(Intent(this,OverlayService::class.java))
        }catch(e:Exception){stopSession();PoolState.status("Falha ao iniciar: ${e.javaClass.simpleName}")}
    }
    private val notifications=registerForActivityResult(ActivityResultContracts.RequestPermission()){startPermissionFlow()}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val layout=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,40,32,32)}
        val title=TextView(this).apply{text="AlphaPoolAssist";textSize=26f}
        val status=TextView(this).apply{textSize=16f;text=PoolState.status.value}
        layout.addView(title);layout.addView(status)
        fun button(label:String,action:()->Unit){layout.addView(Button(this).apply{text=label;setOnClickListener{action()}},ViewGroup.LayoutParams(-1,-2))}
        button("Start"){
            if(Build.VERSION.SDK_INT>=33&&ContextCompat.checkSelfPermission(this,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            else startPermissionFlow()
        }
        button("Stop"){stopSession()}
        button("Config"){
            val labels=arrayOf("Grupo aberto","Lisas","Listradas","Bola 8")
            AlertDialog.Builder(this).setTitle("Grupo de treino").setSingleChoiceItems(labels,PoolState.options.value.group){d,n->PoolState.config{it.copy(group=n)};d.dismiss()}.setNegativeButton("Cancelar",null).show()
        }
        setContentView(layout)
        lifecycleScope.launch{PoolState.status.collect{status.text=it}}
    }
    private fun startPermissionFlow(){
        if(!Settings.canDrawOverlays(this))permission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))else requestCapture()
    }
    private fun requestCapture(){
        val manager=getSystemService(MediaProjectionManager::class.java)
        val intent=if(Build.VERSION.SDK_INT>=34)manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())else manager.createScreenCaptureIntent()
        capture.launch(intent)
    }
    private fun stopSession(){stopService(Intent(this,VisionService::class.java));stopService(Intent(this,OverlayService::class.java));PoolState.publish(null);PoolState.status("Parado")}
}
