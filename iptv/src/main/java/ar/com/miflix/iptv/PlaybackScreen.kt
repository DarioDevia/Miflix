package ar.com.miflix.iptv

import android.app.Activity
import android.view.View
import android.os.SystemClock
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.*
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.IOException

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable fun PlaybackScreen(channel:Channel,signal:Signal,source:Source,onExit:()->Unit) {
    var restart by remember {mutableIntStateOf(0)}
    val clipboard=LocalClipboardManager.current
    var recoveryRevision by remember {mutableIntStateOf(0)}
    val telemetry=remember(signal.id,signal.entry.url,restart) {PlaybackTelemetry {SystemClock.elapsedRealtime()}}
    val recovery=remember(signal.id,signal.entry.url,restart) {LiveRecovery(record={telemetry.event(it);recoveryRevision++})}
    var mode by remember {mutableStateOf(StreamMode.UNKNOWN)}
    var realSize by remember {mutableStateOf("no informada")}
    val reconnecting=remember(recoveryRevision,recovery) {recovery.pending || recovery.awaitingResult}
    val context=LocalContext.current;val lifecycle=LocalLifecycleOwner.current.lifecycle
    val owner=remember {PlayerOwner<ExoPlayer> {it.release()}}
    var player by remember {mutableStateOf<ExoPlayer?>(null)}
    var buffering by remember {mutableStateOf(true)};var ready by remember {mutableStateOf(false)}
    var problem by remember {mutableStateOf<PlaybackProblem?>(null)}
    var networkProblem by remember {mutableStateOf<PlaybackProblem?>(null)}
    var phase by remember {mutableStateOf("Sin errores de carga observados")}
    var failures by remember {mutableIntStateOf(0)};var metrics by remember {mutableStateOf("")}
    var controls by remember {mutableStateOf(true)};var details by remember {mutableStateOf(false)}
    val activity=context as? Activity
    val allowed=SafeNetwork.valid(signal.entry.url,!source.allowHttp)
    BackHandler(onBack=onExit)
    DisposableEffect(signal.id,signal.entry.url,restart) {
        problem=null;networkProblem=null;failures=0;buffering=true;ready=false;controls=true;phase="Preparando señal"
        if(allowed) try {
            val policy=IptvLoadPolicy(event=telemetry::event)
            val p=owner.replace {ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(SafeNetwork.playbackClient(source.allowHttp))).setLoadErrorHandlingPolicy(policy)).build()};player=p
            p.addAnalyticsListener(object:AnalyticsListener {
                override fun onLoadCompleted(eventTime:AnalyticsListener.EventTime,loadEventInfo:LoadEventInfo,mediaLoadData:MediaLoadData) {policy.completed(loadEventInfo.loadTaskId)}
                override fun onLoadCanceled(eventTime:AnalyticsListener.EventTime,loadEventInfo:LoadEventInfo,mediaLoadData:MediaLoadData) {policy.cancelled(loadEventInfo.loadTaskId)}
                override fun onRenderedFirstFrame(eventTime:AnalyticsListener.EventTime,output:Any,renderTimeMs:Long) {telemetry.frame()}
                override fun onDroppedVideoFrames(eventTime:AnalyticsListener.EventTime,droppedFrames:Int,elapsedMs:Long) {telemetry.dropped+=droppedFrames}
                override fun onLoadError(eventTime:AnalyticsListener.EventTime,loadEventInfo:LoadEventInfo,mediaLoadData:MediaLoadData,error:IOException,wasCanceled:Boolean) {
                    if(!wasCanceled) {failures++;telemetry.loads++;networkProblem=PlaybackDiagnostics.describe(error);phase=when(mediaLoadData.dataType) {C.DATA_TYPE_MANIFEST->"Manifiesto HLS";C.DATA_TYPE_MEDIA->"Segmento/recurso multimedia";C.DATA_TYPE_DRM->"Clave/recurso";else->"Recurso de reproducción"}}
                }
            })
            p.addListener(object:Player.Listener {
                override fun onPlaybackStateChanged(state:Int) {
                    telemetry.state(state,p.isPlaying);if(state==Player.STATE_READY) {recovery.ready();problem=null}
                    ready=state==Player.STATE_READY;buffering=state==Player.STATE_BUFFERING || state==Player.STATE_IDLE
                    if(state==Player.STATE_ENDED) {buffering=false;problem=PlaybackProblem("FINALIZADA","La señal finalizó. Reintentá o elegí otra fuente.",null)}
                }
                override fun onIsPlayingChanged(isPlaying:Boolean) {telemetry.state(p.playbackState,isPlaying)}
                override fun onVideoSizeChanged(size:VideoSize) {realSize="${size.width}×${size.height}"}
                override fun onPlayerError(e:PlaybackException) {
                    ready=false;buffering=false;problem=PlaybackDiagnostics.describe(e,e.errorCode)
                    telemetry.event("Error Media3=${e.errorCode} ${e.errorCodeName}, HTTP=${problem?.httpCode ?: "no informado"}")
                    recovery.failed("falló con Media3=${e.errorCode}")
                    recovery.request(e.errorCode,p.playWhenReady) {resume->if(player===p) {buffering=true;recoverAtLiveEdge(p,resume)}}
                }
            })
            p.setMediaItem(MediaItem.Builder().setUri(signal.entry.url).apply {if(signal.entry.hls) setMimeType(MimeTypes.APPLICATION_M3U8)}.build());p.prepare();p.playWhenReady=true
        } catch(_:Exception) {recovery.close();telemetry.state(Player.STATE_IDLE,false);owner.close();player=null;buffering=false;problem=PlaybackProblem("INICIO","No se pudo iniciar el reproductor. Volvé a elegir la señal.",null)}
        else {buffering=false;problem=PlaybackProblem("HTTP_BLOQUEADO","La señal usa HTTP. Habilitá su permiso explícito en Listas si autorizás tráfico sin cifrado.",null)}
        onDispose {recovery.close();telemetry.state(Player.STATE_IDLE,false);player=null;owner.close()}
    }
    DisposableEffect(lifecycle,recovery) {
        val observer=LifecycleEventObserver {_,event->if(event==Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations!=true) {recovery.close();telemetry.state(Player.STATE_IDLE,false);owner.close();player=null;buffering=false;ready=false;problem=PlaybackProblem("DETENIDA","Reproducción detenida al salir. Reintentá para continuar.",null)}}
        lifecycle.addObserver(observer);onDispose {lifecycle.removeObserver(observer);owner.close()}
    }
    DisposableEffect(activity) {
        activity?.let {PlaybackOrientation.enter(it);WindowCompat.getInsetsController(it.window,it.window.decorView).apply {hide(WindowInsetsCompat.Type.systemBars());systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE}}
        onDispose {activity?.let {PlaybackOrientation.exit(it);WindowCompat.getInsetsController(it.window,it.window.decorView).show(WindowInsetsCompat.Type.systemBars())}}
    }
    LaunchedEffect(player,recovery) {while(isActive) {
        val p=player
        mode=if(p==null) StreamMode.UNKNOWN else streamMode(p.isCurrentMediaItemLive,p.isCurrentMediaItemSeekable,p.duration,!p.currentTimeline.isEmpty)
        metrics=if(p==null) "Sin reproductor activo" else "Estado=${p.playbackState} (${stateName(p.playbackState)}) · modo=$mode\nBuffer=${p.totalBufferedDuration} ms · distancia al directo=${p.currentLiveOffset.takeIf {it!=C.TIME_UNSET && it>=0}?.toString() ?: "no disponible"} ms\nResolución efectiva=$realSize · recuperaciones=${recovery.attempts}\nHeap Java usado=${(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/1048576} MiB (no incluye toda la memoria nativa)\n"
        telemetry.tick();delay(500)
    }}
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val active=player
        if(active!=null) AndroidView(factory={PlayerView(it).apply {keepScreenOn=true;useController=true;resizeMode=AspectRatioFrameLayout.RESIZE_MODE_FIT;controllerShowTimeoutMs=3000;controllerAutoShow=false;controllerHideOnTouch=true;setShowNextButton(false);setShowPreviousButton(false);setControllerVisibilityListener(PlayerView.ControllerVisibilityListener {visibility->controls=visibility==View.VISIBLE})}},update={v->v.player=active
            val seek=(mode==StreamMode.DVR || mode==StreamMode.VOD) && active.isCurrentMediaItemSeekable
            v.setShowFastForwardButton(seek);v.setShowRewindButton(seek)
            listOf(androidx.media3.ui.R.id.exo_progress,androidx.media3.ui.R.id.exo_time).forEach {id->v.findViewById<View>(id)?.visibility=if(seek && active.currentPosition>=0 && active.duration>0) View.VISIBLE else View.GONE}
        },modifier=Modifier.fillMaxSize(),onRelease={it.keepScreenOn=false;it.player=null})
        if(controls && !details) Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha=0.75f)).padding(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {TextButton(onClick=onExit) {Text("Volver · vertical")};ChannelLogo(channel.logo,32,channel.directoryLogo);Text(channel.name,Modifier.weight(1f).padding(horizontal=8.dp),style=MaterialTheme.typography.titleSmall);TextButton(onClick={details=!details}) {Text("Diagnóstico")}}

        }
        if(controls && (mode==StreamMode.LIVE || mode==StreamMode.DVR)) Text(if(mode==StreamMode.DVR) "EN VIVO · ventana DVR" else "EN VIVO",Modifier.align(Alignment.BottomStart).padding(12.dp),color=Color.White)
        if(reconnecting) Text("Reconectando al directo…",Modifier.align(Alignment.BottomCenter).background(Color.Black.copy(alpha=0.6f)).padding(8.dp),color=Color.White)
        if(buffering) LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth())
        problem?.takeIf {!reconnecting}?.let {e->Column(Modifier.align(Alignment.Center).fillMaxWidth().background(Color.Black.copy(alpha=0.9f)).padding(16.dp)) {
            Text(e.message);Button(onClick={val p=player;if(e.atLiveEdge && p!=null) {problem=null;buffering=true;p.seekToDefaultPosition();p.prepare();p.playWhenReady=true} else restart++}) {Text(if(e.atLiveEdge) "Volver al directo" else "Reintentar")}
        }}
        if(details) AlertDialog(onDismissRequest={details=false},confirmButton={TextButton(onClick={details=false}) {Text("Cerrar")}},dismissButton={TextButton(onClick={clipboard.setText(AnnotatedString("MiFlix IPTV 0.1.2-experimental · Media3 1.3.1\nPermiso local de conexiones HTTP sin cifrar: ${source.allowHttp}\nCalidad declarada en lista: ${signal.entry.quality.takeIf {it.matches(Regex("(?i)([0-9]{3,4}p|[248]k|[fhu]?hd|sd)"))} ?: "no informada"}\n$metrics\nÚltimo recurso=$phase\nMedia3=${problem?.mediaCode ?: "sin error fatal"} · HTTP=${networkProblem?.httpCode ?: problem?.httpCode ?: "no informado"}\n${networkProblem?.message ?: ""}\n${telemetry.report()}"))}) {Text("Copiar")}},title={Text("Diagnóstico")},text={Text("$metrics\nÚltimo recurso=$phase\n${networkProblem?.message ?: ""}\n${telemetry.report()}",Modifier.verticalScroll(rememberScrollState()))})
    }
}
