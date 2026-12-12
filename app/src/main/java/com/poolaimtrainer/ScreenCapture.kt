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

/** A user-authorized capture session; only a requested frame is analyzed and no frame is retained. */
class ScreenCapture(context:Context,resultCode:Int,data:Intent,private val trace:DetectTrace=DetectTrace(),private val onStopped:()->Unit) {
    private val thread=HandlerThread("pool-capture").apply{start()}
    private val worker=Handler(thread.looper)
    private val density=context.resources.displayMetrics.densityDpi
    private val wm=context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val projection=context.getSystemService(MediaProjectionManager::class.java).getMediaProjection(resultCode,data) ?: error("No projection")
    private var reader:ImageReader?=null
    private var display:VirtualDisplay?=null
    @Volatile private var closed=false
    private val tracker=BallTracker()
    @Volatile var whiteState=BallTracker.WhiteState(null,"perdida",0)
        private set
    private val calibrationPrefs=context.getSharedPreferences("felt_calibration_v1",Context.MODE_PRIVATE)
    @Volatile private var savedRange=FeltRange.decode(calibrationPrefs.getString("hsv_range",null))
    fun calibrationState()=savedRange?.let{"ranges_"+it.name}?:"auto_default"
    fun traceCalibration(){val saved=savedRange;if(saved==null)trace.add("calibracao.auto_default aplicada | hsv_verde=[35,85,40,255,30,255] hsv_azul=[90,130,40,255,30,255]")else trace.add("calibracao.carregada | range_vencedor=${saved.name} hsv=${saved.values()}")}
    private var copied:(()->Unit)?=null
    private var pendingMask:OverlayPixelFilter.Mask?=null
    private var width=0
    private var height=0
    private var request:((ScreenTable?,Int,Int)->Unit)?=null
    private var readyAt=0L
    private var requests=0L
    private var measuredFrameCount=0L
    private val diagnosticPrefs=context.getSharedPreferences("capture_diagnostics",Context.MODE_PRIVATE)
    private var requestLabel="outro"
    private var previousLuma:Double?=null
    private var previousLumaLabel:String?=null
    private var previousLumaWidth=0
    private var previousLumaHeight=0
    @Volatile private var readerEvents=0L
    @Volatile private var acquiredFrames=0L
    @Volatile private var earlyFrames=0L
    @Volatile private var emptyFrames=0L
    @Volatile private var acquisitionErrors=0L
    fun readerStats()="eventos=$readerEvents adquiridos=$acquiredFrames antes_prazo=$earlyFrames nulos=$emptyFrames erros=$acquisitionErrors fechado=$closed"
    @Volatile var lastDiagnostic="Nenhuma captura solicitada"
        private set
    private val cb=object:MediaProjection.Callback(){
        override fun onStop(){trace.add("projection.onStop | "+readerStats());closeInternal(false);onStopped()}
        override fun onCapturedContentResize(w:Int,h:Int){trace.add("projection.resize_callback ${w}x${h} anterior=${width}x${height}");if(w>0 && h>0 && (w!=width || h!=height) && !closed)resize(w,h)}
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
            trace.add("projection.inicializada reader=${width}x${height} RGBA_8888 buffers=2")
        }catch(e:Exception){trace.add("projection.init_exception ${e.javaClass.simpleName}: ${e.message}");closeInternal(true);throw e}
    }
    private fun makeReader(w:Int,h:Int)=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2).apply{
        setOnImageAvailableListener({r->
            readerEvents++
            val img=runCatching{r.acquireLatestImage()}.onFailure{
                acquisitionErrors++
                if(acquisitionErrors<=3||acquisitionErrors%30==0L)trace.add("reader.acquire_exception ${it.javaClass.simpleName}: ${it.message}")
            }.getOrNull()
            if(img==null){emptyFrames++;return@setOnImageAvailableListener}
            acquiredFrames++
            try{
                val callback=request
                if(callback!=null && android.os.SystemClock.elapsedRealtime()<readyAt)earlyFrames++
                if(callback!=null && android.os.SystemClock.elapsedRealtime()>=readyAt){
                    trace.add("reader.frame_aceito req=$requests ${img.width}x${img.height} | "+readerStats())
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
                    val scale=min(1.0,960.0/max(frameWidth,frameHeight))
                    sw=(frameWidth*scale).roundToInt();sh=(frameHeight*scale).roundToInt()
                    details="original=${frameWidth}x${frameHeight} | stride=$stride | pixel_stride=$pixelStride | buffer=${buffer.limit()}"
                    val pixels=IntArray(sw*sh)
                    for(y in 0 until sh)for(x in 0 until sw){
                        val i=(y/scale).toInt()*stride+(x/scale).toInt()*pixelStride
                        pixels[y*sw+x]=0xff000000.toInt() or ((buffer.get(i).toInt() and 255) shl 16) or ((buffer.get(i+1).toInt() and 255) shl 8) or (buffer.get(i+2).toInt() and 255)
                    }

                    var dark=0;var total=0;var sum=0L
                    for(i in pixels.indices step 31){val c=pixels[i];val hi=max((c ushr 16) and 255,max((c ushr 8) and 255,c and 255));if(hi<16)dark++;sum+=hi;total++}
                    details+=" | escuros=${dark*100/max(1,total)}% | brilho_medio=${sum/max(1,total)}"
                    val readMs=android.os.SystemClock.elapsedRealtime()-started
                    trace.add("reader.copia_concluida req=$requests frame=${sw}x${sh} tempo=${readMs}ms")
                    // SUPOSIÇÃO: primeiro_frame é o primeiro frame medido desta sessão.
                    // Estatística independente do detector; não altera pixels nem decisões.
                    var lumaSum=0L
                    var lumaDark=0
                    var lumaSamples=0
                    for(i in pixels.indices step 31){
                        val rgb=pixels[i]
                        val red=(rgb ushr 16) and 255
                        val green=(rgb ushr 8) and 255
                        val blue=rgb and 255
                        val y=(2126*red+7152*green+722*blue+5000)/10000
                        lumaSum+=y.toLong()
                        if(y<16)lumaDark++
                        lumaSamples++
                    }
                    val firstMeasured=measuredFrameCount++==0L
                    val mean=lumaSum.toDouble()/max(1,lumaSamples)
                    val darkPercent=100.0*lumaDark/max(1,lumaSamples)
                    // Compare only measured frames from the same context and dimensions.
                    // A zero difference is not proof that the image is unchanged.
                    val previous=previousLuma.takeIf{previousLumaLabel==requestLabel && previousLumaWidth==frameWidth && previousLumaHeight==frameHeight}
                    val lumaVariation=previous?.let{String.format(java.util.Locale.ROOT,"%.2f",abs(mean-it))}?:"NA"
                    previousLuma=mean
                    previousLumaLabel=requestLabel
                    previousLumaWidth=frameWidth
                    previousLumaHeight=frameHeight
                    // SUPOSIÇÃO: o rótulo manual descreve o contexto informado pelo usuário,
                    // não a identidade do aplicativo efetivamente capturado.
                    trace.add(String.format(java.util.Locale.ROOT,
                        "capture.frame_luma | req=%d | luma_media=%.2f | escuros_pct=%.2f | var_luma_vs_anterior=%s | primeiro_frame=%b | label=%s",
                        requests,mean,darkPercent,lumaVariation,firstMeasured,requestLabel))

                    onCopied?.invoke()
                    val visionStart=android.os.SystemClock.elapsedRealtime()
                    stage="filtro_overlay"
                    val filtered=OverlayPixelFilter.remove(sw,sh,pixels,requestedMask)
                    val filterInfo="vision.overlay_verificado=${filtered.verified} | pixels_desenho_bruto=${filtered.expectedPixels} | pixels_cor_pura=${filtered.rawColorPixels} | pixels_descartados=${filtered.removed} | vision.overlay_pixels_descartados=${filtered.removed}"
                    details+=" | "+filterInfo
                    trace.add("$filterInfo req=$requests")
                    stage="detector"
                    val raw=if(total>0&&dark*100>=98*total){
                        stage="frame_sem_conteudo_util"
                        trace.add("detect.frame_sem_conteudo_util req=$requests | "+details+" | verificacao: captura escura, ranges HSV não recuperam pixels ausentes")
                        null
                    }else TableVision.detect(sw,sh,pixels,cache=null,calibration=savedRange,autoCalibration=true,overlayMask=filtered.mask){step->
                        stage=step
                        if(step.startsWith("detect.")||step.startsWith("mesa_sem_candidato")||step.startsWith("vision.raio_mediana"))trace.add(step)
                    }
                    // Persist only after a plausible table was detected, never from a blank frame.
                    if(savedRange==null&&raw?.feltCalibration!=null){
                        val range=raw.feltCalibration
                        if(calibrationPrefs.edit().putString("hsv_range",range.encode()).commit()){
                            savedRange=range
                            trace.add("calibracao.auto_persistida | range_vencedor=${range.name} hsv=${range.values()}")
                        }else trace.add("calibracao.persistencia_falhou")
                    }
                    val tracked=raw?.let{tracker.update(it)}
                    whiteState=if(tracked==null)tracker.missingScene()else tracker.whiteState()
                    val ws=whiteState
                    if(ws.source=="raw"&&ws.ball!=null){
                        val whiteBall=ws.ball
                        trace.add("branca.deteccao raw=aceita x=${(whiteBall.x*(raw!!.right-raw.left)+raw.left).roundToInt()} y=${(whiteBall.y*(raw.bottom-raw.top)+raw.top).roundToInt()} conf="+String.format(java.util.Locale.ROOT,"%.2f",whiteBall.confidence))
                    }
                    details+=" | branca_fonte=${ws.source} | branca_ausente_frames=${ws.missed}"
                    trace.add("branca.estado fonte=${ws.source} ausente_frames=${ws.missed} req=$requests")
                    val aimStart=System.nanoTime()
                    val white=tracked?.balls?.filter{it.kind==BallKind.WHITE}?.singleOrNull()
                    var observed:VisualAimPlanner.Result?=null
                    var aim:Double?=null
                    if(tracked!=null&&white!=null&&tracked.whiteMissed==0){
                        val reading=AimLineDetector.read(sw,sh,pixels,tracked,white)
                        val line=reading.line
                        trace.add("aim.hough linhas=${reading.lines} apos_filtro=${reading.filtered} aim_detected=${line!=null} | aim_dir=${line?.direction} | linha_comprimento=${line?.length?:0.0}")
                        if(line!=null){
                            val ordered=listOf(white)+tracked.balls.filter{it.kind!=BallKind.WHITE}
                            observed=VisualAimPlanner.plan(tracked,ordered,line)
                            val tw=tracked.right-tracked.left;val th=tracked.bottom-tracked.top
                            aim=Math.toDegrees(atan2(line.direction.y*PoolPhysics.HEIGHT/th,line.direction.x*PoolPhysics.WIDTH/tw))
                            trace.add("aim.raycast target=${observed.target?:"none"} contact=${observed.contact} motivo=${observed.rayReason} tempo=${observed.rayMillis}ms")
                            trace.add("aim.rota target=${observed.target?:"none"} rotas=${observed.routes.size} melhor_difficulty=${observed.routes.firstOrNull()?.difficulty} cacapa=${observed.routes.firstOrNull()?.id} tempo=${observed.routeMillis}ms")
                        }
                    }else trace.add("aim.hough linhas=0 apos_filtro=0 aim_detected=false | motivo=branca_nao_confirmada")
                    val result=tracked?.copy(aimAngle=aim,visualAim=observed,aimMillis=(System.nanoTime()-aimStart)/1_000_000.0)
                    val visionMs=android.os.SystemClock.elapsedRealtime()-visionStart
                    lastDiagnostic="$details | etapa=$stage | resultado=${if(result==null) "sem_mesa" else "ok"} | modo_pipeline=sincrono | cache_mesa=desativado | tempo_leitura=${readMs}ms | tempo_visao=${visionMs}ms | tempo=${readMs+visionMs}ms"
                    trace.add("reader.resultado req=$requests etapa=$stage mesa=${result!=null} bolas=${result?.balls?.size?:0} tempo=${visionMs}ms | "+details)
                    if(!closed)callback(result,sw,sh)
                    }catch(e:Exception){
                        lastDiagnostic="$details | etapa=$stage | excecao=${e.javaClass.simpleName}: ${e.message.orEmpty()} | local=${e.stackTrace.firstOrNull()}"
                        trace.add("reader.process_exception req=$requests etapa=$stage ${e.javaClass.simpleName}: ${e.message}")
                        whiteState=tracker.missingScene()
                        callback(null,sw,sh)
                    }
                }
            }finally{img.close()}
        },worker)
    }
    private fun resize(w:Int,h:Int){
        previousLuma=null
        trace.add("reader.resize iniciando ${w}x${h} | "+readerStats())
        val old=reader
        val next=makeReader(w,h)
        display?.resize(w,h,density);display?.surface=next.surface
        reader=next;width=w;height=h;old?.close()
        trace.add("reader.resize concluido; reader antigo fechado")
    }
    fun scan(mask:OverlayPixelFilter.Mask?=null,onCopied:()->Unit={},callback:(ScreenTable?,Int,Int)->Unit){
        trace.add("reader.scan solicitacao enviada")
        val posted=worker.post{
            if(closed){trace.add("reader.scan recusado: fechado");lastDiagnostic="Captura encerrada";callback(null,0,0);return@post}
            requests++
            val nextLabel=diagnosticPrefs.getString("label_teste_atual","outro")?:"outro"
            if(nextLabel!=requestLabel)previousLuma=null
            requestLabel=nextLabel
            trace.add("reader.scan req=$requests pendente_anterior=${request!=null} | "+readerStats())
            lastDiagnostic="Aguardando frame";request=callback;copied=onCopied;pendingMask=mask;readyAt=android.os.SystemClock.elapsedRealtime()+320
            worker.postDelayed({if(request===callback){trace.add("reader.timeout req=$requests | "+readerStats());request=null;copied=null;pendingMask=null;lastDiagnostic="Timeout: nenhum frame disponível após solicitação";whiteState=tracker.missingScene();callback(null,0,0)}},2500)
        }
        if(!posted)trace.add("reader.scan falha: Handler.post=false")
    }
    fun close(){worker.post{closeInternal(true)}}
    private fun closeInternal(stop:Boolean){
        if(closed)return
        trace.add("reader.closeInternal stop=$stop | "+readerStats())
        closed=true;request=null;copied=null;pendingMask=null;display?.release();reader?.close();projection.unregisterCallback(cb)
        if(stop)projection.stop()
        thread.quitSafely()
    }
}
