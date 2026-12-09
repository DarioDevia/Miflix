package ar.com.miflix.iptv

import java.text.Normalizer
import java.util.Locale
import java.util.UUID

const val MAX_CHANNELS=30000
const val MAX_BYTES=16*1024*1024
fun newId()=UUID.randomUUID().toString()
fun folded(s:String)=Normalizer.normalize(s,Normalizer.Form.NFD).replace(Regex("\\p{M}"),"").lowercase(Locale.ROOT).trim().replace(Regex("\\s+")," ")
fun matchName(s:String)=folded(s).replace(Regex("(?:[\\s_-]+(?:hd|fhd|uhd|4k|1080p|720p))+$"),"").trim()
val categories=listOf("Noticias","Deportes","Cine","Series y entretenimiento","Infantil","Música","Documentales","Internacionales","Otros")
fun category(s:String):String {
    val n=folded(s)
    return when {
        listOf("news","noticia","informacion").any {it in n}->"Noticias"
        listOf("sport","deport").any {it in n}->"Deportes"
        listOf("movie","cinema","cine","film").any {it in n}->"Cine"
        listOf("kid","child","infantil","animation","cartoon").any {it in n}->"Infantil"
        listOf("music","musica").any {it in n}->"Música"
        listOf("document","science","ciencia","nature").any {it in n}->"Documentales"
        listOf("international","internacional").any {it in n}->"Internacionales"
        listOf("entertain","general","series","entreten").any {it in n}->"Series y entretenimiento"
        else->"Otros"
    }
}
data class Entry(val name:String,val url:String,val tvgId:String="",val tvgName:String="",val logo:String="",val group:String="",val country:String="",val quality:String="",val hls:Boolean=false,val countryDeclared:Boolean=false) {
    fun alias()=if(tvgId.isNotBlank() && tvgId!="0") "id:${folded(tvgId)}" else "name:${folded(tvgName.ifBlank {name})}|${country.uppercase(Locale.ROOT)}"
}
data class Source(val id:String=newId(),val name:String,val location:String="",val enabled:Boolean=true,val allowHttp:Boolean=false,val country:String="",val updated:String="",val error:String="",val entries:List<Entry> = emptyList(),val importSummary:ImportSummary?=null)
data class Channel(val id:String,val name:String,val directoryId:String="",val logo:String="",val category:String="Otros",val country:String="",val provisional:Boolean=true,val epgId:String="",val directoryLogo:String="")
data class Signal(val id:String,val channelId:String,val sourceId:String,val entry:Entry)
data class Correction(val name:String="",val logo:String="",val category:String="")
data class Preferences(val sourceFilter:String="",val categoryFilter:String="")
data class Library(val version:Int=1,val sources:List<Source> = emptyList(),val channels:List<Channel> = emptyList(),val signals:List<Signal> = emptyList(),val corrections:Map<String,Correction> = emptyMap(),val preferences:Preferences=Preferences()) {
    fun display(c:Channel):Channel {val edit=corrections[c.id] ?: return c;return c.copy(name=edit.name.ifBlank {c.name},logo=edit.logo.ifBlank {c.logo},category=edit.category.ifBlank {c.category})}
    fun signalsFor(id:String)=signals.filter {it.channelId==id && sources.any {s->s.id==it.sourceId && s.enabled}}
    fun visible(query:String="",source:String=preferences.sourceFilter,group:String=preferences.categoryFilter):List<Channel> {
        val active=sources.filter {it.enabled && (source.isBlank() || it.id==source)}.map {it.id}.toSet()
        val ids=signals.filter {it.sourceId in active}.map {it.channelId}.toSet()
        val needle=folded(query)
        return channels.asSequence().filter {it.id in ids}.map(::display).filter {group.isBlank() || it.category==group}.map {it to folded(it.name)}.filter {it.second.contains(needle)}.sortedBy {it.second}.map {it.first}.toList()
    }
}
