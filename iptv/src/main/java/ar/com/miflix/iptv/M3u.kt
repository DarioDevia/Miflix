package ar.com.miflix.iptv

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

object M3u {
    private val attribute=Regex("([A-Za-z0-9_-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s]+))")
    fun parse(bytes:ByteArray,country:String=""):List<Entry> {
        require(bytes.size<=MAX_BYTES) {"La lista supera 8 MiB."}
        val text=try {Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")} catch(_:Exception) {error("El archivo debe ser UTF-8.")}
        require(!text.contains('\u0000')) {"Archivo M3U inválido."}
        val lines=text.lineSequence().map {it.trim()}.filter {it.isNotEmpty()}.iterator()
        require(lines.hasNext() && lines.next().substringBefore(' ').substringBefore('\t')=="#EXTM3U") {"Falta la cabecera #EXTM3U."}
        val rows=mutableListOf<Entry>();var pending:Entry?=null;var group=""
        while(lines.hasNext()) {
            val line=lines.next();require(line.length<=32768) {"Hay una línea demasiado larga."}
            when {
                line.startsWith("#EXT-X-")->error("Es una señal HLS, no una biblioteca de canales. Importá una lista IPTV con #EXTINF.")
                line.startsWith("#EXTINF:")->{
                    require(pending==null) {"Falta la URL de un canal."}
                    require(line.substringAfter(':').substringBefore(' ').substringBefore(',').toDoubleOrNull()!=null) {"Duración EXTINF inválida."}
                    var quote:Char?=null;var comma=-1
                    for(i in line.indices) {val c=line[i];if(c=='\"' || c=='\'') {if(quote==c) quote=null else if(quote==null) quote=c};if(c==',' && quote==null){comma=i;break}}
                    require(comma>=0 && quote==null) {"Metadatos EXTINF inválidos."}
                    val a=attribute.findAll(line.substring(0,comma)).associate {it.groupValues[1].lowercase() to it.groupValues.drop(2).firstOrNull {v->v.isNotEmpty()}.orEmpty().trim()}
                    val name=line.substring(comma+1).trim().ifBlank {a["tvg-name"].orEmpty()}
                    require(name.isNotBlank() && name.length<=250) {"Hay un canal sin nombre válido."}
                    val logo=a["tvg-logo"].orEmpty().takeIf {SafeNetwork.valid(it,true)}.orEmpty()
                    val c=a["tvg-country"].orEmpty().split(';',',').first().trim().ifBlank {country}.uppercase()
                    pending=Entry(name,"",a["tvg-id"].orEmpty().take(250),a["tvg-name"].orEmpty().take(250),logo,a["group-title"].orEmpty().take(200),c.takeIf {it.matches(Regex("[A-Z]{2}"))}.orEmpty(),Regex("(?i)\\b(?:FHD|UHD|HD|4K|[0-9]{3,4}[pi])\\b").find(name)?.value.orEmpty(),countryDeclared=a["tvg-country"].orEmpty().split(';',',').first().trim().uppercase().matches(Regex("[A-Z]{2}")))
                    group=""
                }
                line.startsWith("#EXTGRP:")->{group=line.substringAfter(':').take(200)}
                line.startsWith('#')->Unit // options/headers/scripts are never executed or forwarded
                else->{
                    val item=pending ?: error("URL sin metadatos EXTINF.")
                    require(SafeNetwork.valid(line,false)) {"Hay una dirección de señal insegura o incompatible. Sólo HTTP/HTTPS sin credenciales en la autoridad."}
                    require(!line.contains('|')) {"No se admiten cabeceras incrustadas en la URL."}
                    rows.add(item.copy(url=line,group=item.group.ifBlank {group},hls=line.substringBefore('?').substringBefore('#').endsWith(".m3u8",true)))
                    require(rows.size<=MAX_CHANNELS) {"La lista supera 20.000 señales."};pending=null;group=""
                }
            }
        }
        require(pending==null) {"Falta la URL del último canal."};require(rows.isNotEmpty()) {"La lista no contiene canales."}
        return rows.distinct() // only byte-equivalent parsed entries, never approximate names
    }
}
