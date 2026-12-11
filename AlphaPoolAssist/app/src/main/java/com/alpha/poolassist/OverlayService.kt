package com.alpha.poolassist
import android.app.Service
import android.content.Intent
import android.graphics.*
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.*
import android.widget.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

class OverlayService:Service(){
    private lateinit var wm:WindowManager
    private var overlay:OverlayView?=null
    private var panel:LinearLayout?=null
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val handler=Handler(Looper.getMainLooper())
    private val tick=object:Runnable{override fun run(){overlay?.let{it.invalidate();handler.postDelayed(this,33)}}}
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(overlay!=null)return START_NOT_STICKY
        if(!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY}
        wm=getSystemService(WINDOW_SERVICE) as WindowManager
        try{
            val view=OverlayView();overlay=view
            val full=WindowManager.LayoutParams(-1,-1,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.START;alpha=.7f}
            wm.addView(view,full);createPanel();handler.post(tick)
            scope.launch{PoolState.frame.collect{view.snapshot=it}}
            scope.launch{PoolState.options.collect{view.options=it}}
        }catch(e:Exception){Diagnostics.error("Criar sobreposição",e);PoolState.status("Falha no overlay: ${e.javaClass.simpleName}");stopSelf()}
        return START_NOT_STICKY
    }
    private fun createPanel(){
        val p=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(12,8,12,8);setBackgroundColor(0xEE182A25.toInt())};panel=p
        val header=TextView(this).apply{text="ALPHA • arraste";textSize=15f;setTextColor(Color.WHITE);setPadding(12,16,12,16)};p.addView(header)
        val info=TextView(this).apply{text="Iniciando captura";textSize=10f;setTextColor(Color.WHITE);maxLines=2;maxWidth=(180*resources.displayMetrics.density).toInt();setPadding(6,2,6,4)}
        p.addView(info)
        scope.launch{PoolState.status.collect{info.text=it}}
        val menu=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;visibility=View.GONE}
        val open=Button(this).apply{text="Menu";textSize=12f}
        p.addView(open)
        val diagRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
        val diagText=TextView(this).apply{textSize=11f;setTextColor(Color.WHITE);setTextIsSelectable(false);setPadding(6,6,6,6)}
        val diagBox=ScrollView(this).apply{visibility=View.GONE;addView(diagText)}
        val menuBox=ScrollView(this).apply{visibility=View.GONE;addView(menu)}
        var cachedReport:String?=null
        fun compactButton(label:String,action:()->Unit)=Button(this).apply{text=label;textSize=11f;isAllCaps=false;minWidth=0;minimumWidth=0;setPadding(6,4,6,4);setOnClickListener{action()}}
        diagRow.addView(compactButton("Diagnóstico"){
            if(diagBox.visibility==View.VISIBLE){diagBox.visibility=View.GONE}else{
                cachedReport=Diagnostics.report(this@OverlayService);diagText.text=cachedReport
                menuBox.visibility=View.GONE;diagBox.visibility=View.VISIBLE
            }
        },LinearLayout.LayoutParams(0,-2,1f))
        diagRow.addView(compactButton("Copiar"){
            val report=cachedReport?:Diagnostics.report(this@OverlayService)
            Toast.makeText(this@OverlayService,if(Diagnostics.copy(this@OverlayService,report))"Diagnóstico copiado" else "Falha ao copiar; use a tela principal",Toast.LENGTH_SHORT).show()
        },LinearLayout.LayoutParams(0,-2,1f))
        p.addView(diagRow)
        val maxPanelHeight=(resources.displayMetrics.heightPixels*.44).toInt().coerceAtLeast(120)
        p.addView(diagBox,LinearLayout.LayoutParams(-1,maxPanelHeight))
        p.addView(menuBox,LinearLayout.LayoutParams(-1,maxPanelHeight))
        menu.visibility=View.VISIBLE
        open.setOnClickListener{diagBox.visibility=View.GONE;menuBox.visibility=if(menuBox.visibility==View.VISIBLE)View.GONE else View.VISIBLE}
        val dp=(48*resources.displayMetrics.density).roundToInt()
        val bubble=TextView(this).apply{text="A";gravity=Gravity.CENTER;textSize=18f;setTextColor(Color.WHITE);background=android.graphics.drawable.GradientDrawable().apply{shape=android.graphics.drawable.GradientDrawable.OVAL;setColor(0xff235b47.toInt())};visibility=View.GONE}
        p.addView(bubble,LinearLayout.LayoutParams(dp,dp))
        fun minimize(value:Boolean){p.setBackgroundColor(if(value)Color.TRANSPARENT else 0xEE182A25.toInt());header.visibility=if(value)View.GONE else View.VISIBLE;info.visibility=header.visibility;open.visibility=header.visibility;diagRow.visibility=header.visibility;diagBox.visibility=View.GONE;menuBox.visibility=View.GONE;bubble.visibility=if(value)View.VISIBLE else View.GONE;p.setPadding(if(value)0 else 12,if(value)0 else 8,if(value)0 else 12,if(value)0 else 8)}
        bubble.setOnClickListener{minimize(false)}
        menu.addView(Button(this).apply{text="Minimizar";setOnClickListener{minimize(true)}})
        menu.addView(Button(this).apply{text="Calibrar";setOnClickListener{minimize(true);PoolState.status("Calibração solicitada");handler.postDelayed({NativeBridge.nativeRequestCalibration()},350)}})
        menu.addView(Button(this).apply{text="Exportar Debug";setOnClickListener{PoolState.debugFrozen=true;if(!CalibrationStore.share(this@OverlayService))Toast.makeText(this@OverlayService,"Ative Debug e aguarde um frame",Toast.LENGTH_SHORT).show()}})
        p.addOnLayoutChangeListener{_,_,_,_,_,_,_,_,_->val xy=IntArray(2);p.getLocationOnScreen(xy);NativeBridge.nativeSetIgnoredRegion(xy[0],xy[1],p.width,p.height)}
        fun toggle(label:String,initial:Boolean,change:(Boolean)->Unit){menu.addView(CheckBox(this).apply{text=label;setTextColor(Color.WHITE);isChecked=initial;setOnCheckedChangeListener{_,checked->change(checked)}})}
        val o=PoolState.options.value
        toggle("Aim Line",o.aim){v->PoolState.config{it.copy(aim=v)}}
        toggle("Ricochet",o.ricochet){v->PoolState.config{it.copy(ricochet=v)}}
        toggle("Ball Rank",o.rank){v->PoolState.config{it.copy(rank=v)}}
        toggle("Ghost Ball",o.ghost){v->PoolState.config{it.copy(ghost=v)}}
        toggle("Confiança",o.confidence){v->PoolState.config{it.copy(confidence=v)}}
        toggle("Debug",o.debug){v->PoolState.debugFrozen=false;PoolState.config{it.copy(debug=v)}}
        toggle("Mostrar desenho",o.drawing){v->PoolState.config{it.copy(drawing=v)}}
        menu.addView(Button(this).apply{text="Capturar debug limpo";setOnClickListener{PoolState.debugFrozen=false;PoolState.config{it.copy(drawing=false,debug=true)};minimize(true);PoolState.status("Captura limpa: abra o menu para exportar")}})
        menu.addView(SeekBar(this).apply{max=7;progress=(o.lineWidth-1).toInt();setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onStartTrackingTouch(s:SeekBar){};override fun onStopTrackingTouch(s:SeekBar){};override fun onProgressChanged(s:SeekBar,p:Int,fromUser:Boolean){PoolState.config{it.copy(lineWidth=p+1f)}}})})
        menu.addView(Button(this).apply{text="Alternar cores";setOnClickListener{PoolState.config{if(it.aimColor==Color.WHITE)it.copy(aimColor=Color.CYAN,targetColor=Color.MAGENTA,contactColor=Color.WHITE,bounceColor=Color.YELLOW)else it.copy(aimColor=Color.WHITE,targetColor=Color.GREEN,contactColor=Color.YELLOW,bounceColor=Color.CYAN)}}})
        menu.addView(Button(this).apply{text="Stop";setOnClickListener{stopService(Intent(this@OverlayService,VisionService::class.java));stopSelf()}})
        val params=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.START;x=24;y=80}
        wm.addView(p,params)
        val drag=object:View.OnTouchListener{
            var sx=0f;var sy=0f;var ox=0;var oy=0;var moved=false
            override fun onTouch(v:View,e:MotionEvent):Boolean{
                when(e.actionMasked){MotionEvent.ACTION_DOWN->{sx=e.rawX;sy=e.rawY;ox=params.x;oy=params.y;moved=false};MotionEvent.ACTION_MOVE->{if(abs(e.rawX-sx)+abs(e.rawY-sy)>8)moved=true;if(!moved)return true;val m=DisplayMetrics();@Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m);params.x=(ox+e.rawX-sx).toInt().coerceIn(0,max(0,m.widthPixels-p.width));params.y=(oy+e.rawY-sy).toInt().coerceIn(0,max(0,m.heightPixels-header.height));runCatching{wm.updateViewLayout(p,params)};p.post{val xy=IntArray(2);p.getLocationOnScreen(xy);NativeBridge.nativeSetIgnoredRegion(xy[0],xy[1],p.width,p.height)}};MotionEvent.ACTION_UP->if(!moved)v.performClick()}
                return true
            }
        }
        header.setOnTouchListener(drag);bubble.setOnTouchListener(drag)
    }
    private inner class OverlayView:View(this@OverlayService){
        var snapshot:Snapshot?=null
        var options=Options()
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            if(!options.drawing)return
            val f=snapshot?:return
            val s=f.scene
            val fw=s.optInt("w");val fh=s.optInt("h")
            if(!s.optBoolean("valid")||fw<=0||fh<=0)return
            val m=DisplayMetrics();@Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            if(abs(fw.toDouble()/fh-m.widthPixels.toDouble()/m.heightPixels)>.03)return
            val matrix=s.optJSONObject("table")?.optJSONArray("inverse")?:return
            if(matrix.length()!=9)return
            val h=DoubleArray(9){matrix.optDouble(it,Double.NaN)}
            if(h.any{!it.isFinite()})return
            val offset=IntArray(2);getLocationOnScreen(offset)
            val sx=m.widthPixels.toDouble()/fw;val sy=m.heightPixels.toDouble()/fh
            fun transform(x:Double,y:Double):PointF?{
                val z=h[6]*x+h[7]*y+h[8]
                if(abs(z)<1e-9)return null
                val xx=(h[0]*x+h[1]*y+h[2])/z*sx-offset[0]
                val yy=(h[3]*x+h[4]*y+h[5])/z*sy-offset[1]
                return if(xx.isFinite()&&yy.isFinite())PointF(xx.toFloat(),yy.toFloat())else null
            }
            fun point(o:JSONObject?)=o?.let{transform(it.optDouble("x"),it.optDouble("y"))}
            fun trace(a:JSONArray?,col:Int,start:Int=0){
                if(a==null||a.length()<=start+1)return
                val path=Path();var begun=false
                for(i in start until a.length()){
                    val v=a.optJSONArray(i)?:continue
                    val p=transform(v.optDouble(0),v.optDouble(1))?:continue
                    if(!begun){path.moveTo(p.x,p.y);begun=true}else path.lineTo(p.x,p.y)
                }
                paint.color=col;paint.style=Paint.Style.STROKE;paint.strokeWidth=options.lineWidth
                paint.pathEffect=DashPathEffect(floatArrayOf(9f,6f),0f)
                canvas.drawPath(path,paint);paint.pathEffect=null
            }
            fun line(a:JSONObject?,b:JSONObject?,col:Int){
                val p=point(a)?:return;val q=point(b)?:return
                paint.color=col;paint.style=Paint.Style.STROKE;paint.strokeWidth=options.lineWidth
                paint.pathEffect=DashPathEffect(floatArrayOf(9f,6f),0f);canvas.drawLine(p.x,p.y,q.x,q.y,paint);paint.pathEffect=null
            }
            // Project the entire circumference rather than scaling a radius across a projective transform.
            fun circle(x:Double,y:Double,r:Double,col:Int){
                if(!r.isFinite()||r<=0)return
                val path=Path()
                for(i in 0..48){val a=i*2*PI/48;val p=transform(x+r*cos(a),y+r*sin(a))?:return;if(i==0)path.moveTo(p.x,p.y)else path.lineTo(p.x,p.y)}
                path.close();paint.style=Paint.Style.STROKE;paint.strokeWidth=options.lineWidth;paint.color=col;canvas.drawPath(path,paint)
            }
            val balls=s.optJSONArray("balls")?:return
            val entries=(0 until balls.length()).mapNotNull{balls.optJSONObject(it)}
            val ranks=mutableMapOf<Int,Int>()
            val visiblePlans=(0 until f.plan.length()).mapNotNull{f.plan.optJSONObject(it)}.filter{options.ricochet||!it.optBoolean("bank")}
            visiblePlans.forEachIndexed{i,q->ranks[q.optInt("target_id")]=i+1}
            if(options.rank||options.confidence){entries.forEach{b->
                val x=b.optDouble("x");val y=b.optDouble("y");val p=transform(x,y)?:return@forEach
                val col=when(b.optString("type")){"CUE"->Color.WHITE;"EIGHT"->Color.LTGRAY;"SOLID"->Color.YELLOW;"STRIPE"->Color.CYAN;else->Color.GRAY}
                circle(x,y,b.optDouble("r"),col)
                val id=b.optInt("id");val label=buildString{append(id);if(options.rank)ranks[id]?.let{append(" #").append(it)};if(options.confidence)append(" ").append((b.optDouble("conf",0.0)*100).roundToInt()).append("%")}
                paint.style=Paint.Style.FILL;paint.color=col;paint.textSize=13f*resources.displayMetrics.scaledDensity;paint.setShadowLayer(3f,1f,1f,Color.BLACK);canvas.drawText(label,p.x+10,p.y-10,paint);paint.clearShadowLayer()
            }}
            if(options.debug){
                val corners=s.optJSONObject("table")?.optJSONArray("corners")
                if(corners!=null&&corners.length()==4){
                    val p=Path();for(i in 0..3){val c=corners.optJSONArray(i)?:continue;val x=(c.optDouble(0)*sx-offset[0]).toFloat();val y=(c.optDouble(1)*sy-offset[1]).toFloat();if(i==0)p.moveTo(x,y)else p.lineTo(x,y)};p.close();paint.color=Color.GREEN;paint.style=Paint.Style.STROKE;paint.strokeWidth=3f;canvas.drawPath(p,paint)
                }
                entries.forEach{b->val p=transform(b.optDouble("x"),b.optDouble("y"))?:return@forEach;paint.style=Paint.Style.FILL;paint.color=Color.GREEN;canvas.drawCircle(p.x,p.y,4f,paint)}
                val rejected=s.optJSONArray("rejected");if(rejected!=null)for(i in 0 until rejected.length()){val q=rejected.optJSONArray(i)?:continue;val p=transform(q.optDouble(0),q.optDouble(1))?:continue;paint.style=Paint.Style.FILL;paint.color=Color.RED;canvas.drawCircle(p.x,p.y,4f,paint)}
            }
            val best=visiblePlans.firstOrNull()?:return
            val ghost=best.optJSONObject("ghost");val target=best.optJSONObject("target")
            val route=best.optJSONArray("approach_path")
            if(options.aim){trace(route,options.aimColor);line(ghost,target,options.contactColor);trace(best.optJSONArray("target_path"),options.targetColor)}
            if(options.ricochet){if(best.optBoolean("bank"))trace(route,options.bounceColor);trace(best.optJSONArray("cue_path"),options.bounceColor,max(0,(route?.length()?:1)-1))}
            if(options.ghost&&ghost!=null){val r=entries.singleOrNull{it.optString("type")=="CUE"}?.optDouble("r")?:return;circle(ghost.optDouble("x"),ghost.optDouble("y"),r,options.aimColor)}
        }
    }
    override fun onDestroy(){NativeBridge.nativeSetIgnoredRegion(0,0,0,0);handler.removeCallbacks(tick);scope.cancel();overlay?.let{runCatching{wm.removeView(it)}};panel?.let{runCatching{wm.removeView(it)}};overlay=null;panel=null;super.onDestroy()}
}
