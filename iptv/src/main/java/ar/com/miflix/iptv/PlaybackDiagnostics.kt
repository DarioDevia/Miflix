package ar.com.miflix.iptv

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import java.net.*
import java.io.InterruptedIOException
import javax.net.ssl.SSLException

data class PlaybackProblem(val kind:String,val message:String,val mediaCode:Int?,val httpCode:Int?=null,val atLiveEdge:Boolean=false)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object PlaybackDiagnostics {
    fun describe(error:Throwable,code:Int?=null):PlaybackProblem {
        val causes=generateSequence(error) {it.cause}.take(12).toList()
        val http=causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
        if(http!=null) return PlaybackProblem("HTTP",when(http) {
            401,403->"HTTP $http: acceso rechazado. La fuente puede requerir autorización; no se intentará eludirla."
            404,410->"HTTP $http: el recurso ya no está disponible. Probá otra señal o actualizá la lista."
            429->"HTTP 429: el servidor limita las consultas. Esperá antes de reintentar."
            in 500..599->"HTTP $http: fallo del servidor de la señal."
            in 300..399->"HTTP $http: redirección no permitida o incompleta."
            else->"HTTP $http: no se pudo cargar el recurso de reproducción."
        },code,http)
        if(code==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) return PlaybackProblem("VENTANA_HLS","La reproducción quedó fuera de la ventana en vivo, por pausa o buffering prolongado. Volvé al directo.",code,atLiveEdge=true)
        if(causes.any {it is UnknownHostException}) return PlaybackProblem("DNS","No se pudo resolver el servidor de la señal. Revisá Internet o probá otra fuente.",code)
        if(causes.any {it is SSLException}) return PlaybackProblem("TLS","Falló la validación HTTPS. No se desactiva la verificación del certificado.",code)
        if(causes.any {it is SocketTimeoutException || it is InterruptedIOException} || code==PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) return PlaybackProblem("TIMEOUT","La conexión o lectura agotó su espera. Puede haber interrupción de red o de la señal.",code)
        if(causes.any {it is NoRouteToHostException}) return PlaybackProblem("SIN_RUTA","No hay ruta de red al servidor. Revisá la conectividad.",code)
        if(causes.any {it is java.net.SocketException && it.cause is android.system.ErrnoException && (it.cause as android.system.ErrnoException).errno==android.system.OsConstants.ECONNREFUSED}) return PlaybackProblem("RECHAZADA","El servidor rechazó la conexión de red.",code)
        if(causes.any {it is ConnectException || it is NoRouteToHostException} || code==PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED) return PlaybackProblem("CONEXIÓN","No se pudo conectar a la señal. Revisá Internet y reintentá.",code)
        if(code in setOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED)) return PlaybackProblem("FORMATO","Manifiesto o contenido inválido/no compatible. Puede que el servidor entregue una página web en lugar de video.",code)
        if(code!=null && code in 4000..4999) return PlaybackProblem("DECODIFICACIÓN","El dispositivo no pudo decodificar esta señal o su códec. Probá otra variante.",code)
        return PlaybackProblem("REPRODUCCIÓN","La señal se interrumpió o no es compatible. Reintentá o elegí otra fuente.",code)
    }
}
