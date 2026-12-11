package com.alpha.poolassist
import android.app.Application
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.ByteBuffer
import org.json.JSONObject
import org.json.JSONArray

object NativeBridge {
    external fun nativeInit()
    external fun nativeSetCalibration(json:String):Boolean
    external fun nativeGetCalibration():String
    external fun nativeSetVisionParam(key:String,value:Float):Boolean
    external fun nativeRequestCalibration()
    external fun nativeRequestDebug()
    external fun nativeSetIgnoredRegion(x:Int,y:Int,w:Int,h:Int)
    external fun nativeGetDebugImage(index:Int):ByteArray?
    external fun nativeGetMaskPreview():ByteArray?
    external fun nativeSetGroup(group: Int)
    external fun nativeProcessFrame(rgba: ByteBuffer, w: Int, h: Int, stride: Int): String
    external fun nativePlanShot(): String
    external fun nativeRenderOverlay(): String
}
data class Options(val aim:Boolean=true,val ricochet:Boolean=true,val rank:Boolean=true,val ghost:Boolean=true,val group:Int=0,val confidence:Boolean=false,val debug:Boolean=false,val drawing:Boolean=true,val lineWidth:Float=3f,val aimColor:Int=android.graphics.Color.WHITE,val targetColor:Int=android.graphics.Color.GREEN,val contactColor:Int=android.graphics.Color.YELLOW,val bounceColor:Int=android.graphics.Color.CYAN)
data class Snapshot(val scene:JSONObject,val plan:JSONArray)
object PoolState {
    @Volatile var configurationVisible=false
    @Volatile var debugFrozen=false
    private val _options=MutableStateFlow(Options())
    val options=_options.asStateFlow()
    private val _frame=MutableStateFlow<Snapshot?>(null)
    val frame=_frame.asStateFlow()
    private val _status=MutableStateFlow("Parado")
    val status=_status.asStateFlow()
    fun config(change:(Options)->Options){_options.update(change)}
    fun publish(frame:Snapshot?){_frame.value=frame}
    fun status(value:String){_status.value=value}
}
class PoolAssistApp:Application(){
    override fun onCreate(){super.onCreate();System.loadLibrary("poolassist");NativeBridge.nativeInit();CalibrationStore.load(this)}
}
