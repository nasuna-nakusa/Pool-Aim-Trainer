package com.poolaimtrainer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.view.WindowManager
import kotlin.math.*
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.ArrayBlockingQueue

/** A user-authorized capture session; only a requested frame is analyzed and no frame is retained. */
class ScreenCapture(context:Context,resultCode:Int,data:Intent,private val onStopped:()->Unit) {
    private val thread=HandlerThread("pool-capture").apply{start()}
    private val worker=Handler(thread.looper)
    private val density=context.resources.displayMetrics.densityDpi
    private val wm=context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val projection=context.getSystemService(MediaProjectionManager::class.java).getMediaProjection(resultCode,data) ?: error("No projection")
    private var reader:ImageReader?=null
    private var display:VirtualDisplay?=null
    @Volatile private var closed=false
    private val vision=ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,ArrayBlockingQueue<Runnable>(1))
    private val cache=TableCache()
    private val tracker=BallTracker()
    @Volatile var lastVisionMs=0L
        private set
    @Volatile var droppedFrames=0L
        private set
    private var copied:(()->Unit)?=null
    private var pendingMask:CaptureMask?=null
    private var width=0
    private var height=0
    private var request:((ScreenTable?,Int,Int)->Unit)?=null
    private var readyAt=0L
    @Volatile var lastDiagnostic="Nenhuma captura solicitada"
        private set
    private val cb=object:MediaProjection.Callback(){
        override fun onStop(){closeInternal(false);onStopped()}
        override fun onCapturedContentResize(w:Int,h:Int){if(w>0 && h>0 && (w!=width || h!=height) && !closed)resize(w,h)}
    }
    init{
        projection.registerCallback(cb,worker)
        val metrics=android.util.DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(metrics)
        try{
            width=metrics.widthPixels;height=metrics.heightPixels
            reader=makeReader(width,height)
            display=projection.createVirtualDisplay("Pool vision",width,height,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader!!.surface,null,worker)
            check(display!=null)
        }catch(e:Exception){closeInternal(true);throw e}
    }
    private fun makeReader(w:Int,h:Int)=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2).apply{
        setOnImageAvailableListener({r->
            val img=runCatching{r.acquireLatestImage()}.getOrNull()?:return@setOnImageAvailableListener
            try{
                val callback=request
                if(callback!=null && android.os.SystemClock.elapsedRealtime()>=readyAt){
                    request=null
                    val onCopied=copied;copied=null
                    val requestedMask=pendingMask;pendingMask=null
                    var stage="leitura_rgba"
                    var sw=0;var sh=0
                    var details=""
                    val started=android.os.SystemClock.elapsedRealtime()
                    try {
                    val frameWidth=img.width;val frameHeight=img.height
                    val plane=img.planes[0];val buffer=plane.buffer;val stride=plane.rowStride;val pixelStride=plane.pixelStride
                    val scale=min(1.0,640.0/max(frameWidth,frameHeight))
                    sw=(frameWidth*scale).roundToInt();sh=(frameHeight*scale).roundToInt()
                    details="original=${frameWidth}x${frameHeight} | stride=$stride | pixel_stride=$pixelStride | buffer=${buffer.limit()}"
                    val pixels=IntArray(sw*sh)
                    val columns=IntArray(sw){(it/scale).toInt().coerceAtMost(frameWidth-1)*pixelStride}
                    for(y in 0 until sh)for(x in 0 until sw){
                        val i=(y/scale).toInt().coerceAtMost(frameHeight-1)*stride+columns[x]
                        pixels[y*sw+x]=0xff000000.toInt() or ((buffer.get(i).toInt() and 255) shl 16) or ((buffer.get(i+1).toInt() and 255) shl 8) or (buffer.get(i+2).toInt() and 255)
                    }

                    var dark=0;var total=0;var sum=0L
                    for(i in pixels.indices step 31){val c=pixels[i];val hi=max((c ushr 16) and 255,max((c ushr 8) and 255,c and 255));if(hi<16)dark++;sum+=hi;total++}
                    details+=" | escuros=${dark*100/max(1,total)}% | brilho_medio=${sum/max(1,total)}"
                    val readMs=android.os.SystemClock.elapsedRealtime()-started
                    onCopied?.invoke()
                    if(vision.queue.remainingCapacity()==0){droppedFrames++;lastDiagnostic="$details | frame_descartado=$droppedFrames | fila cheia";callback(null,sw,sh)}else vision.execute {
                        val visionStart=android.os.SystemClock.elapsedRealtime()
                        var visionStage="detector"
                        try {
                            val mask=requestedMask?.takeIf{it.matches(sw,sh)}
                            mask?.removeDrawing(pixels)
                            val detected=TableVision.detect(sw,sh,pixels,cache){step->visionStage=step}
                            val raw=detected?.let{d->if(mask==null)d else d.copy(balls=d.balls.filterNot{mask.heavilyCovered(d,it)},tentative=d.tentative.filterNot{mask.heavilyCovered(d,it)},diagnostics=d.diagnostics+" | overlay_mask_px="+mask.count())}
                            val trackStart=android.os.SystemClock.elapsedRealtime()
                            val result=raw?.let{tracker.update(it)}
                            val trackMs=android.os.SystemClock.elapsedRealtime()-trackStart
                            val visionMs=android.os.SystemClock.elapsedRealtime()-visionStart;lastVisionMs=visionMs
                            lastDiagnostic="$details | etapa=$visionStage | resultado=${if(result==null) "sem_mesa" else "ok"} | tempo_leitura=${readMs}ms | tempo_resize=${readMs}ms | tempo_tracking=${trackMs}ms | frame_descartado=$droppedFrames | tempo_visao=${visionMs}ms | tempo=${readMs+visionMs}ms"
                            if(!closed)callback(result,sw,sh)
                        }catch(e:Exception){lastDiagnostic="$details | etapa=$visionStage | excecao=${e.javaClass.simpleName}: ${e.message.orEmpty()} | local=${e.stackTrace.firstOrNull()}";if(!closed)callback(null,sw,sh)}
                    }
                    }catch(e:Exception){
                        lastDiagnostic="$details | etapa=$stage | excecao=${e.javaClass.simpleName}: ${e.message.orEmpty()} | local=${e.stackTrace.firstOrNull()}"
                        callback(null,sw,sh)
                    }
                }
            }finally{img.close()}
        },worker)
    }
    private fun resize(w:Int,h:Int){
        val old=reader
        val next=makeReader(w,h)
        display?.resize(w,h,density);display?.surface=next.surface
        reader=next;width=w;height=h;old?.close()
    }
    fun scan(mask:CaptureMask?=null,onCopied:()->Unit={},callback:(ScreenTable?,Int,Int)->Unit){
        worker.post{
            if(closed){lastDiagnostic="Captura encerrada";callback(null,0,0);return@post}
            lastDiagnostic="Aguardando frame";request=callback;copied=onCopied;pendingMask=mask;readyAt=android.os.SystemClock.elapsedRealtime()+64
            worker.postDelayed({if(request===callback){request=null;copied=null;pendingMask=null;lastDiagnostic="Timeout: nenhum frame disponível após solicitação";callback(null,0,0)}},2500)
        }
    }
    fun close(){worker.post{closeInternal(true)}}
    private fun closeInternal(stop:Boolean){
        if(closed)return
        closed=true;request=null;copied=null;pendingMask=null;vision.shutdownNow();display?.release();reader?.close();projection.unregisterCallback(cb)
        if(stop)projection.stop()
        thread.quitSafely()
    }
}
