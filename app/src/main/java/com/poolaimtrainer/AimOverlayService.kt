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
    private var tableDisplayKey:String?=null
    private var resetReason="Inicialização"
    private fun displayKey():String {
        val m=android.util.DisplayMetrics()
        @Suppress("DEPRECATION") val d=wm.defaultDisplay
        @Suppress("DEPRECATION") d.getRealMetrics(m)
        @Suppress("DEPRECATION") val rotation=d.rotation
        return "${m.widthPixels}x${m.heightPixels}/$rotation"
    }
    private fun diagnostic():String=buildString{
        appendLine("Pool Aim Pro 1.3.5 — Diagnóstico")
        appendLine("Pacote: "+packageName)
        appendLine("Android: "+Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT)
        appendLine("Dispositivo: "+Build.MODEL)
        appendLine("Captura ativa: "+(capture!=null))
        appendLine("Sobreposição autorizada: "+Settings.canDrawOverlays(this@AimOverlayService))
        appendLine("Análises: "+scanCount)
        appendLine("Última análise: "+lastScanSummary)
        appendLine("Pipeline: "+(capture?.lastDiagnostic?:"captura indisponível"))
        appendLine("Estado: "+status.text)
        appendLine("Mesa: "+(table!=null))
        appendLine("Última reinicialização: "+resetReason)
        appendLine("Tela atual: "+displayKey()+" | calibração: "+(tableDisplayKey?:"ausente"))
        appendLine("Bolas armazenadas: "+balls.size)
        appendLine("Branca confirmada: "+balls.any{it.id==0})
        appendLine("Modo: "+mode)
        appendLine("Origem do ângulo: "+angleSource)
        appendLine("Ângulo do modelo: "+if(angleSource=="não confirmado")"N/D" else String.format(java.util.Locale.ROOT,"%.2f",angle))
    }.trimEnd()
    private val repeatScan=object:Runnable {
        override fun run(){if(continuous && !stopped){if(!scanning && !busy)scan();handler.postDelayed(this,3000)}}
    }
    override fun onBind(intent:Intent?) = null
    override fun onStartCommand(intent:Intent?, flags:Int,startId:Int):Int {
        if(intent?.action=="STOP"){stopSelf();return START_NOT_STICKY}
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
                capture=runCatching{ScreenCapture(this,intent!!.getIntExtra("code",-1),data){handler.post{if(!stopped){continuous=false;capture=null;if(::status.isInitialized)status.text="Captura encerrada pelo Android."}}}}.getOrNull()
            }
        }
        if(existing){status.text=if(capture!=null)"Visão pronta. Toque em Detectar." else "Captura indisponível.";return START_NOT_STICKY}
        wm=getSystemService(WINDOW_SERVICE) as WindowManager
        board=Guide()
        params=WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply{alpha=0.65f;gravity=Gravity.TOP or Gravity.START}
        try {
            wm.addView(board,params)
            createPanel()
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
        val title=TextView(this).apply{text="POOL AIM PRO  •  1.3.5";textSize=14f;setTextColor(0xFF86EFAC.toInt());setPadding(dp(4),dp(2),dp(4),dp(6))}
        panel.addView(title);panel.addView(status)
        val row=LinearLayout(this)
        val extra=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;visibility=View.GONE}
        modeButton=button("Jogar"){setEditing(!editing)}
        row.addView(modeButton)
        row.addView(button("Detectar"){scan()})
        row.addView(button("Menu"){extra.visibility=if(extra.visibility==View.VISIBLE) View.GONE else View.VISIBLE})
        row.addView(button("Fechar"){stopSelf()})
        panel.addView(row)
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
        panel.addView(diagRow)
        panel.addView(reportView,LinearLayout.LayoutParams(dp(220),dp(92)))
        fun addRow(vararg buttons:Button){val r=LinearLayout(this);buttons.forEach{r.addView(it)};extra.addView(r)}
        addRow(button("Visão contínua"){
            continuous=!continuous;handler.removeCallbacks(repeatScan)
            if(continuous && capture!=null){lastVision=null;handler.post(repeatScan)}else{continuous=false;status.text="Visão contínua desativada."}
        },button("Grupo"){
            group=when(group){null->BallKind.SOLID;BallKind.SOLID->BallKind.STRIPE;else->null}
            status.text="Seu grupo: "+(group?.name?:"não definido")
        })
        addRow(button("Mesa"){resetTable()},button("Branca"){setMode("cue","Toque no centro da bola branca.")},button("Bolas"){setMode("balls","Toque nas bolas-alvo, uma por vez.")})
        addRow(button("Mirar"){setMode("aim","Toque na direção da tacada.")},button("Auto"){autoAim()},button("Limpar"){balls=emptyList();changed();setMode("cue","Marque a branca novamente.")})
        addRow(button("Desfazer"){balls=balls.dropLast(1);changed()},button("Força −"){power=(power-0.1).coerceAtLeast(0.1);changed();values()},button("Força +"){power=(power+0.1).coerceAtMost(1.0);changed();values()})
        addRow(button("Efeito −"){spin=(spin-0.25).coerceAtLeast(-1.0);changed();values()},button("Efeito +"){spin=(spin+0.25).coerceAtMost(1.0);changed();values()},button("Zero"){spin=0.0;changed();values()})
        panel.addView(extra)
        val p=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.START;x=dp(8);y=dp(8)}
        wm.addView(panel,p)
        title.setOnTouchListener(object:View.OnTouchListener{
            var sx=0f;var sy=0f;var ox=0;var oy=0
            override fun onTouch(v:View,e:MotionEvent):Boolean{
                when(e.actionMasked){
                    MotionEvent.ACTION_DOWN->{sx=e.rawX;sy=e.rawY;ox=p.x;oy=p.y}
                    MotionEvent.ACTION_MOVE->{p.x=(ox+e.rawX-sx).toInt().coerceAtLeast(0);p.y=(oy+e.rawY-sy).toInt().coerceAtLeast(0);wm.updateViewLayout(panel,p)}
                }
                return true
            }
        })
    }
    private fun values(){status.text="Força "+(power*100).roundToInt()+"% | efeito "+(spin*100).roundToInt()+"%"}
    private fun setMode(next:String,hint:String){if(busy)return;mode=next;setEditing(true);status.text=hint}
    private fun resetTable(reason:String="Solicitação manual"){angleSource="não confirmado";resetReason=reason;tableDisplayKey=null;lastReport=null;first=null;table=null;balls=emptyList();kinds=emptyMap();lastVision=null;changed();setMode("calibrate","Marque os 2 cantos opostos do campo.")}
    private fun setEditing(value:Boolean){
        editing=value
        params.flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or (if(value) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        wm.updateViewLayout(board,params)
        modeButton.text=if(value)"Jogar" else "Editar"
        if(!value)status.text="Modo jogo: controles manuais."
    }
    private fun changed(){
        generation++
        prediction=null;board.invalidate()
        if(balls.none{it.id==0} || busy || angleSource=="não confirmado")return
        val token=generation;val snapshot=balls;val a=angle;val p=power;val s=spin
        executor.execute {
            val result=PoolPhysics.predict(snapshot,a,p,s)
            handler.post{if(!stopped && token==generation){prediction=result;board.invalidate()}}
        }
    }
    private fun autoAim(){
        if(busy || balls.none{it.id==0} || balls.size<2){status.text="Marque a branca e as bolas primeiro.";return}
        busy=true;status.text="Calculando…";val snapshot=balls;val s=spin;val token=++generation
        executor.execute {
            val allowed=if(group==null)null else kinds.filterValues{it==group}.keys
            val shot=runCatching{PoolPhysics.autoAim(snapshot,s,allowed)}.getOrNull()
            handler.post{
                if(stopped)return@post
                busy=false
                if(token!=generation){changed();return@post}
                if(shot==null)status.text="Nenhuma tacada direta encontrada."
                else{angle=shot.angle;angleSource="plano simulado";power=shot.power;status.text="Ângulo "+angle.roundToInt()+"° | força "+(power*100).roundToInt()+"%"}
                changed()
            }
        }
    }
    private fun scan(){
        val session=capture?:run{status.text="Ative visão automática no aplicativo.";return}
        if(scanning || busy)return
        scanning=true
        lastReport=null
        scanCount++
        generation++;prediction=null;angleSource="não confirmado"
        setEditing(false)
        board.visibility=View.INVISIBLE
        panel.visibility=View.INVISIBLE
        session.scan{result,w,h->handler.post{
            if(stopped)return@post
            scanning=false;board.visibility=View.VISIBLE;panel.visibility=View.VISIBLE
            if(result==null || w<=0 || h<=0){
                lastScanSummary="Análise sem resultado; frame ${w}x${h}";lastVision=null;prediction=null;board.invalidate();status.text=if(session.lastDiagnostic.contains("excecao="))"Erro interno; copie o diagnóstico." else "Sem resultado; copie o diagnóstico.";return@post
            }
            val metrics=android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(metrics)
            val loc=IntArray(2);board.getLocationOnScreen(loc)
            fun x(p:Int)=p.toFloat()/w*metrics.widthPixels-loc[0]
            fun y(p:Int)=p.toFloat()/h*metrics.heightPixels-loc[1]
            table=RectF(x(result.left),y(result.top),x(result.right),y(result.bottom));tableDisplayKey=displayKey();first=null;mode="cue"
            val white=result.balls.filter{it.kind==BallKind.WHITE}
            lastScanSummary="Frame ${w}x${h} | mesa=${result.right-result.left}x${result.bottom-result.top} | candidatos=${result.balls.size} | "+BallKind.values().joinToString { k->"$k=${result.balls.count{it.kind==k}}" }+" | "+result.diagnostics
            if(white.size!=1){
                continuous=false;handler.removeCallbacks(repeatScan)
                val candidates=result.balls.take(15)
                balls=candidates.mapIndexed{i,b->Ball(i+1,PoolPhysics.clamp(Vec(b.x*PoolPhysics.WIDTH,b.y*PoolPhysics.HEIGHT)))}
                kinds=candidates.mapIndexed{i,b->i+1 to b.kind}.toMap()
                lastVision=null;prediction=null;board.invalidate()
                status.text="Branca não confirmada (${white.size}); use Menu > Branca no treino."
                return@post
            }
            mode="aim"
            val ordered=white+result.balls.filter{it.kind!=BallKind.WHITE}
            balls=ordered.mapIndexed{i,b->Ball(i,PoolPhysics.clamp(Vec(b.x*PoolPhysics.WIDTH,b.y*PoolPhysics.HEIGHT)))}
            kinds=ordered.mapIndexed{i,b->i to b.kind}.toMap()
            val prev=lastVision;lastVision=balls
            val stable=prev!=null && prev.size==balls.size && balls.all{b->prev.any{(it.id==0)==(b.id==0) && (it.p-b.p).length()<5}}
            val solids=kinds.values.count{it==BallKind.SOLID};val stripes=kinds.values.count{it==BallKind.STRIPE}
            val guide=result.guideAngle
            val consistent=solids<=7&&stripes<=7&&kinds.values.count{it==BallKind.BLACK}<=1
            if(guide!=null){angle=guide;angleSource="guia visual"}
            val suffix=if(!consistent)" | tipos incertos" else if(guide==null)" | ângulo não confirmado" else " | guia visual"
            status.text="Detectadas: "+balls.size+suffix
            if(guide!=null&&(!continuous || stable))changed()else board.invalidate()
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
            "cue"->{balls=listOf(Ball(0,pos))+balls.filter{it.id!=0 && (it.p-pos).length()>=2*PoolPhysics.R};kinds=kinds.filterKeys{id->balls.any{it.id==id}}+(0 to BallKind.WHITE);setMode("balls","Marque as bolas-alvo; depois Mirar ou Auto.")}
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
            if(oldw>0 && oldh>0 && (w!=oldw || h!=oldh) && ::modeButton.isInitialized){handler.post{if(!stopped&&!scanning&&tableDisplayKey!=null&&tableDisplayKey!=displayKey())resetTable("Mudança real de resolução/orientação")}}
        }
        override fun onDraw(c:Canvas){
            super.onDraw(c)
            paint.pathEffect=null;paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(2).toFloat();paint.color=Color.CYAN
            first?.let{c.drawCircle(it.x,it.y,dp(6).toFloat(),paint)}
            val t=table?:return
            fun x(p:Vec)=t.left+(p.x/PoolPhysics.WIDTH*t.width()).toFloat()
            fun y(p:Vec)=t.top+(p.y/PoolPhysics.HEIGHT*t.height()).toFloat()
            if(editing)c.drawRect(t,paint)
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
        }
    }
    override fun onDestroy(){
        stopped=true;generation++;continuous=false;capture?.close();executor.shutdownNow();handler.removeCallbacksAndMessages(null)
        if(::panel.isInitialized)runCatching{wm.removeView(panel)}
        if(::board.isInitialized)runCatching{wm.removeView(board)}
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
