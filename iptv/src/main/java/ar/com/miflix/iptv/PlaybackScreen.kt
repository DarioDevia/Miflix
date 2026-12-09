package ar.com.miflix.iptv

import android.app.Activity
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable fun PlaybackScreen(channel:Channel,signal:Signal,source:Source,onExit:()->Unit) {
    val context=LocalContext.current;val lifecycle=LocalLifecycleOwner.current.lifecycle
    val owner=remember {PlayerOwner<ExoPlayer> {it.release()}}
    var player by remember {mutableStateOf<ExoPlayer?>(null)}
    var buffering by remember {mutableStateOf(true)}
    var ready by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf("")}
    var restart by remember {mutableIntStateOf(0)}
    val allowed=SafeNetwork.valid(signal.entry.url,!source.allowHttp)
    BackHandler(onBack=onExit)
    DisposableEffect(signal.id,signal.entry.url,restart) {
        error="";buffering=true;ready=false
        if(allowed) {
            val p=owner.replace {ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(SafeNetwork.client(source.allowHttp)))).build()}
            player=p
            p.addListener(object:Player.Listener {
                override fun onPlaybackStateChanged(state:Int) {ready=state==Player.STATE_READY;buffering=state==Player.STATE_BUFFERING || state==Player.STATE_IDLE;if(state==Player.STATE_ENDED) {buffering=false;error="La señal finalizó. Podés reintentar o cambiar de señal."}}
                override fun onPlayerError(e:PlaybackException) {ready=false;buffering=false;error=when(e.errorCode) {
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS->"La señal respondió con un error HTTP. Probá otra fuente."
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT->"No se pudo conectar a la señal. Revisá Internet y reintentá."
                    else->"La señal no pudo reproducirse (${e.errorCodeName}). Puede estar caída o usar un formato no compatible."
                }}
            })
            val item=MediaItem.Builder().setUri(signal.entry.url).apply {if(signal.entry.hls) setMimeType(MimeTypes.APPLICATION_M3U8)}.build()
            p.setMediaItem(item);p.prepare();p.playWhenReady=true
        } else {buffering=false;error="Esta señal usa HTTP sin cifrado. Para reproducirla, habilitá el permiso explícito de esa lista en Listas."}
        onDispose {player=null;owner.close()}
    }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver {_,event->if(event==Lifecycle.Event.ON_STOP) {owner.close();player=null;buffering=false;ready=false;error="Reproducción detenida al salir. Tocá Reintentar para continuar."}}
        lifecycle.addObserver(observer);onDispose {lifecycle.removeObserver(observer);owner.close()}
    }
    DisposableEffect(Unit) {
        val activity=context as? Activity
        activity?.let {WindowCompat.getInsetsController(it.window,it.window.decorView).apply {hide(WindowInsetsCompat.Type.systemBars());systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE}}
        onDispose {activity?.let {WindowCompat.getInsetsController(it.window,it.window.decorView).show(WindowInsetsCompat.Type.systemBars())}}
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            TextButton(onClick=onExit) {Text("Volver")};ChannelLogo(channel.logo,40,channel.directoryLogo)
            Column(Modifier.weight(1f)) {Text(channel.name,style=MaterialTheme.typography.titleMedium);Text("${source.name} · ${signal.entry.quality.ifBlank {"Calidad no declarada"}}",style=MaterialTheme.typography.bodySmall)}
        }
        if(ready) Text("Señal conectada · esta sesión",Modifier.padding(horizontal=16.dp),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.bodySmall)
        if(buffering) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotBlank()) {Text(error,Modifier.padding(16.dp));OutlinedButton(onClick={restart++},modifier=Modifier.padding(horizontal=16.dp)) {Text("Reintentar")}}
        val active=player
        if(active!=null) AndroidView(factory={PlayerView(it).apply {layoutParams=ViewGroup.LayoutParams(-1,-1);useController=true;setShowNextButton(false);setShowPreviousButton(false)}},update={it.player=active},modifier=Modifier.fillMaxWidth().weight(1f),onRelease={it.player=null})
    }
}
