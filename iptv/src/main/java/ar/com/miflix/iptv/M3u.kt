package ar.com.miflix.iptv

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.CancellationException

data class ImportIssue(val line:Int,val reason:String)
data class ImportSummary(val declared:Int=0,val accepted:Int=0,val skipped:Int=0,val duplicates:Int=0,val reasons:Map<String,Int> = emptyMap(),val examples:List<ImportIssue> = emptyList(),val ignoredOptions:Int=0) {
    fun description()="${accepted} señales importadas · ${skipped} incompatibles/incompletas omitidas · ${duplicates} duplicadas."+
        if(reasons.isEmpty()) "" else " "+reasons.entries.joinToString {"${it.key}: ${it.value}"}
}
data class ParsedPlaylist(val entries:List<Entry>,val summary:ImportSummary)
object M3u {
    private val attribute=Regex("([A-Za-z0-9_-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s]+))")
    fun parse(bytes:ByteArray,country:String=""):List<Entry> = parseReport(bytes,country).entries
    fun parseReport(bytes:ByteArray,country:String="",cancelled:()->Boolean={false}):ParsedPlaylist {
        require(bytes.size<=MAX_BYTES) {"La lista supera 16 MiB."}
        val text=try {Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")} catch(_:Exception) {error("El archivo debe ser UTF-8.")}
        require(!text.contains('\u0000')) {"Archivo M3U inválido."}
        val lines=text.lineSequence().iterator();var number=0;var header=false;var declared=0;var skipped=0;var ignored=0
        val rows=linkedSetOf<Entry>();val reasons=linkedMapOf<String,Int>();val examples=mutableListOf<ImportIssue>();var duplicates=0
        var pending:Entry?=null;var waiting=false;var bad="";var group="";var infoLine=0
        fun omit(reason:String,line:Int) {skipped++;reasons[reason]=(reasons[reason] ?: 0)+1;if(examples.size<20) examples.add(ImportIssue(line,reason))}
        fun metadata(line:String):Entry {
            require(line.substringAfter(':').substringBefore(' ').substringBefore(',').toDoubleOrNull()!=null)
            var quote:Char?=null;var comma=-1
            for(i in line.indices) {val c=line[i];if(c=='\"' || c=='\'') {if(quote==c) quote=null else if(quote==null) quote=c};if(c==',' && quote==null){comma=i;break}}
            require(comma>=0 && quote==null)
            val a=attribute.findAll(line.substring(0,comma)).associate {it.groupValues[1].lowercase() to it.groupValues.drop(2).firstOrNull(String::isNotEmpty).orEmpty().trim()}
            val name=line.substring(comma+1).trim().ifBlank {a["tvg-name"].orEmpty()};require(name.isNotBlank() && name.length<=250)
            if(a.containsKey("http-referrer") || a.containsKey("http-user-agent")) ignored++
            val rawCountry=a["tvg-country"].orEmpty().split(';',',').first().trim().uppercase()
            val c=rawCountry.ifBlank {country.uppercase()}.takeIf {it.matches(Regex("[A-Z]{2}"))}.orEmpty()
            return Entry(name,"",a["tvg-id"].orEmpty().take(250),a["tvg-name"].orEmpty().take(250),a["tvg-logo"].orEmpty().takeIf {SafeNetwork.valid(it,true)}.orEmpty(),a["group-title"].orEmpty().take(200),c,Regex("(?i)\\b(?:FHD|UHD|HD|4K|[0-9]{3,4}[pi])\\b").find(name)?.value.orEmpty(),countryDeclared=rawCountry.matches(Regex("[A-Z]{2}")))
        }
        while(lines.hasNext()) {
            if(cancelled() || Thread.currentThread().isInterrupted) throw CancellationException("Importación cancelada.")
            val line=lines.next().trim();number++;if(line.isEmpty()) continue
            if(!header) {require(line.substringBefore(' ').substringBefore('\t')=="#EXTM3U") {"Falta la cabecera #EXTM3U."};require(line.length<=32768) {"Cabecera demasiado larga."};header=true;continue}
            if(line.startsWith("#EXT-X-")) error("Es un manifiesto HLS, no una biblioteca IPTV. Importá la lista que contiene las señales.")
            if(line.startsWith("#EXTINF:")) {
                if(waiting) omit(if(bad.isNotBlank()) bad else "Falta URL",infoLine)
                declared++;require(declared<=MAX_CHANNELS) {"La lista supera 30.000 entradas."}
                waiting=true;infoLine=number;group="";bad="";pending=null
                if(line.length>32768) bad="Metadatos demasiado largos" else try {pending=metadata(line)} catch(_:IllegalArgumentException) {bad="Metadatos inválidos"}
                continue
            }
            if(line.startsWith("#EXTGRP:")) {group=line.substringAfter(':').take(200);continue}
            if(line.startsWith('#')) {if(line.startsWith("#EXTVLCOPT") || line.startsWith("#KODIPROP")) ignored++;continue}
            if(!waiting) {omit("URL sin EXTINF",number);continue}
            val entry=pending
            val problem=when {
                bad.isNotBlank()->bad
                line.length>8192->"URL demasiado larga"
                line.startsWith("rtmp:",true) || line.startsWith("srt:",true) || line.startsWith("rtsp:",true) || line.startsWith("udp:",true)->"Protocolo no compatible"
                line.startsWith("[NO PUBLIC STREAM]",true)->"Sin señal pública"
                line.contains('|')->"Cabeceras incrustadas no admitidas"
                !SafeNetwork.valid(line,false)->"URL insegura o no compatible"
                else->""
            }
            if(problem.isNotBlank() || entry==null) omit(problem.ifBlank {"Metadatos inválidos"},number)
            else if(!rows.add(entry.copy(url=line,group=entry.group.ifBlank {group},hls=line.substringBefore('?').endsWith(".m3u8",true)))) duplicates++
            pending=null;waiting=false;group="";bad=""
        }
        require(header) {"Falta la cabecera #EXTM3U."}
        if(waiting) omit(bad.ifBlank {"Falta URL"},infoLine)
        require(rows.isNotEmpty()) {"No hay señales HTTP/HTTPS compatibles. Se conserva la lista anterior. Entradas omitidas: $skipped."}
        return ParsedPlaylist(rows.toList(),ImportSummary(declared,rows.size,skipped,duplicates,reasons.toMap(),examples.toList(),ignored))
    }
}
