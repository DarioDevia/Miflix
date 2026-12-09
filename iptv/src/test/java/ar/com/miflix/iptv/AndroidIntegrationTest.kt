package ar.com.miflix.iptv

import android.net.Uri
import android.util.AtomicFile
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,sdk=[28])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AndroidIntegrationTest {
    @Test fun atomicFilePreservesPreviousCompleteStateAfterInterruptedWrite() {
        val f=File(RuntimeEnvironment.getApplication().noBackupFilesDir,"atomic-test.json");val store=AndroidLibraryStore(f)
        store.write("{\"complete\":true}");val stream=AtomicFile(f).startWrite();stream.write("partial".toByteArray());stream.close()
        assertEquals("{\"complete\":true}",store.read())
    }
    @Test fun androidStoreRepositoryReopenPreservesLocalLibrary() {
        val f=File(RuntimeEnvironment.getApplication().noBackupFilesDir,"reopen-test.json");f.delete()
        val repo=LibraryRepository(AndroidLibraryStore(f));val source=Source(name="Synthetic")
        repo.replace(source,listOf(Entry("Synthetic TV","https://example.test/x.m3u8",hls=true)),Directory());repo.correction(repo.library.channels.single().id,Correction("Manual"))
        assertEquals(repo.library,LibraryRepository(AndroidLibraryStore(f)).library)
    }
    @Test fun actualMedia3HlsParserAcceptsSyntheticTransportStreamPlaylist() {
        val raw="#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n#EXT-X-MEDIA-SEQUENCE:0\n#EXTINF:10,\nsegment.ts\n"
        val playlist=HlsPlaylistParser().parse(Uri.parse("https://example.test/live/index.m3u8"),raw.byteInputStream())
        assertTrue(playlist is HlsMediaPlaylist);assertEquals(1,(playlist as HlsMediaPlaylist).segments.size)
    }
    @Test fun actualExoPlayersAreReleasedByProductionOwner() {
        val app=RuntimeEnvironment.getApplication();var released=0
        val owner=PlayerOwner<ExoPlayer> {it.release();released++}
        owner.replace {ExoPlayer.Builder(app).build()};owner.replace {ExoPlayer.Builder(app).build()};owner.close();owner.close();assertEquals(2,released)
    }
}
