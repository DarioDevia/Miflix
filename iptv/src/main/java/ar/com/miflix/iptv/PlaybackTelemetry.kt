package ar.com.miflix.iptv

import androidx.media3.common.C
import androidx.media3.common.Player

internal enum class StreamMode { LIVE,DVR,VOD,UNKNOWN }
internal fun streamMode(live:Boolean,seekable:Boolean,duration:Long,known:Boolean=true)=when {
    !known->StreamMode.UNKNOWN
    live && seekable && duration>0->StreamMode.DVR
    live->StreamMode.LIVE
    else->StreamMode.VOD
}
internal fun stateName(state:Int)=when(state) {Player.STATE_IDLE->"IDLE";Player.STATE_BUFFERING->"BUFFERING";Player.STATE_READY->"READY";Player.STATE_ENDED->"ENDED";else->"DESCONOCIDO"}
/** Session counters contain no catalogue names, URLs, headers, exception bodies or credentials. */
internal class PlaybackTelemetry(private val clock:()->Long) {
    private val start=clock();private var last=start;private var playing=false;private var buffering=false
    var playedMs=0L;private set
    var bufferedMs=0L;private set
    var buffers=0;private set
    var firstFrameMs:Long?=null;private set
    var dropped=0;var loads=0;var retries=0;private set
    var retryResults=0;private set
    private val history=ArrayDeque<String>()
    @Synchronized fun tick() {val t=clock();val dt=(t-last).coerceAtLeast(0);if(playing) playedMs+=dt;if(buffering) bufferedMs+=dt;last=t}
    @Synchronized fun state(state:Int,isPlaying:Boolean) {tick();val b=state==Player.STATE_BUFFERING;if(b && !buffering) buffers++;buffering=b;playing=isPlaying}
    @Synchronized fun frame() {if(firstFrameMs==null) firstFrameMs=(clock()-start).coerceAtLeast(0);event("Primer fotograma renderizado")}
    @Synchronized fun event(value:String) {if(value.startsWith("Reintento programado")) retries++;if(value.startsWith("Reintento ejecutado")) retryResults++;if(history.size==40) history.removeFirst();history.addLast("+${clock()-start} ms · $value")}
    @Synchronized fun report() :String {tick();return "Primer fotograma=${firstFrameMs?.toString() ?: "no observado"} ms\nReproducción efectiva=$playedMs ms · buffering=$buffers eventos / $bufferedMs ms\nFotogramas descartados=$dropped · cargas fallidas=$loads · reintentos programados=$retries / ejecutados con resultado=$retryResults\n"+history.joinToString("\n")}
}
