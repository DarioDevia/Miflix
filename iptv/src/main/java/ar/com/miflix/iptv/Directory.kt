package ar.com.miflix.iptv

import com.google.gson.*
import com.google.gson.stream.JsonReader
import java.io.StringReader

const val DIRECTORY_CHANNELS="https://iptv-org.github.io/api/channels.json"
const val DIRECTORY_FEEDS="https://iptv-org.github.io/api/feeds.json"
const val DIRECTORY_LOGOS="https://iptv-org.github.io/api/logos.json"
const val PUBLIC_ARGENTINA="https://iptv-org.github.io/iptv/countries/ar.m3u"
data class DirectoryChannel(val id:String,val name:String,val aliases:List<String>,val country:String,val categories:List<String>,val logo:String="")
class Directory(val channels:List<DirectoryChannel> = emptyList(),val feeds:Map<String,String> = emptyMap()) {
    private val ids=channels.associateBy {it.id}
    private val names=buildMap<String,MutableList<DirectoryChannel>> {channels.forEach {c->(listOf(c.name)+c.aliases).map(::matchName).distinct().forEach {n->getOrPut(n){mutableListOf()}.add(c)}}}
    fun identify(e:Entry):DirectoryChannel? {
        (ids[e.tvgId] ?: feeds[e.tvgId]?.let {ids[it]})?.let {return if(!e.countryDeclared || e.country.isBlank() || it.country.equals(e.country,true)) it else null}
        // Unknown explicit provider IDs remain scoped locally unless a unique name+country resolves them.
        val candidates=(names[matchName(e.tvgName.ifBlank {e.name})].orEmpty()).filter {e.country.isBlank() || it.country.equals(e.country,true)}.distinctBy {it.id}
        return candidates.singleOrNull()
    }
    companion object {
        @JvmOverloads fun parse(channelBytes:ByteArray,logoBytes:ByteArray,feedBytes:ByteArray="[]".toByteArray()):Directory {
            val channels=mutableListOf<DirectoryChannel>();val logos=linkedMapOf<String,String>()
            fun rows(bytes:ByteArray,limit:Int,action:(JsonObject)->Unit) {
                require(bytes.size<=32*1024*1024) {"Directorio demasiado grande."}
                JsonReader(StringReader(bytes.toString(Charsets.UTF_8))).use {r->
                    r.beginArray();var count=0
                    while(r.hasNext()) {require(++count<=limit);val row=JsonParser.parseReader(r);require(row.isJsonObject);action(row.asJsonObject)}
                    r.endArray();require(r.peek()==com.google.gson.stream.JsonToken.END_DOCUMENT)
                }
            }
            fun JsonObject.s(k:String)=get(k)?.takeIf {it.isJsonPrimitive}?.asString.orEmpty()
            fun JsonObject.strings(k:String)=get(k)?.takeIf {it.isJsonArray}?.asJsonArray?.mapNotNull {it.takeIf {v->v.isJsonPrimitive}?.asString}.orEmpty()
            rows(logoBytes,100000) {o->val url=o.s("url");val id=o.s("channel");if(id.isNotBlank() && SafeNetwork.valid(url,true) && o.s("in_use")!="false" && o.get("feed")?.isJsonNull!=false) logos.putIfAbsent(id,url)}
            rows(channelBytes,100000) {o->val id=o.s("id");val name=o.s("name");require(id.isNotBlank() && name.isNotBlank());channels.add(DirectoryChannel(id,name,o.strings("alt_names"),o.s("country"),o.strings("categories"),logos[id].orEmpty()))}
            require(channels.isNotEmpty() && channels.distinctBy {it.id}.size==channels.size)
            val ids=channels.map {it.id}.toSet();val feeds=linkedMapOf<String,String>()
            rows(feedBytes,100000) {o->val channel=o.s("channel");val id=o.s("id");require(channel in ids && id.isNotBlank());val key="$channel@$id";require(!feeds.containsKey(key));feeds[key]=channel}
            return Directory(channels,feeds)
        }
    }
}
