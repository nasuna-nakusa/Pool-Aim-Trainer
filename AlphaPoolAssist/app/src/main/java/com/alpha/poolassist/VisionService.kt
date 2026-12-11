package com.alpha.poolassist
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import org.json.JSONObject
import org.json.JSONArray
import java.nio.ByteBuffer

class VisionService:Service(){
    private var thread:HandlerThread?=null
    private var worker:Handler?=null
    private var projection:MediaProjection?=null
    private var reader:ImageReader?=null
    private var display:VirtualDisplay?=null
    private var w=0;private var h=0;private var density=0
    private var lastFrame=0L
    private var lastStatus=0L
    private var lastDebug=0L
    private var savedCalibration=""
    private var scratch:ByteBuffer?=null
    @Volatile private var closing=false
    private val callback=object:MediaProjection.Callback(){
        override fun onStop(){Diagnostics.session("Captura encerrada pelo Android");stopSelf()}
        override fun onCapturedContentResize(width:Int,height:Int){
            if(!closing&&width>0&&height>0&&(w!=width||h!=height))runCatching{resize(width,height)}.onFailure{Log.e("PoolVision","Resize failed",it);Diagnostics.error("Redimensionar captura",it);stopSelf()}
        }
    }
    override fun onBind(intent:Intent?)=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action=="STOP"){stopSelf();return START_NOT_STICKY}
        if(projection!=null){return START_NOT_STICKY}
        Diagnostics.start()
        val code=intent?.getIntExtra("result",Activity.RESULT_CANCELED)?:Activity.RESULT_CANCELED
        val data=if(Build.VERSION.SDK_INT>=33)intent?.getParcelableExtra("data",Intent::class.java)else @Suppress("DEPRECATION") intent?.getParcelableExtra<Intent>("data")
        if(data==null||code!=Activity.RESULT_OK){Diagnostics.session("Autorização de captura ausente ou cancelada");stopSelf();return START_NOT_STICKY}
        try{
            val nm=getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("vision","Captura de tela",NotificationManager.IMPORTANCE_LOW))
            val end=PendingIntent.getService(this,0,Intent(this,VisionService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val note=Notification.Builder(this,"vision").setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("AlphaPoolAssist").setContentText("Análise local em andamento").setOngoing(true).addAction(Notification.Action.Builder(null,"Encerrar",end).build()).build()
            if(Build.VERSION.SDK_INT>=29)startForeground(101,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)else startForeground(101,note)
            thread=HandlerThread("AlphaVision").apply{start()};worker=Handler(requireNotNull(thread).looper)
            val wm=getSystemService(WINDOW_SERVICE) as WindowManager
            val metrics=DisplayMetrics();@Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(metrics)
            density=resources.displayMetrics.densityDpi;w=metrics.widthPixels;h=metrics.heightPixels
            NativeBridge.nativeInit();CalibrationStore.load(this)
            val mp=getSystemService(MediaProjectionManager::class.java).getMediaProjection(code,data)?:error("MediaProjection indisponível")
            projection=mp;mp.registerCallback(callback,worker)
            reader=newReader(w,h)
            display=mp.createVirtualDisplay("AlphaCapture",w,h,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,requireNotNull(reader).surface,null,worker)
            check(display!=null);Diagnostics.session("MediaProjection ativo; modo escolhido pelo Android");PoolState.status("Captura ativa")
        }catch(e:Exception){Log.e("PoolVision","Start failed",e);Diagnostics.error("Iniciar captura",e);Diagnostics.session("Falha ao iniciar captura");PoolState.status("Falha na captura: ${e.javaClass.simpleName}");stopSelf()}
        return START_NOT_STICKY
    }
    private fun newReader(width:Int,height:Int):ImageReader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,2).apply{
        setOnImageAvailableListener({r->
            val image=runCatching{r.acquireLatestImage()}.getOrNull()?:return@setOnImageAvailableListener
            try{
                val now=SystemClock.elapsedRealtime();if(closing||PoolState.configurationVisible||now-lastFrame<34)return@setOnImageAvailableListener;lastFrame=now
                val plane=image.planes[0];val source=plane.buffer
                val iw=image.width;val ih=image.height;var stride=plane.rowStride
                val frame=if(plane.pixelStride==4){source.slice()}else{
                    val count=iw*ih*4;val dst=scratch?.takeIf{it.capacity()>=count}?:ByteBuffer.allocateDirect(count).also{scratch=it}
                    dst.clear();for(y in 0 until ih)for(x in 0 until iw){val i=y*stride+x*plane.pixelStride;for(c in 0..3)dst.put(source.get(i+c))};dst.flip();stride=iw*4;dst
                }
                NativeBridge.nativeSetGroup(PoolState.options.value.group)
                val debug=PoolState.options.value.debug&&!PoolState.debugFrozen&&now-lastDebug>=2000
                if(debug){lastDebug=now;NativeBridge.nativeRequestDebug()}
                val scene=JSONObject(NativeBridge.nativeProcessFrame(frame,iw,ih,stride))
                val debugSaved=if(debug)CalibrationStore.saveDebug(this@VisionService)else null
                val calibration=NativeBridge.nativeGetCalibration()
                if(calibration!=savedCalibration){savedCalibration=calibration;CalibrationStore.save(this@VisionService)}
                val plan=JSONArray(NativeBridge.nativePlanShot())
                Diagnostics.processed(iw,ih,plane.rowStride,plane.pixelStride,source.remaining(),SystemClock.elapsedRealtime()-now,scene,plan,calibration,debugSaved)
                if(!closing){
                    PoolState.publish(Snapshot(scene,plan))
                    if(now-lastStatus>=500){
                        lastStatus=now
                        val balls=scene.optJSONArray("balls")
                        val count=balls?.length()?:0
                        var cue=0
                        for(i in 0 until count)if(balls?.optJSONObject(i)?.optString("type")=="CUE")cue++
                        PoolState.status(when {
                            !scene.optBoolean("valid")->scene.optString("reason","mesa_nao_encontrada")
                            cue==0->"Mesa OK | $count bolas | branca não confirmada"
                            cue>1->"Mesa OK | $count bolas | branca ambígua ($cue)"
                            plan.length()==0->"Mesa OK | bolas: $count | sem plano"
                            else->"Mesa OK | bolas: $count | planos: ${plan.length()}"
                        })
                    }
                }
            }catch(e:Exception){Log.w("PoolVision","Frame discarded",e);Diagnostics.error("Processar frame",e);PoolState.publish(null);PoolState.status("Erro no frame: ${e.javaClass.simpleName}")}finally{image.close()}
        },worker)
    }
    private fun resize(width:Int,height:Int){
        val next=newReader(width,height);val old=reader
        val vd=display?:run{next.close();return}
        try{vd.resize(width,height,density);vd.surface=next.surface;reader=next;w=width;h=height;Diagnostics.event("Redimensionado: ${width}x${height}");old?.close();PoolState.publish(null)}catch(e:Exception){next.close();throw e}
    }
    override fun onDestroy(){
        closing=true;Diagnostics.event("VisionService destruído");PoolState.publish(null);stopService(Intent(this,OverlayService::class.java))
        val cleanup=Runnable{runCatching{projection?.unregisterCallback(callback)};runCatching{display?.release()};runCatching{reader?.close()};runCatching{projection?.stop()};projection=null;reader=null;display=null;thread?.quitSafely()}
        if(worker?.post(cleanup)!=true)cleanup.run()
        stopForeground(STOP_FOREGROUND_REMOVE);PoolState.status("Parado");super.onDestroy()
    }
}
