package ar.com.miflix.iptv

import android.app.Activity
import android.view.View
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
    val context=LocalContext.current;val lifecycle=LocalLifecycleOwner.current.lifecycle
    val owner=remember {PlayerOwner<ExoPlayer> {it.release()}}
    var player by remember {mutableStateOf<ExoPlayer?>(null)}
    var buffering by remember {mutableStateOf(true)};var ready by remember {mutableStateOf(false)}
    var problem by remember {mutableStateOf<PlaybackProblem?>(null)}
    var networkProblem by remember {mutableStateOf<PlaybackProblem?>(null)}
    var phase by remember {mutableStateOf("Sin errores de carga observados")}
    var failures by remember {mutableIntStateOf(0)};var metrics by remember {mutableStateOf("")}
    var restart by remember {mutableIntStateOf(0)};var controls by remember {mutableStateOf(true)};var details by remember {mutableStateOf(false)}
    val activity=context as? Activity
    val allowed=SafeNetwork.valid(signal.entry.url,!source.allowHttp)
    BackHandler(onBack=onExit)
    DisposableEffect(signal.id,signal.entry.url,restart) {
        problem=null;networkProblem=null;failures=0;buffering=true;ready=false;controls=true;phase="Preparando señal"
        if(allowed) try {
            val p=owner.replace {ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(SafeNetwork.playbackClient(source.allowHttp)))).build()};player=p
            p.addAnalyticsListener(object:AnalyticsListener {
                override fun onLoadError(eventTime:AnalyticsListener.EventTime,loadEventInfo:LoadEventInfo,mediaLoadData:MediaLoadData,error:IOException,wasCanceled:Boolean) {
                    if(!wasCanceled) {failures++;networkProblem=PlaybackDiagnostics.describe(error);phase=when(mediaLoadData.dataType) {C.DATA_TYPE_MANIFEST->"Manifiesto HLS";C.DATA_TYPE_MEDIA->"Segmento/recurso multimedia";C.DATA_TYPE_DRM->"Clave/recurso";else->"Recurso de reproducción"}}
                }
            })
            p.addListener(object:Player.Listener {
                override fun onPlaybackStateChanged(state:Int) {
                    ready=state==Player.STATE_READY;buffering=state==Player.STATE_BUFFERING || state==Player.STATE_IDLE
                    if(state==Player.STATE_ENDED) {buffering=false;problem=PlaybackProblem("FINALIZADA","La señal finalizó. Reintentá o elegí otra fuente.",null)}
                }
                override fun onPlayerError(e:PlaybackException) {ready=false;buffering=false;problem=PlaybackDiagnostics.describe(e,e.errorCode)}
            })
            p.setMediaItem(MediaItem.Builder().setUri(signal.entry.url).apply {if(signal.entry.hls) setMimeType(MimeTypes.APPLICATION_M3U8)}.build());p.prepare();p.playWhenReady=true
        } catch(_:Exception) {owner.close();player=null;buffering=false;problem=PlaybackProblem("INICIO","No se pudo iniciar el reproductor. Volvé a elegir la señal.",null)}
        else {buffering=false;problem=PlaybackProblem("HTTP_BLOQUEADO","La señal usa HTTP. Habilitá su permiso explícito en Listas si autorizás tráfico sin cifrado.",null)}
        onDispose {player=null;owner.close()}
    }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver {_,event->if(event==Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations!=true) {owner.close();player=null;buffering=false;ready=false;problem=PlaybackProblem("DETENIDA","Reproducción detenida al salir. Reintentá para continuar.",null)}}
        lifecycle.addObserver(observer);onDispose {lifecycle.removeObserver(observer);owner.close()}
    }
    DisposableEffect(activity) {
        activity?.let {PlaybackOrientation.enter(it);WindowCompat.getInsetsController(it.window,it.window.decorView).apply {hide(WindowInsetsCompat.Type.systemBars());systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE}}
        onDispose {activity?.let {PlaybackOrientation.exit(it);WindowCompat.getInsetsController(it.window,it.window.decorView).show(WindowInsetsCompat.Type.systemBars())}}
    }
    LaunchedEffect(player) {while(isActive) {val p=player;metrics=if(p==null) "Sin reproductor activo" else "Estado=${p.playbackState} · buffer=${p.totalBufferedDuration} ms · en vivo=${p.isCurrentMediaItemLive}";delay(1000)}}
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val active=player
        if(active!=null) AndroidView(factory={PlayerView(it).apply {keepScreenOn=true;useController=true;setShowNextButton(false);setShowPreviousButton(false);setControllerVisibilityListener(PlayerView.ControllerVisibilityListener {visibility->controls=visibility==View.VISIBLE})}},update={it.player=active},modifier=Modifier.fillMaxSize(),onRelease={it.keepScreenOn=false;it.player=null})
        if(controls || problem!=null || details) Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha=0.75f)).padding(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {TextButton(onClick=onExit) {Text("Volver · vertical")};ChannelLogo(channel.logo,32,channel.directoryLogo);Text(channel.name,Modifier.weight(1f).padding(horizontal=8.dp),style=MaterialTheme.typography.titleSmall);TextButton(onClick={details=!details}) {Text("Diagnóstico")}}
            if(details) {Text("MiFlix IPTV 0.1.1 · ${if(signal.entry.hls) "HLS declarado" else "Formato automático"} · ${if(source.allowHttp) "HTTP autorizado" else "Sólo HTTPS"}",style=MaterialTheme.typography.bodySmall);Text(metrics,style=MaterialTheme.typography.bodySmall);Text("Errores de carga observados: $failures · último recurso: $phase",style=MaterialTheme.typography.bodySmall);networkProblem?.let {Text("Última carga: ${it.kind} · ${it.message}",style=MaterialTheme.typography.bodySmall)};problem?.let {Text("Código Media3: ${it.mediaCode ?: "sin código"} · HTTP: ${it.httpCode ?: "no informado"}",style=MaterialTheme.typography.bodySmall)}}
        }
        if(buffering) LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth())
        problem?.let {e->Column(Modifier.align(Alignment.Center).fillMaxWidth().background(Color.Black.copy(alpha=0.9f)).padding(16.dp)) {
            Text(e.message);Button(onClick={val p=player;if(e.atLiveEdge && p!=null) {problem=null;buffering=true;p.seekToDefaultPosition();p.prepare();p.playWhenReady=true} else restart++}) {Text(if(e.atLiveEdge) "Volver al directo" else "Reintentar")}
        }}
    }
}
