package ar.com.miflix.iptv

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.google.gson.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.*
import javax.net.ssl.SSLHandshakeException

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,sdk=[28])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class StabilizationIntegrationTest {
    @Test fun nestedHttpCodesAreIdentifiedWithoutPrivateUrlMessageOrBody() {
        for(code in listOf(301,401,403,404,410,429,500,503)) {
            val http=HttpDataSource.InvalidResponseCodeException(code,"secret-value",null,emptyMap(),DataSpec(Uri.parse("https://example.test/private?token=secret-value")),"secret-value".toByteArray())
            val error=PlaybackException("secret-value",IOException(http),PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
            val d=PlaybackDiagnostics.describe(error,error.errorCode)
            assertEquals(code,d.httpCode);assertTrue(d.message.contains(code.toString()));assertFalse(d.toString().contains("secret-value"));assertFalse(d.toString().contains("example.test"))
        }
    }
    @Test fun dnsTlsTimeoutAndConnectionHaveDifferentDiagnostics() {val cases=listOf(UnknownHostException("private") to "DNS",SSLHandshakeException("private") to "TLS",SocketTimeoutException("private") to "TIMEOUT",ConnectException("private") to "CONEXIÓN");cases.forEach {(e,k)->val d=PlaybackDiagnostics.describe(IOException(e));assertEquals(k,d.kind);assertFalse(d.toString().contains("private"))}}
    @Test fun liveWindowFailureOffersExplicitLiveEdgeRecovery() {val d=PlaybackDiagnostics.describe(IOException("private"),PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW);assertEquals("VENTANA_HLS",d.kind);assertTrue(d.atLiveEdge)}
    @Test fun malformedManifestAndDecodeAreNotReportedAsConnectionProblems() {assertEquals("FORMATO",PlaybackDiagnostics.describe(IOException(),PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED).kind);assertEquals("DECODIFICACIÓN",PlaybackDiagnostics.describe(IOException(),PlaybackException.ERROR_CODE_DECODING_FAILED).kind)}
    @Test fun orientationRequestsDoNotReplaceOrReleasePlayer() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup();val activity=controller.get();var created=0;var released=0
        val owner=PlayerOwner<ExoPlayer> {it.release();released++};val player=owner.replace {created++;ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build()}
        PlaybackOrientation.enter(activity);assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,activity.requestedOrientation)
        PlaybackOrientation.exit(activity);assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,activity.requestedOrientation)
        assertEquals(1,created);assertEquals(0,released);assertFalse(player.isPlaying);owner.close();assertEquals(1,released);controller.pause().stop().destroy()
    }
    @Test fun previousJsonVersionLoadsWithoutLosingIdsListsOrCorrections() {
        val store=object:LibraryStore {var value:String?=null;override fun read()=value;override fun write(raw:String){value=raw}}
        val r=LibraryRepository(store);val source=Source(name="Original",location="https://example.test/list")
        r.replace(source,listOf(Entry("Original","https://example.test/old","local-id")),Directory());val id=r.library.channels.single().id;r.correction(id,Correction("Manual","https://example.test/logo.png","Noticias"));r.allowHttp(source.id,true)
        val legacy=JsonParser.parseString(store.value).asJsonObject;legacy.getAsJsonArray("sources").forEach {it.asJsonObject.remove("importSummary")};store.value=legacy.toString()
        val reopened=LibraryRepository(store);assertTrue(reopened.error.isBlank());assertEquals(id,reopened.library.channels.single().id);assertEquals("Manual",reopened.library.display(reopened.library.channels.single()).name);assertTrue(reopened.library.sources.single().allowHttp)
        val parsed=M3u.parseReport("#EXTM3U\n#EXTINF:-1 tvg-id=\"local-id\",Original\nhttps://example.test/new\n#EXTINF:-1,Bad\nrtmp://example.test/x".toByteArray())
        reopened.replace(reopened.library.sources.single().copy(importSummary=parsed.summary),parsed.entries,Directory());assertEquals(id,reopened.library.channels.single().id);assertEquals("Manual",reopened.library.display(reopened.library.channels.single()).name);assertEquals(1,LibraryRepository(store).library.sources.single().importSummary!!.skipped)
    }
}
