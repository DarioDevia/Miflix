package ar.com.miflix.admin

import android.util.Log

/** Monotonic timings only. Never receives catalog values, URLs, credentials or exception messages. */
internal object StartupDiagnostics {
    data class Timing(val stage:String,val millis:Double,val thread:String,val endedNanos:Long)
    private val recent=ArrayDeque<Timing>()
    fun now()=System.nanoTime()
    @Synchronized fun finish(stage:String,start:Long) {
        val timing=Timing(stage,(now()-start)/1e6,Thread.currentThread().name,now())
        if(recent.size==64) recent.removeFirst()
        recent.addLast(timing)
        // Diagnostics must never fail an operation (including plain JVM Android stubs).
        try {Log.i("MiFlixStartup","${timing.stage} ms=${timing.millis} thread=${timing.thread}")} catch(_:RuntimeException) {}
    }
    fun <T> measure(stage:String,block:()->T):T {
        val start=now()
        try {return block()} finally {finish(stage,start)}
    }
    @Synchronized fun timings():List<Timing> = recent.toList()
}

/** DNS/TCP/TLS timing without retaining the hostname, address, request or response. */
internal class StartupHttpTiming:okhttp3.EventListener() {
    private var dns=0L
    private var connect=0L
    override fun dnsStart(call:okhttp3.Call,domainName:String) {dns=StartupDiagnostics.now()}
    override fun dnsEnd(call:okhttp3.Call,domainName:String,inetAddressList:List<java.net.InetAddress>) {StartupDiagnostics.finish("http_dns",dns)}
    override fun connectStart(call:okhttp3.Call,inetSocketAddress:java.net.InetSocketAddress,proxy:java.net.Proxy) {connect=StartupDiagnostics.now()}
    override fun connectEnd(call:okhttp3.Call,inetSocketAddress:java.net.InetSocketAddress,proxy:java.net.Proxy,protocol:okhttp3.Protocol?) {StartupDiagnostics.finish("http_connect_tls",connect)}
    override fun connectFailed(call:okhttp3.Call,inetSocketAddress:java.net.InetSocketAddress,proxy:java.net.Proxy,protocol:okhttp3.Protocol?,ioe:java.io.IOException) {StartupDiagnostics.finish("http_connect_failed",connect)}
}
