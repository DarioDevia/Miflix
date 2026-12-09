package ar.com.miflix.iptv

import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.InputStream
import java.util.concurrent.TimeUnit

object SafeNetwork {
    fun valid(raw:String,httpsOnly:Boolean):Boolean {
        if(raw.length>8192 || raw.any {it<' ' || it=='\u007f'} || raw.contains('\\')) return false
        val url=raw.toHttpUrlOrNull() ?: return false
        return (!httpsOnly || url.isHttps) && url.username.isEmpty() && url.password.isEmpty() && url.host.isNotBlank() && url.fragment==null
    }
    fun client(allowHttp:Boolean=false,timeoutSeconds:Long=30):OkHttpClient {
        val policy=Interceptor {chain->
            if(!valid(chain.request().url.toString(),!allowHttp)) throw java.io.IOException("Protocolo no autorizado.")
            chain.proceed(chain.request())
        }
        return OkHttpClient.Builder().callTimeout(timeoutSeconds,TimeUnit.SECONDS).connectTimeout(10,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS)
            .followSslRedirects(false).followRedirects(true).addInterceptor(policy).addNetworkInterceptor(policy).build()
    }
    fun playbackClient(allowHttp:Boolean=false)=client(allowHttp).newBuilder()
        .retryOnConnectionFailure(false).callTimeout(0,TimeUnit.MILLISECONDS)
        .addNetworkInterceptor {chain->
            val response=chain.proceed(chain.request())
            // OkHttp 4.12 retries 503 + Retry-After: 0 even with retryOnConnectionFailure=false.
            // A 1s transport floor suppresses that immediate duplicate; Media3 owns the retry.
            if(response.code==503 && response.header("Retry-After")?.trim()=="0") response.newBuilder().header("Retry-After","1").build() else response
        }.build()
    fun bounded(input:InputStream,limit:Int):ByteArray {
        val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(true) {val n=input.read(buffer,0,minOf(buffer.size,limit+1-out.size()));if(n<0) break;out.write(buffer,0,n);require(out.size()<=limit) {"El recurso supera el tamaño permitido."}}
        return out.toByteArray()
    }
}
class Fetcher(private val client:OkHttpClient=SafeNetwork.client()) {
    private val lock=Any()
    private var active:Call?=null
    private var cancelled=false
    fun reset()=synchronized(lock) {cancelled=false}
    fun cancel()=synchronized(lock) {cancelled=true;active?.cancel();Unit}
    fun get(url:String,limit:Int=MAX_BYTES):ByteArray {
        require(SafeNetwork.valid(url,true)) {"Usá una URL HTTPS sin usuario/contraseña en la dirección."}
        try {
            val call=client.newCall(Request.Builder().url(url).build())
            synchronized(lock) {if(cancelled) throw java.util.concurrent.CancellationException("Solicitud cancelada.");active=call}
            return call.execute().use {r->
                check(r.isSuccessful) {"El servidor respondió HTTP ${r.code}."}
                val body=r.body ?: error("Respuesta vacía.")
                body.byteStream().use {SafeNetwork.bounded(it,limit)}
            }
        } catch(e:IllegalArgumentException) {throw e} catch(e:IllegalStateException) {throw e}
        catch(_:java.io.InterruptedIOException) {error("Se agotó el tiempo de espera. La lista anterior se conserva.")}
        catch(_:java.io.IOException) {error("No se pudo conectar. Revisá Internet. La lista anterior se conserva.")}
        finally {synchronized(lock) {active=null}}
    }
}
