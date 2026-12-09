package ar.com.miflix.iptv

import android.os.Looper
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.datasource.*
import androidx.media3.exoplayer.source.*
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.io.IOException
import java.net.*

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,sdk=[28])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RecoveryTest {
    private fun delay(code:Int?,type:Int=C.DATA_TYPE_MANIFEST,n:Int=1,header:String?=null,now:Long=0)=IptvLoadPolicy.retryDelay(code,type,n,header,now,0)
    @Test fun authNeverRetries() {for(c in listOf(401,403)) for(n in 1..8) assertEquals(C.TIME_UNSET,delay(c,n=n))}
    @Test fun manifestNotFoundStopsImmediately() {for(c in listOf(404,410)) assertEquals(C.TIME_UNSET,delay(c))}
    @Test fun missingSegmentHasOnlyOneRetry() {for(c in listOf(404,410)) {assertEquals(1000,delay(c,C.DATA_TYPE_MEDIA));assertEquals(C.TIME_UNSET,delay(c,C.DATA_TYPE_MEDIA,2))}}
    @Test fun retryAfterSecondsRespected() {assertEquals(120000,delay(429,header="120"));assertEquals(C.TIME_UNSET,delay(429,n=2,header="120"))}
    @Test fun retryAfterDateRespected() {assertEquals(120000,delay(429,header="Thu, 01 Jan 1970 00:02:00 GMT"))}
    @Test fun longRetryAfterStopsInsteadOfRetryingEarly() {assertEquals(C.TIME_UNSET,delay(429,header="600"));assertEquals(30000,delay(429,header="bad"));assertEquals(5000,delay(429,header="0"))}
    @Test fun serverRetriesBoundedProgressive() {for(c in listOf(500,502,503,504)) {assertEquals(listOf(1000L,2000L,4000L,C.TIME_UNSET),(1..4).map {delay(c,n=it)})}}
    @Test fun networkRetriesBoundedAndParserFatal() {assertEquals(4000,delay(null,n=3));assertEquals(C.TIME_UNSET,delay(null,n=4));assertEquals(C.TIME_UNSET,IptvLoadPolicy.retryDelay(null,4,1,null,0,C.TIME_UNSET))}
    @Test fun actualMedia3PolicyReadsNestedHttpAndHeader() {
        val http=HttpDataSource.InvalidResponseCodeException(429,"secret",null,mapOf("retry-after" to listOf("80")),DataSpec(Uri.parse("https://test.invalid/?token=secret")),byteArrayOf())
        val info=LoadErrorHandlingPolicy.LoadErrorInfo(LoadEventInfo(1,DataSpec(Uri.parse("https://test.invalid")),0),MediaLoadData(C.DATA_TYPE_MANIFEST),IOException(http),1)
        val events=mutableListOf<String>();val policy=IptvLoadPolicy({0},events::add)
        assertEquals(80000,policy.getRetryDelayMsFor(info));assertFalse(events.toString().contains("secret"))
        assertNull(policy.getFallbackSelectionFor(LoadErrorHandlingPolicy.FallbackOptions(2,0,2,0),info))
    }
    @Test fun liveWindowUsesSameActionAndKeepsPausedIntent() {var resume=true;val r=LiveRecovery();assertTrue(r.request(1002,false) {resume=it});shadowOf(Looper.getMainLooper()).idle();assertFalse(resume);assertEquals(1,r.attempts);r.ready();assertFalse(r.awaitingResult);r.close()}
    @Test fun recoverySpacingAndLifetimeCap() {var now=0L;var calls=0;val r=LiveRecovery({now});repeat(3) {assertTrue(r.request(1002,true) {calls++});now+=15000;shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15));r.ready()};assertEquals(3,calls);assertFalse(r.request(1002,true) {});r.close()}
    @Test fun nonLiveErrorsNeverUseRecovery() {val r=LiveRecovery();for(c in listOf(2001,2004,3001)) assertFalse(r.request(c,true) {});r.close()}
    @Test fun channelChangeCancelsPendingRecovery() {var calls=0;val r=LiveRecovery();r.request(1002,true) {calls++};r.close();shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30));assertEquals(0,calls);assertFalse(r.request(1002,true) {})}
    @Test fun leavingCancelsReconnectionDeadline() {val events=mutableListOf<String>();val r=LiveRecovery(record=events::add);r.request(1002,true) {};shadowOf(Looper.getMainLooper()).idle();r.close();val size=events.size;shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60));assertEquals(size,events.size)}
    @Test fun recoveryDeadlineMakesManualAlternativeAvailable() {val r=LiveRecovery();r.request(1002,true) {};shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(21));assertFalse(r.awaitingResult);r.close()}
    @Test fun liveDvrVodAndUnknown() {assertEquals(StreamMode.LIVE,streamMode(true,false,C.TIME_UNSET));assertEquals(StreamMode.LIVE,streamMode(true,true,0));assertEquals(StreamMode.DVR,streamMode(true,true,24000));assertEquals(StreamMode.VOD,streamMode(false,true,60000));assertEquals(StreamMode.UNKNOWN,streamMode(false,false,0,false))}
    @Test fun telemetryCountsActualPlayingAndBufferingSeparately() {var t=0L;val m=PlaybackTelemetry {t};m.state(Player.STATE_BUFFERING,false);t=1000;m.state(Player.STATE_READY,true);m.frame();t=5000;m.state(Player.STATE_READY,false);t=7000;m.tick();assertEquals(4000,m.playedMs);assertEquals(1000,m.bufferedMs);assertEquals(1,m.buffers);assertEquals(1000L,m.firstFrameMs);assertTrue(m.report().contains("Primer fotograma=1000"))}
    @Test fun noRouteHasDistinctSafeDiagnostic() {val p=PlaybackDiagnostics.describe(NoRouteToHostException("private"));assertEquals("SIN_RUTA",p.kind);assertFalse(p.toString().contains("private"))}
    @Test fun liveEdgeRecoveryInvokesSeekThenPrepareAndPreservesPause() {
        for(wasPlaying in listOf(true,false)) {
            var intent=wasPlaying;val calls=mutableListOf<String>()
            val player=java.lang.reflect.Proxy.newProxyInstance(Player::class.java.classLoader,arrayOf(Player::class.java)) {_,method,args->
                when(method.name) {
                    "getPlayWhenReady"->intent
                    "setPlayWhenReady"->{intent=args!![0] as Boolean;calls.add("intent:$intent");null}
                    "seekToDefaultPosition","prepare"->{calls.add(method.name);null}
                    else->null
                }
            } as Player
            recoverAtLiveEdge(player,wasPlaying)
            assertEquals(listOf("seekToDefaultPosition","intent:$wasPlaying","prepare"),calls)
            assertEquals(wasPlaying,intent)
        }
    }
    @Test fun authErrorCancelsPendingLiveJump() {var calls=0;val r=LiveRecovery();r.request(1002,true) {calls++};assertFalse(r.request(2004,true) {});shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20));assertEquals(0,calls);r.close()}

    @Test fun realExoPlayerStopsForbiddenManifestWithoutRepeatedRequests() {
        okhttp3.mockwebserver.MockWebServer().use {server->
            server.start();server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(403))
            val p=androidx.media3.exoplayer.ExoPlayer.Builder(org.robolectric.RuntimeEnvironment.getApplication())
                .setMediaSourceFactory(DefaultMediaSourceFactory(androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(SafeNetwork.playbackClient(true))).setLoadErrorHandlingPolicy(IptvLoadPolicy())).build()
            try {
                p.setMediaItem(MediaItem.Builder().setUri(server.url("/synthetic.m3u8").toString()).setMimeType(MimeTypes.APPLICATION_M3U8).build());p.prepare();p.playWhenReady=true
                val deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
                while(p.playerError==null && System.nanoTime()<deadline) {shadowOf(p.playbackLooper).idleFor(Duration.ofMillis(20));shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));Thread.sleep(10)}
                val error=p.playerError;assertNotNull(error);assertEquals(403,PlaybackDiagnostics.describe(error!!,error.errorCode).httpCode);assertEquals(1,server.requestCount)
            } finally {p.release()}
        }
    }

}
