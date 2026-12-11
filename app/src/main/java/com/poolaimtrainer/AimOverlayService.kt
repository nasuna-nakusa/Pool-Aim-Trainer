package com.poolaimtrainer

import android.app.*
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.*
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.math.*
import java.util.concurrent.Executors

class AimOverlayService: Service() {
    private lateinit var wm: WindowManager
    private lateinit var board: Guide
    private lateinit var panel: LinearLayout
    private lateinit var status: TextView
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var modeButton: Button
    private var editing=true
    private var mode="calibrate"
    private var first: PointF?=null
    private var table: RectF?=null
    private var balls=listOf<Ball>()
    private var angle=0.0
    private var angleSource="não confirmado"
    private var power=0.65
    private var spin=0.0
    private var prediction:Prediction?=null
    private var routes=listOf<RoutePlan>()
    private var aimedRoute:AimedRoute?=null
    private var visualAim:VisualAimPlanner.Result?=null
    private var aimDetected=false
    private var aimMs=0.0
    private var routeIndex=0
    private var physicsMs=0L
    private var renderMs=0.0
    private val executor=Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private var generation=0
    private var stopped=false
    private var busy=false
    private var capture:ScreenCapture?=null
    private var scanning=false
    private var continuous=false
    private var group:BallKind?=null
    private var kinds=emptyMap<Int,BallKind>()
    private var lastVision:List<Ball>?=null
    private var lastScanSummary="Nenhuma captura realizada"
    private var scanCount=0
    private var lastReport:String?=null
    private var whiteSource="perdida"
    private var whiteMissed=0
    private var tableDisplayKey:String?=null
    private var resetReason="Inicialização"
    private val detectTrace=DetectTrace()
    private var completedScans=0
    private var validScans=0
    private var drawingReady=false
    private var drawingFailures=0
    private fun updateDrawingGate(valid:Boolean){
        if(valid){drawingFailures=0;drawingReady=true}else{drawingFailures++;if(drawingFailures>3)drawingReady=false}
        detectTrace.add("overlay.guard desenho_ativo=$drawingReady falhas=$drawingFailures")
        detectTrace.add("overlay.desenho_aplicado ativo=$drawingReady | acao=${when{board.visibility==View.GONE->"view_GONE";board.visibility==View.INVISIBLE->"view_INVISIBLE";!editing&&!drawingReady->"view_TRANSPARENT";else->"view_VISIBLE"}} | motivo=${if(valid)"deteccao_valida" else "falhas_$drawingFailures"} | visibilidade=${board.visibility} view_alpha=${board.alpha} janela_alpha=${params.alpha} anexada=${board.isAttachedToWindow} canvas_vazio_por_guard=${!editing&&!drawingReady}")
    }
    private var lastSkip=""
    private fun traceState()="modo=$mode mesa=${table!=null} calibracao=${tableDisplayKey?:capture?.calibrationState()?:"ausente"} bolas=${balls.size} analises=$scanCount continuous=$continuous scanning=$scanning busy=$busy captura=${capture!=null}"
    private fun displayKey():String {
        val m=android.util.DisplayMetrics()
        @Suppress("DEPRECATION") val d=wm.defaultDisplay
        @Suppress("DEPRECATION") d.getRealMetrics(m)
        @Suppress("DEPRECATION") val rotation=d.rotation
        return "${m.widthPixels}x${m.heightPixels}/$rotation"
    }
    private fun overlayState():String {
        if(!::board.isInitialized||!::panel.isInitialized||!::params.isInitialized)return "overlay_indisponivel"
        val p=panel.layoutParams as? WindowManager.LayoutParams
        val panelSecure=p!=null&&(p.flags and WindowManager.LayoutParams.FLAG_SECURE)!=0
        val boardSecure=(params.flags and WindowManager.LayoutParams.FLAG_SECURE)!=0
        return "overlay.painel_flags_secure=$panelSecure | overlay.desenho_flags_secure=$boardSecure | painel_visivel=${panel.visibility==View.VISIBLE} | desenho_visivel=${board.visibility==View.VISIBLE} | desenho_ativo=$drawingReady | falhas_desenho=$drawingFailures"
    }
    private fun diagnostic():String=buildString{
        appendLine("Pool Aim Pro 1.4.9 — Diagnóstico")
        appendLine("Pacote: "+packageName)
        appendLine("Android: "+Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT)
        appendLine("Dispositivo: "+Build.MODEL)
        appendLine("Captura ativa: "+(capture!=null))
        appendLine("Sobreposição autorizada: "+Settings.canDrawOverlays(this@AimOverlayService))
        appendLine(overlayState())
        appendLine("Análises: "+scanCount)
        appendLine("Callbacks recebidos: $completedScans | Mesas válidas: $validScans")
        appendLine("ImageReader: "+(capture?.readerStats()?:"indisponível"))
        appendLine("Última análise: "+lastScanSummary)
        appendLine("Pipeline: "+(capture?.lastDiagnostic?:"captura indisponível"))
        appendLine("Estado: "+status.text)
        appendLine("Mesa: "+(table!=null))
        appendLine("Última reinicialização: "+resetReason)
        appendLine("Tela atual: "+displayKey()+" | calibração: "+(capture?.calibrationState()?:tableDisplayKey?:"ausente")+" | geometria: "+(tableDisplayKey?:"ausente"))
        appendLine("Bolas armazenadas: "+balls.size)
        appendLine("Branca confirmada: "+(balls.any{it.id==0}&&whiteSource!="retida"&&whiteSource!="perdida"))
        appendLine("branca_fonte=$whiteSource | branca_ausente_frames=$whiteMissed")
        appendLine("Modo: "+mode)
        appendLine("Grupo: "+(group?.name?:"incerto"))
        appendLine("Rotas verificadas: "+routes.size)
        appendLine("Rotas geométricas da mira: "+(visualAim?.routes?.size?:0))
        appendLine("aim_detected=$aimDetected | target="+(aimedRoute?.hit?.target?.id?:"none")+" | tempo_aim="+String.format(java.util.Locale.ROOT,"%.2f",aimMs)+"ms | sem_cacapa="+(aimedRoute!=null&&aimedRoute?.viable!=true))
        appendLine("blockers="+(aimedRoute?.blockers?.distinctBy{it.ball.id}?.size?:0)+" | tempo_blockers="+String.format(java.util.Locale.ROOT,"%.3f",aimedRoute?.blockerMillis?:0.0)+"ms")
        appendLine("tempo_fisica="+physicsMs+"ms | tempo_render="+String.format(java.util.Locale.ROOT,"%.2f",renderMs)+"ms")
        appendLine("Origem do ângulo: "+angleSource)
        appendLine("Ângulo do modelo: "+if(angleSource=="não confirmado")"N/D" else String.format(java.util.Locale.ROOT,"%.2f",angle))
        appendLine("Rastreamento Detectar:")
        appendLine(detectTrace.snapshot())
    }.trimEnd()
    private val repeatScan=object:Runnable {
        override fun run(){
            if(continuous && !stopped){
                if(!scanning && !busy){lastSkip="";scan()}
                else {
                    val reason="scanning=$scanning busy=$busy"
                    if(reason!=lastSkip){lastSkip=reason;detectTrace.add("loop.tick bloqueado $reason")}
                }
                handler.postDelayed(this,750)
            }else detectTrace.add("loop.tick encerrado continuous=$continuous stopped=$stopped")
        }
    }
    override fun onBind(intent:Intent?) = null
    override fun onStartCommand(intent:Intent?, flags:Int,startId:Int):Int {
        if(intent?.action=="STOP"){stopSelf();return START_NOT_STICKY}
        detectTrace.add("service.onStartCommand action=${intent?.action} existente=${::board.isInitialized}")
        val vision=intent?.action=="VISION"
        val existing=::board.isInitialized
        if(existing && !vision)return START_NOT_STICKY
        if(!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY}
        val nm=getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("aim","Mira flutuante",NotificationManager.IMPORTANCE_LOW))
        val stop=PendingIntent.getService(this,1,Intent(this,AimOverlayService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification=Notification.Builder(this,"aim").setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle("Pool Aim Pro").setContentText("Sobreposição manual ativa").setOngoing(true).addAction(Notification.Action.Builder(null,"Encerrar",stop).build()).build()
        if(Build.VERSION.SDK_INT>=29){
            val type=(if(Build.VERSION.SDK_INT>=34)ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0) or (if(vision)ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0)
            startForeground(20,notification,type)
        }else startForeground(20,notification)
        if(vision){
            val data=if(Build.VERSION.SDK_INT>=33)intent?.getParcelableExtra("projection",Intent::class.java) else @Suppress("DEPRECATION") intent?.getParcelableExtra<Intent>("projection")
            if(data!=null && capture==null){
                capture=runCatching{ScreenCapture(this,intent!!.getIntExtra("code",-1),data,detectTrace){handler.post{if(!stopped){detectTrace.add("service.projection_stop: loop desativado | "+traceState());continuous=false;capture=null;if(::status.isInitialized)status.text="Captura encerrada pelo Android."}}}}.getOrNull()
            }
        }
        if(existing){status.text=if(capture!=null)"Visão pronta. Toque em Detectar." else "Captura indisponível.";return START_NOT_STICKY}
        wm=getSystemService(WINDOW_SERVICE) as WindowManager
        board=Guide()
        params=WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply{alpha=0.65f;gravity=Gravity.TOP or Gravity.START}
        try {
            wm.addView(board,params)
            createPanel()
            detectTrace.add(overlayState())
        } catch(e:Exception){stopSelf()}
        return START_NOT_STICKY
    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).roundToInt()
    private fun button(label:String,action:()->Unit):Button=Button(this).apply{
        text=label; textSize=12f;isAllCaps=false;minHeight=dp(36);minimumHeight=dp(36);minWidth=0;minimumWidth=0
        setPadding(dp(9),dp(5),dp(9),dp(5));setTextColor(Color.WHITE);background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(8).toFloat();setColor(0xFF30423C.toInt())};setOnClickListener{action()}
    }
    private fun createPanel(){
        panel=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(9),dp(8),dp(9),dp(8));background=android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(14).toFloat();setColor(0xF0182521.toInt())}}
        status=TextView(this).apply{setTextColor(Color.WHITE);textSize=11f;text=if(capture!=null)"Abra a mesa e toque Detectar." else "Abra a mesa; marque os 2 cantos."}
        val title=TextView(this).apply{text="POOL AIM PRO  •  1.4.9";textSize=14f;setTextColor(0xFF86EFAC.toInt());setPadding(dp(4),dp(2),dp(4),dp(6))}
        val expanded=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        val bubble=TextView(this).apply{text="P";gravity=Gravity.CENTER;textSize=24f;setTextColor(Color.WHITE);background=android.graphics.drawable.GradientDrawable().apply{shape=android.graphics.drawable.GradientDrawable.OVAL;setColor(0xFF235B47.toInt())};visibility=View.GONE;contentDescription="Expandir painel com dois toques"}
        fun minimize(value:Boolean){expanded.visibility=if(value)View.GONE else View.VISIBLE;bubble.visibility=if(value)View.VISIBLE else View.GONE;panel.setPadding(if(value)0 else dp(9),if(value)0 else dp(8),if(value)0 else dp(9),if(value)0 else dp(8));panel.background=if(value)null else android.graphics.drawable.GradientDrawable().apply{cornerRadius=dp(14).toFloat();setColor(0xF0182521.toInt())}}
        val titleRow=LinearLayout(this);titleRow.addView(title,LinearLayout.LayoutParams(0,-2,1f));titleRow.addView(button("−"){minimize(true)});expanded.addView(titleRow);expanded.addView(status)
        val row=LinearLayout(this)
        val extra=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;visibility=View.GONE}
        modeButton=button("Jogar"){setEditing(!editing)}
        row.addView(modeButton)
        row.addView(button("Detectar"){onDetectClicked()})
        row.addView(button("Menu"){extra.visibility=if(extra.visibility==View.VISIBLE) View.GONE else View.VISIBLE})
        row.addView(button("Fechar"){stopSelf()})
        expanded.addView(row)
        val diagRow=LinearLayout(this)
        val reportText=TextView(this).apply{setTextColor(Color.WHITE);textSize=11f;setPadding(dp(6),dp(6),dp(6),dp(6))}
        val reportView=ScrollView(this).apply{visibility=View.GONE;addView(reportText)}
        diagRow.addView(button("Diagnóstico"){
            if(reportView.visibility==View.VISIBLE)reportView.visibility=View.GONE
            else{lastReport=diagnostic();reportText.text=lastReport;extra.visibility=View.GONE;reportView.visibility=View.VISIBLE}
        })
        diagRow.addView(button("Copiar diagnóstico"){
            val report=diagnostic();lastReport=report;reportView.visibility=View.GONE
            val ok=runCatching{(getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Pool Aim Pro",report))}.isSuccess
            Toast.makeText(this,if(ok)"Diagnóstico copiado" else "Falha ao copiar",Toast.LENGTH_SHORT).show()
        })
        expanded.addView(diagRow)
        expanded.addView(reportView,LinearLayout.LayoutParams(dp(220),dp(92)))
        fun addRow(vararg buttons:Button){val r=LinearLayout(this);buttons.forEach{r.addView(it)};extra.addView(r)}
        addRow(button("Visão contínua"){
            continuous=!continuous;handler.removeCallbacks(repeatScan)
            if(continuous && capture!=null){lastVision=null;handler.post(repeatScan)}else{continuous=false;status.text="Visão contínua desativada."}
        },button("Grupo"){
            group=when(group){null->BallKind.SOLID;BallKind.SOLID->BallKind.STRIPE;BallKind.STRIPE->BallKind.BLACK;else->null}
            status.text="Seu grupo: "+(group?.name?:"incerto");routes=emptyList();prediction=null;board.invalidate();if(balls.any{it.id==0})autoAim()
        })
        addRow(button("Mesa"){resetTable()},button("Branca"){setMode("cue","Toque no centro da bola branca.")},button("Bolas"){setMode("balls","Toque nas bolas-alvo, uma por vez.")})
        addRow(button("Mirar"){setMode("aim","Toque na direção da tacada.")},button("Calcular rota"){autoAim()},button("Limpar"){balls=emptyList();changed();setMode("cue","Marque a branca novamente.")})
        addRow(button("Desfazer"){balls=balls.dropLast(1);changed()},button("Força −"){power=(power-0.1).coerceAtLeast(0.1);changed();values()},button("Força +"){power=(power+0.1).coerceAtMost(1.0);changed();values()})
        addRow(button("Efeito −"){spin=(spin-0.25).coerceAtLeast(-1.0);changed();values()},button("Efeito +"){spin=(spin+0.25).coerceAtMost(1.0);changed();values()},button("Zero"){spin=0.0;changed();values()})
        addRow(button("Próxima rota"){if(routes.isNotEmpty()){routeIndex=(routeIndex+1)%routes.size;showRoute()}})
        expanded.addView(extra)
        panel.addView(expanded);panel.addView(bubble,LinearLayout.LayoutParams(dp(56),dp(56)))
        val prefs=getSharedPreferences("hub",MODE_PRIVATE)
        val p=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.START;x=prefs.getInt("x",dp(8));y=prefs.getInt("y",dp(8))}
        wm.addView(panel,p)
        fun constrain(){val m=android.util.DisplayMetrics();@Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m);p.x=p.x.coerceIn(0,(m.widthPixels-panel.width).coerceAtLeast(0));p.y=p.y.coerceIn(0,(m.heightPixels-panel.height).coerceAtLeast(0));if(!stopped)wm.updateViewLayout(panel,p)}
        panel.addOnLayoutChangeListener{_,l,t,r,b,ol,ot,orr,ob->if(r-l!=orr-ol||b-t!=ob-ot)panel.post{if(!stopped)constrain()}}
        val drag=object:View.OnTouchListener{
            var sx=0f;var sy=0f;var ox=0;var oy=0;var moved=false;var lastTap=0L
            override fun onTouch(v:View,e:MotionEvent):Boolean{
                when(e.actionMasked){
                    MotionEvent.ACTION_DOWN->{sx=e.rawX;sy=e.rawY;ox=p.x;oy=p.y;moved=false}
                    MotionEvent.ACTION_MOVE->{if(abs(e.rawX-sx)+abs(e.rawY-sy)>dp(5))moved=true;if(moved){p.x=(ox+e.rawX-sx).toInt();p.y=(oy+e.rawY-sy).toInt();constrain()}}
                    MotionEvent.ACTION_UP->{prefs.edit().putInt("x",p.x).putInt("y",p.y).apply();if(v===bubble&&!moved){val now=SystemClock.elapsedRealtime();if(now-lastTap<350){lastTap=0L;minimize(false)}else lastTap=now}}
                }
                return true
            }
        }
        title.setOnTouchListener(drag);bubble.setOnTouchListener(drag)
    }
    private fun onDetectClicked(){
        detectTrace.add("botao_detectar: iniciando | "+traceState())
        capture?.let{session->
            session.traceCalibration()
            mode="aim"
            detectTrace.add("botao_detectar: modo_forced=aim")
        }
        if(capture!=null&&!continuous){
            detectTrace.add("botao_detectar: ativar loop e postar repeatScan")
            continuous=true
            handler.removeCallbacks(repeatScan)
            handler.post(repeatScan)
        }else {
            detectTrace.add("botao_detectar: chamar scan()")
            scan()
        }
        detectTrace.add("botao_detectar: handler retornou | "+traceState())
    }
    private fun values(){status.text="Força "+(power*100).roundToInt()+"% | efeito "+(spin*100).roundToInt()+"%"}
    private fun setMode(next:String,hint:String){detectTrace.add("setMode($next) solicitado | "+traceState());if(busy||scanning)return;continuous=false;handler.removeCallbacks(repeatScan);mode=next;setEditing(true);status.text=hint}
    private fun resetTable(reason:String="Solicitação manual"){drawingReady=false;drawingFailures=0;detectTrace.add("resetTable: motivo=$reason | "+traceState());whiteSource="perdida";whiteMissed=0;angleSource="não confirmado";resetReason=reason;tableDisplayKey=null;lastReport=null;first=null;table=null;balls=emptyList();kinds=emptyMap();lastVision=null;changed();setMode("calibrate","Marque os 2 cantos opostos do campo.")}
    private fun setEditing(value:Boolean){
        detectTrace.add("setEditing($value) | "+traceState())
        editing=value
        params.flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or (if(value) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        wm.updateViewLayout(board,params)
        modeButton.text=if(value)"Jogar" else "Editar"
        if(!value)status.text="Modo jogo: controles manuais."
    }
    private fun changed(){
        generation++
        aimedRoute=null;visualAim=null;aimDetected=false;routes=emptyList();prediction=null;board.invalidate()
        if(balls.none{it.id==0} || busy || angleSource=="não confirmado")return
        val token=generation;val snapshot=balls;val a=angle;val p=power;val s=spin
        executor.execute {
            val start=SystemClock.elapsedRealtime();val result=PoolPhysics.predict(snapshot,a,p,s);val elapsed=SystemClock.elapsedRealtime()-start
            handler.post{if(!stopped && token==generation){physicsMs=elapsed;prediction=result;board.invalidate()}}
        }
    }
    private fun showRoute(){
        val route=routes.getOrNull(routeIndex)?:return
        angle=route.shot.angle;power=route.shot.power;angleSource="modelo"
        status.text="Rota ${routeIndex+1}/${routes.size} | corte ${route.cutAngle.roundToInt()}° | "+(group?.name?:"Grupo incerto")
        board.invalidate()
    }
    private fun autoAim(){
        if(busy||scanning||balls.none{it.id==0}||balls.size<2){status.text="Sem rota: confirme as bolas.";return}
        busy=true;aimedRoute=null;visualAim=null;aimDetected=false;routes=emptyList();prediction=null;angleSource="não confirmado";board.invalidate()
        status.text="Calculando rota…"
        val snapshot=balls;val effect=spin;val token=++generation
        val allowed=if(kinds.keys.none{it!=0})null else kinds.filterValues{if(group==null)it==BallKind.SOLID||it==BallKind.STRIPE else it==group}.keys
        executor.execute {
            val start=SystemClock.elapsedRealtime()
            val result=runCatching{RoutePlanner.calculateFullRoute(snapshot,effect,allowed)}.getOrDefault(emptyList())
            val elapsed=SystemClock.elapsedRealtime()-start
            handler.post{
                if(stopped)return@post
                busy=false
                if(token!=generation)return@post
                physicsMs=elapsed;routes=result;routeIndex=0
                if(routes.isEmpty()){status.text="Sem rota | "+(group?.name?:"Grupo incerto");board.invalidate()}else showRoute()
            }
        }
    }
    private fun drawingMask():OverlayPixelFilter.Mask?{
        if(!drawingReady||editing||!::board.isInitialized)return null
        val m=android.util.DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        if(m.widthPixels<=0||m.heightPixels<=0)return null
        val scale=min(1.0,960.0/max(m.widthPixels,m.heightPixels))
        val w=(m.widthPixels*scale).roundToInt();val h=(m.heightPixels*scale).roundToInt()
        val bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        return try{
            val canvas=Canvas(bmp);canvas.scale(w.toFloat()/m.widthPixels,h.toFloat()/m.heightPixels)
            val loc=IntArray(2);board.getLocationOnScreen(loc);canvas.translate(loc[0].toFloat(),loc[1].toFloat())
            board.draw(canvas)
            val pixels=IntArray(w*h);bmp.getPixels(pixels,0,w,0,0,w,h)
            OverlayPixelFilter.fromAlpha(w,h,pixels)
        }finally{bmp.recycle()}
    }
    private fun scan(){
        val session=capture?:run{detectTrace.add("scan recusado: captura indisponível");status.text="Ative visão automática no aplicativo.";return}
        if(scanning || busy){detectTrace.add("scan recusado | "+traceState());return}
        scanning=true
        lastReport=null
        scanCount++
        detectTrace.add("scan.inicio | "+traceState())
        detectTrace.add("detect.precondicao: modo=$mode calibracao=${session.calibrationState()} early_return=false (modo e calibração não bloqueiam TableVision)")
        val mask=runCatching{drawingMask()}.onFailure{detectTrace.add("overlay.mask_error "+it.javaClass.simpleName+": "+it.message)}.getOrNull()
        detectTrace.add("overlay.mask desenho_ativo=$drawingReady pixels_mascara=${mask?.covered?.count{it}?:0}")
        detectTrace.add("scan: limpa rotas e previsão (comportamento existente)")
        generation++;aimedRoute=null;visualAim=null;aimDetected=false;routes=emptyList();prediction=null;angleSource="não confirmado"
        setEditing(false)
        detectTrace.add("scan.overlay_estado antes | "+overlayState())
        session.scan(mask=mask){result,w,h->handler.post{
            if(stopped)return@post
            scanning=false
            detectTrace.add("scan.overlay_estado depois | "+overlayState())
            completedScans++
            updateDrawingGate(result!=null&&w>0&&h>0&&result.balls.size>=5)
            detectTrace.add("scan.callback UI frame=${w}x${h} mesa=${result!=null} | "+traceState())
            if(result==null || w<=0 || h<=0){
                whiteSource=session.whiteState.source;whiteMissed=session.whiteState.missed;lastScanSummary="Análise sem resultado; frame ${w}x${h}";lastVision=null;prediction=null;board.invalidate();status.text=if(session.lastDiagnostic.contains("excecao="))"Erro interno; copie o diagnóstico." else "Sem resultado; copie o diagnóstico.";return@post
            }
            val metrics=android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(metrics)
            val loc=IntArray(2);board.getLocationOnScreen(loc)
            fun x(p:Int)=p.toFloat()/w*metrics.widthPixels-loc[0]
            fun y(p:Int)=p.toFloat()/h*metrics.heightPixels-loc[1]
            table=RectF(x(result.left),y(result.top),x(result.right),y(result.bottom));tableDisplayKey=displayKey();first=null;mode="cue"
            validScans++
            val white=result.balls.filter{it.kind==BallKind.WHITE}
            whiteSource=result.whiteSource;whiteMissed=result.whiteMissed
            detectTrace.add("scan.mesa_aplicada bolas=${result.balls.size} white=${white.size} | branca_fonte=$whiteSource branca_ausente_frames=$whiteMissed | "+traceState())
            lastScanSummary="Frame ${w}x${h} | mesa=${result.right-result.left}x${result.bottom-result.top} | candidatos=${result.balls.size} | "+BallKind.values().joinToString { k->"$k=${result.balls.count{it.kind==k}}" }+" | "+result.diagnostics
            if(white.size!=1){
                val candidates=result.balls.take(15)
                balls=candidates.mapIndexed{i,b->Ball(i+1,PoolPhysics.clamp(Vec(b.x*PoolPhysics.WIDTH,b.y*PoolPhysics.HEIGHT)))}
                kinds=candidates.mapIndexed{i,b->i+1 to b.kind}.toMap()
                lastVision=null;prediction=null;board.invalidate()
                status.text="Estabilizando tipos | branca: ${white.size} | ${result.balls.size} objetos"
                return@post
            }
            mode="aim"
            detectTrace.add("scan: modo aim aplicado")
            val ordered=white+result.balls.filter{it.kind!=BallKind.WHITE}
            balls=ordered.mapIndexed{i,b->Ball(i,PoolPhysics.clamp(Vec(b.x*PoolPhysics.WIDTH,b.y*PoolPhysics.HEIGHT)))}
            kinds=ordered.mapIndexed{i,b->i to b.kind}.toMap()
            lastVision=balls
            val start=System.nanoTime()
            val observed=result.aimAngle
            visualAim=result.visualAim
            aimDetected=observed!=null&&visualAim!=null&&whiteSource!="retida"
            val found=visualAim
            val id=found?.target
            val contact=found?.contact
            val target=balls.firstOrNull{it.id==id}
            // Stage A: geometry only. Blocker evaluation remains deferred to Stage B.
            aimedRoute=if(aimDetected&&observed!=null&&target!=null&&contact!=null&&found!=null)AimedRoute(balls.first().p,AimHit(target,contact),found.routes.firstOrNull(),observed,viable=found.routes.isNotEmpty())else null
            aimMs=result.aimMillis+(System.nanoTime()-start)/1_000_000.0
            val route=aimedRoute
            angleSource=if(aimDetected)"guia visual / alvo" else "não confirmado"
            if(observed!=null)angle=observed
            status.text=when{
                !aimDetected->"aim_not_detected"
                route==null->"Mira sem alvo"
                route.pocket==null->"Alvo ${route.hit.target.id} | sem_cacapa"
                else->"Alvo ${route.hit.target.id} | corte ${route.pocket.cut.roundToInt()}° | rotas ${found?.routes?.size?:0}"
            }
            status.setTextColor(Color.WHITE)
            detectTrace.add("aim.resultado aim_detected=$aimDetected target=${id?:"none"} rotas=${found?.routes?.size?:0} tempo_aim="+String.format(java.util.Locale.ROOT,"%.2f",aimMs)+"ms")
            board.invalidate()
        }}
    }
    private fun tap(p:PointF){
        if(!editing || busy || scanning)return
        if(mode=="calibrate"){
            val f=first
            if(f==null){first=p;status.text="Marque o canto oposto.";board.invalidate();return}
            val rect=RectF(min(f.x,p.x),min(f.y,p.y),max(f.x,p.x),max(f.y,p.y))
            if(rect.width()<dp(100) || rect.height()<dp(50)){first=null;status.text="Área pequena. Marque novamente.";board.invalidate();return}
            table=rect;tableDisplayKey=displayKey();first=null;changed();setMode("cue","Marque o centro da bola branca.");return
        }
        val t=table?:run{resetTable();return}
        if(!t.contains(p.x,p.y))return
        val pos=PoolPhysics.clamp(Vec((p.x-t.left)/t.width().toDouble()*PoolPhysics.WIDTH,(p.y-t.top)/t.height().toDouble()*PoolPhysics.HEIGHT))
        when(mode){
            "cue"->{balls=listOf(Ball(0,pos))+balls.filter{it.id!=0 && (it.p-pos).length()>=2*PoolPhysics.R};kinds=kinds.filterKeys{id->balls.any{it.id==id}}+(0 to BallKind.WHITE);whiteSource="manual";whiteMissed=0;setMode("balls","Marque as bolas-alvo; depois Mirar ou Auto.")}
            "balls"->{if(balls.size<16 && balls.none{(it.p-pos).length()<2*PoolPhysics.R}){val id=(1..15).firstOrNull{i->balls.none{it.id==i}}?:return;balls=balls+Ball(id,pos)}}
            "aim"->{val cue=balls.firstOrNull{it.id==0}?:return;val d=pos-cue.p;if(d.length()>1){angle=Math.toDegrees(atan2(d.y,d.x));angleSource="manual"};values()}
        }
        changed()
    }
    private inner class Guide:View(this@AimOverlayService){
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onTouchEvent(event:MotionEvent):Boolean{
            if(event.actionMasked==MotionEvent.ACTION_UP){tap(PointF(event.x,event.y));performClick()}
            return editing
        }
        override fun performClick():Boolean{super.performClick();return true}
        override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
            super.onSizeChanged(w,h,oldw,oldh)
            if(oldw>0 && oldh>0 && (w!=oldw || h!=oldh) && ::modeButton.isInitialized){detectTrace.add("board.onSizeChanged ${oldw}x${oldh}->${w}x${h}");handler.post{if(!stopped&&!scanning&&tableDisplayKey!=null&&tableDisplayKey!=displayKey()){detectTrace.add("board: reset por displayKey diferente anterior=$tableDisplayKey atual="+displayKey());resetTable("Mudança real de resolução/orientação")}}}
        }
        override fun onDraw(c:Canvas){
            val started=SystemClock.elapsedRealtimeNanos()
            try {
            super.onDraw(c)
            if(!editing&&!drawingReady)return
            paint.pathEffect=null;paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(2).toFloat();paint.color=Color.CYAN
            first?.let{c.drawCircle(it.x,it.y,dp(6).toFloat(),paint)}
            val t=table?:return
            fun x(p:Vec)=t.left+(p.x/PoolPhysics.WIDTH*t.width()).toFloat()
            fun y(p:Vec)=t.top+(p.y/PoolPhysics.HEIGHT*t.height()).toFloat()
            if(editing)c.drawRect(t,paint)
            aimedRoute?.let{route->
                fun line(a:Vec,b:Vec,color:Int){paint.color=color;paint.strokeWidth=dp(2).toFloat();paint.style=Paint.Style.STROKE;paint.pathEffect=DashPathEffect(floatArrayOf(dp(6).toFloat(),dp(4).toFloat()),0f);c.drawLine(x(a),y(a),x(b),y(b),paint)}
                line(visualAim?.origin?:route.cue,route.hit.contact,Color.WHITE)
                paint.pathEffect=null;paint.color=0xFF4ADE80.toInt();paint.strokeWidth=dp(3).toFloat()
                c.drawCircle(x(route.hit.target.p),y(route.hit.target.p),(PoolPhysics.R/PoolPhysics.WIDTH*t.width()).toFloat(),paint)
                route.pocket?.let{p->val pocket=PoolPhysics.pockets[p.id];paint.color=Color.WHITE;paint.pathEffect=DashPathEffect(floatArrayOf(dp(4).toFloat(),dp(3).toFloat()),0f);c.drawCircle(x(p.ghost),y(p.ghost),(PoolPhysics.R/PoolPhysics.WIDTH*t.width()).toFloat(),paint);line(p.ghost,pocket,Color.YELLOW);line(route.hit.target.p,pocket,0xFF4ADE80.toInt())}
                route.blockers.forEach{block->line(block.from,block.ball.p,Color.RED);paint.pathEffect=null;paint.color=Color.RED;paint.strokeWidth=dp(3).toFloat();c.drawCircle(x(block.ball.p),y(block.ball.p),(PoolPhysics.R/PoolPhysics.WIDTH*t.width()).toFloat(),paint)}
                if(route.bank.size==3){paint.color=Color.YELLOW;paint.pathEffect=null;paint.strokeWidth=dp(3).toFloat();for(i in 0 until route.bank.lastIndex)c.drawLine(x(route.bank[i]),y(route.bank[i]),x(route.bank[i+1]),y(route.bank[i+1]),paint)}
                route.alternative?.let{p->paint.color=0xFF4ADE80.toInt();paint.pathEffect=null;paint.strokeWidth=dp(3).toFloat();val pocket=PoolPhysics.pockets[p.id];c.drawLine(x(route.hit.target.p),y(route.hit.target.p),x(pocket),y(pocket),paint)}
                paint.strokeWidth=dp(2).toFloat();paint.pathEffect=null
            }
            routes.getOrNull(routeIndex)?.let{route->
                fun drawTrack(points:List<Vec>,color:Int){if(points.size<2)return;paint.color=color;paint.style=Paint.Style.STROKE;paint.pathEffect=DashPathEffect(floatArrayOf(dp(6).toFloat(),dp(4).toFloat()),0f);val path=Path();points.forEachIndexed{i,p->if(i==0)path.moveTo(x(p),y(p))else path.lineTo(x(p),y(p))};c.drawPath(path,paint)}
                drawTrack(route.approach,Color.WHITE);drawTrack(listOf(route.ghost,route.target),Color.YELLOW);drawTrack(route.targetPath,0xFF4ADE80.toInt());paint.pathEffect=null;paint.color=Color.WHITE;paint.style=Paint.Style.STROKE;c.drawCircle(x(route.ghost),y(route.ghost),(PoolPhysics.R/PoolPhysics.WIDTH*t.width()).toFloat(),paint);paint.style=Paint.Style.FILL;paint.textSize=dp(11).toFloat();c.drawText(route.cutAngle.roundToInt().toString()+"°",x(route.ghost)+dp(10),y(route.ghost)-dp(10),paint);paint.style=Paint.Style.STROKE
            }
            prediction?.tracks?.forEach{(id,track)->
                paint.color=if(id==0)Color.WHITE else Color.YELLOW
                paint.pathEffect=DashPathEffect(floatArrayOf(dp(6).toFloat(),dp(4).toFloat()),0f)
                val path=Path()
                track.forEachIndexed{i,p->if(i==0)path.moveTo(x(p),y(p))else path.lineTo(x(p),y(p))}
                c.drawPath(path,paint)
            }
            paint.pathEffect=null
            if(editing)balls.forEach{b->
                paint.color=if(b.id==0)Color.WHITE else Color.YELLOW
                c.drawCircle(x(b.p),y(b.p),(PoolPhysics.R/PoolPhysics.WIDTH*t.width()).toFloat(),paint)
            }
            }finally{renderMs=(SystemClock.elapsedRealtimeNanos()-started)/1_000_000.0}
        }
    }
    override fun onDestroy(){
        detectTrace.add("service.onDestroy | "+traceState())
        stopped=true;generation++;continuous=false;capture?.close();executor.shutdownNow();handler.removeCallbacksAndMessages(null)
        if(::panel.isInitialized)runCatching{wm.removeView(panel)}
        if(::board.isInitialized)runCatching{wm.removeView(board)}
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
