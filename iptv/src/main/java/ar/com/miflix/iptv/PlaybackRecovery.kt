@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package ar.com.miflix.iptv

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.datasource.HttpDataSource
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.io.IOException

internal fun httpFailure(e:Throwable)=generateSequence(e) {it.cause}.take(12).filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
internal fun resourceName(type:Int)=when(type) {C.DATA_TYPE_MANIFEST->"Manifiesto";C.DATA_TYPE_MEDIA,C.DATA_TYPE_MEDIA_PROGRESSIVE_LIVE->"Segmento/recurso multimedia";C.DATA_TYPE_DRM->"Clave/recurso";else->"Otro recurso"}

/** One retry owner: Media3 Loader. No app-level HTTP retry timer or variant fallback. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class IptvLoadPolicy(private val now:()->Long=System::currentTimeMillis,private val event:(String)->Unit={}):DefaultLoadErrorHandlingPolicy(3) {
    private val retrying=java.util.concurrent.ConcurrentHashMap<Long,Boolean>()
    fun completed(task:Long) {if(retrying.remove(task)!=null) event("Reintento ejecutado: carga completada")}
    fun cancelled(task:Long) {retrying.remove(task)}
    override fun getFallbackSelectionFor(options:LoadErrorHandlingPolicy.FallbackOptions,info:LoadErrorHandlingPolicy.LoadErrorInfo):LoadErrorHandlingPolicy.FallbackSelection?=null
    override fun getRetryDelayMsFor(info:LoadErrorHandlingPolicy.LoadErrorInfo):Long {
        if(retrying.remove(info.loadEventInfo.loadTaskId)!=null) event("Reintento ejecutado: resultado fallido #${info.errorCount-1}, ${resourceName(info.mediaLoadData.dataType)}")
        val http=httpFailure(info.exception)
        val delay=retryDelay(http?.responseCode,info.mediaLoadData.dataType,info.errorCount,
            http?.headerFields?.entries?.firstOrNull {it.key.equals("Retry-After",true)}?.value?.firstOrNull(),now(),super.getRetryDelayMsFor(info))
        if(delay!=C.TIME_UNSET) {if(retrying.size>=128) retrying.clear();retrying[info.loadEventInfo.loadTaskId]=true}
        event(if(delay==C.TIME_UNSET) "Sin reintento: ${resourceName(info.mediaLoadData.dataType)} HTTP=${http?.responseCode ?: "no informado"}" else "Reintento programado #${info.errorCount}: ${resourceName(info.mediaLoadData.dataType)}, espera=$delay ms")
        return delay
    }
    companion object {
        fun retryDelay(http:Int?,type:Int,count:Int,retryAfter:String?,now:Long,defaultDelay:Long):Long {
            if(defaultDelay==C.TIME_UNSET || count>3) return C.TIME_UNSET
            if(http==401 || http==403) return C.TIME_UNSET
            if(http==404 || http==410) return if(type==C.DATA_TYPE_MEDIA && count==1) 1000 else C.TIME_UNSET
            if(http==429) {
                if(count>1) return C.TIME_UNSET
                val seconds=retryAfter?.trim()?.toLongOrNull()?.takeIf {it>=0}
                val parsed=seconds?.let {if(it>300) Long.MAX_VALUE else it*1000} ?: runCatching {ZonedDateTime.parse(retryAfter,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()-now}.getOrNull()
                // Do not shorten a long provider deadline: stop rather than retry early.
                return if(parsed!=null && parsed>300000) C.TIME_UNSET else maxOf(5000,parsed ?: 30000)
            }
            if(http!=null && http !in listOf(500,502,503,504)) return C.TIME_UNSET
            return minOf(8000L,1000L shl (count-1).coerceAtLeast(0))
        }
    }
}

/** Main-thread, session-scoped recovery. Three attempts total, >=15s apart; never resets on READY. */
internal class LiveRecovery(private val clock:()->Long={SystemClock.elapsedRealtime()},private val handler:Handler=Handler(Looper.getMainLooper()),private val record:(String)->Unit={}) {
    var attempts=0;private set
    var pending=false;private set
    var awaitingResult=false;private set
    private var closed=false
    private var last=Long.MIN_VALUE
    private var task:Runnable?=null
    private var deadline:Runnable?=null
    fun request(code:Int,resume:Boolean,action:(Boolean)->Unit):Boolean {
        if(code!=PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {task?.let(handler::removeCallbacks);pending=false;return false}
        if(closed || pending || attempts>=3) return false
        failed("nuevo error antes de completar la recuperación")
        val wait=if(last==Long.MIN_VALUE) 0 else (15000-(clock()-last)).coerceAtLeast(0)
        pending=true;record("Recuperación 1002 pendiente, espera=$wait ms")
        task=Runnable {if(!closed) {pending=false;attempts++;last=clock();awaitingResult=true;record("Recuperación 1002 intento $attempts iniciado");action(resume);deadline=Runnable {failed("sin READY tras 20 s; usar recuperación manual")};handler.postDelayed(deadline!!,20000)}}
        handler.postDelayed(task!!,wait);return true
    }
    fun ready() {deadline?.let(handler::removeCallbacks);if(awaitingResult) {awaitingResult=false;record("Recuperación $attempts: READY alcanzado (no confirma fotogramas)")}}
    fun failed(reason:String) {deadline?.let(handler::removeCallbacks);if(awaitingResult) {awaitingResult=false;record("Recuperación $attempts: $reason")}}
    fun close() {closed=true;deadline?.let(handler::removeCallbacks);task?.let(handler::removeCallbacks);if(pending || awaitingResult) record("Recuperación cancelada al cerrar sesión");pending=false;awaitingResult=false}
}

internal fun recoverAtLiveEdge(player:Player,resume:Boolean) {
    val shouldResume=resume && player.playWhenReady
    player.seekToDefaultPosition()
    player.playWhenReady=shouldResume
    player.prepare()
}
