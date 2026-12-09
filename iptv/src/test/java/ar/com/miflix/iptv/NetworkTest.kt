package ar.com.miflix.iptv

import okhttp3.*
import okhttp3.mockwebserver.*
import okhttp3.tls.*
import org.junit.*
import org.junit.Assert.*
import java.util.concurrent.TimeUnit

class NetworkTest {
    private lateinit var server:MockWebServer
    private lateinit var client:OkHttpClient
    @Before fun setup() {
        val certificate=HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost").build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val trusted=HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        server=MockWebServer();server.useHttps(serverTls.sslSocketFactory(),false);server.start()
        client=SafeNetwork.client().newBuilder().sslSocketFactory(trusted.sslSocketFactory(),trusted.trustManager).build()
    }
    @After fun close() {server.shutdown()}
    private fun fetch()=Fetcher(client)
    @Test fun httpsImportUsesRealLocalTls() {server.enqueue(MockResponse().setBody("#EXTM3U\n#EXTINF:-1,Canal\nhttps://example.test/live.m3u8"));assertEquals(1,M3u.parse(fetch().get(server.url("/list").toString())).size)}
    @Test fun allowedHttpsRedirect() {server.enqueue(MockResponse().setResponseCode(302).setHeader("Location",server.url("/next")));server.enqueue(MockResponse().setBody("ok"));assertEquals("ok",fetch().get(server.url("/list").toString()).toString(Charsets.UTF_8));assertEquals(2,server.requestCount)}
    @Test fun httpsDowngradeIsNotFollowed() {server.enqueue(MockResponse().setResponseCode(302).setHeader("Location","http://localhost:1/private"));assertThrows(IllegalStateException::class.java){fetch().get(server.url("/list").toString())};assertEquals(1,server.requestCount)}
    @Test fun httpErrorsDoNotExposeCredentialQuery() {for(code in listOf(401,403,404,429,500)) {server.enqueue(MockResponse().setResponseCode(code));val e=assertThrows(IllegalStateException::class.java){fetch().get(server.url("/list?token=synthetic-secret").toString())};assertTrue(e.message!!.contains(code.toString()));assertFalse(e.message!!.contains("synthetic-secret"))}}
    @Test fun timeoutIsBoundedAndGeneric() {server.enqueue(MockResponse().setBody("late").setBodyDelay(1,TimeUnit.SECONDS));val short=client.newBuilder().callTimeout(80,TimeUnit.MILLISECONDS).build();val e=assertThrows(IllegalStateException::class.java){Fetcher(short).get(server.url("/list?token=synthetic-secret").toString())};assertFalse(e.message!!.contains("synthetic-secret"))}
    @Test fun disconnectedTransferIsGeneric() {server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START));val e=assertThrows(IllegalStateException::class.java){fetch().get(server.url("/list?token=synthetic-secret").toString())};assertFalse(e.message!!.contains("synthetic-secret"))}
    @Test fun oversizeBodyRejected() {server.enqueue(MockResponse().setBody("x".repeat(101)));assertThrows(IllegalArgumentException::class.java){fetch().get(server.url("/list").toString(),100)}}
    @Test fun insecureImportNeverConnects() {assertThrows(IllegalArgumentException::class.java){fetch().get("http://example.test/list")};assertEquals(0,server.requestCount)}
    @Test fun httpStreamRequiresSeparateOptIn() {
        MockWebServer().use {plain->plain.start();val request=Request.Builder().url(plain.url("/stream")).build();assertThrows(java.io.IOException::class.java){SafeNetwork.client(false).newCall(request).execute()};assertEquals(0,plain.requestCount)
            plain.enqueue(MockResponse().setBody("synthetic"));SafeNetwork.client(true).newCall(request).execute().use {assertTrue(it.isSuccessful)};assertEquals(1,plain.requestCount)}
    }
    @Test fun unsafeSchemesAuthorityFragmentsAndControlsRejected() {for(u in listOf("file:///private","content://private","data:abc","https://user:pass@example.test/a","https://user%3Apass@example.test/a","https://example.test/a#token","https://example.test/a\nsecret","https://example.test\\@private/a")) assertFalse(u,SafeNetwork.valid(u,false))}
    @Test fun cancelledFetcherCannotStartFollowingDirectoryRequests() {val f=fetch();f.cancel();assertThrows(java.util.concurrent.CancellationException::class.java){f.get(server.url("/next").toString())};assertEquals(0,server.requestCount);f.reset();server.enqueue(MockResponse().setBody("ok"));assertEquals("ok",f.get(server.url("/next").toString()).toString(Charsets.UTF_8))}
    @Test fun cancellingAnActiveRequestReleasesItPromptly() {val f=fetch();server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));val done=java.util.concurrent.CountDownLatch(1);val worker=Thread {try {f.get(server.url("/wait").toString())} catch(_:Exception) {} finally {done.countDown()}};worker.start();assertNotNull(server.takeRequest(3,TimeUnit.SECONDS));f.cancel();assertTrue(done.await(3,TimeUnit.SECONDS));worker.join()}

    @Test fun progressivePlaybackDoesNotInheritTotalImportTimeout() {
        MockWebServer().use {plain->plain.start()
            val request=Request.Builder().url(plain.url("/continuous")).build()
            plain.enqueue(MockResponse().setBody("abcdefghijklmnop").throttleBody(1,40,TimeUnit.MILLISECONDS))
            val timed=SafeNetwork.client(true).newBuilder().callTimeout(120,TimeUnit.MILLISECONDS).build()
            assertThrows(java.io.IOException::class.java){timed.newCall(request).execute().use {it.body!!.string()}}
            plain.enqueue(MockResponse().setBody("abcdefghijklmnop").throttleBody(1,40,TimeUnit.MILLISECONDS))
            val live=SafeNetwork.playbackClient(true);assertEquals(0,live.callTimeoutMillis);assertEquals(10000,live.connectTimeoutMillis);assertEquals(15000,live.readTimeoutMillis)
            live.newCall(request).execute().use {assertEquals("abcdefghijklmnop",it.body!!.string())}
        }
    }

    @Test fun playbackTransportDoesNotRetry503BehindMedia3Policy() {
        MockWebServer().use {plain->plain.start();plain.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After","0"));plain.enqueue(MockResponse().setBody("unexpected retry"))
            val live=SafeNetwork.playbackClient(true);assertFalse(live.retryOnConnectionFailure)
            live.newCall(Request.Builder().url(plain.url("/live")).build()).execute().use {assertEquals(503,it.code)}
            assertEquals(1,plain.requestCount)
        }
    }

}
