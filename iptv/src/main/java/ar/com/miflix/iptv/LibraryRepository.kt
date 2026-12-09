package ar.com.miflix.iptv

import com.google.gson.Gson
import com.google.gson.JsonParser
import java.io.File
import java.time.Instant

interface LibraryStore {fun read():String?;fun write(raw:String)}
class DiskLibraryStore(private val file:File):LibraryStore {
    override fun read()=file.takeIf {it.exists()}?.readText()
    override fun write(raw:String) {file.parentFile?.mkdirs();val tmp=File(file.path+".new");java.io.FileOutputStream(tmp).use {it.write(raw.toByteArray());it.fd.sync()};java.nio.file.Files.move(tmp.toPath(),file.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE)}
}
class LibraryRepository(private val store:LibraryStore) {
    private val gson=Gson()
    var error="";private set
    @Volatile var library:Library=try {store.read()?.let {raw->val root=JsonParser.parseString(raw).asJsonObject;require(root.get("version")?.asInt==1);listOf("sources","channels","signals").forEach {require(root.get(it)?.isJsonArray==true)};require(root.get("corrections")?.isJsonObject==true && root.get("preferences")?.isJsonObject==true);gson.fromJson(raw,Library::class.java).also(::validate)} ?: Library()} catch(_:Exception) {error="No se pudo leer la biblioteca local. Se conserva el archivo sin sobrescribir. No borres los datos.";Library()};private set
    private fun validate(l:Library) {
        require(l.version==1 && l.sources.size<=20 && l.sources.map {it.id}.distinct().size==l.sources.size)
        require(l.signals.size<=50000 && l.channels.map {it.id}.distinct().size==l.channels.size)
        val sources=l.sources.map {it.id}.toSet();val channels=l.channels.map {it.id}.toSet()
        require(l.signals.all {it.id.isNotBlank() && it.sourceId in sources && it.channelId in channels && it.entry.name.isNotBlank() && listOf(it.entry.name,it.entry.tvgId,it.entry.tvgName,it.entry.logo,it.entry.group,it.entry.country,it.entry.quality).all {v->v.length<=8192} && SafeNetwork.valid(it.entry.url,false)})
        require(l.signals.map {it.id}.distinct().size==l.signals.size)
        require(l.sources.all {it.id.isNotBlank() && it.name.isNotBlank() && it.entries.size<=MAX_CHANNELS && (it.location.isBlank() || SafeNetwork.valid(it.location,true))})
        require(l.channels.all {it.id.isNotBlank() && it.name.isNotBlank() && it.category in categories && it.directoryId.length<=500 && it.country.length<=2 && it.epgId.length<=500 && (it.directoryLogo.isBlank() || SafeNetwork.valid(it.directoryLogo,true)) && (it.logo.isBlank() || SafeNetwork.valid(it.logo,true))})
        require(l.corrections.values.all {it.name.length<=250 && (it.logo.isBlank() || SafeNetwork.valid(it.logo,true)) && (it.category.isBlank() || it.category in categories)})
    }
    @Synchronized private fun commit(next:Library) {check(error.isBlank()) {error};validate(next);val raw=gson.toJson(next);require(raw.toByteArray().size<=64*1024*1024) {"La biblioteca supera 64 MiB."};store.write(raw);library=next}
    fun replace(source:Source,entries:List<Entry>,directory:Directory) {
        require(entries.isNotEmpty() && entries.size<=MAX_CHANNELS)
        val old=library;require(old.sources.any {it.id==source.id} || old.sources.size<20) {"Máximo 20 listas."}
        val updated=source.copy(entries=entries,updated=Instant.now().toString(),error="")
        val sources=if(old.sources.any {it.id==source.id}) old.sources.map {if(it.id==source.id) updated else it} else old.sources+updated
        val previous=old.signals.filter {it.sourceId==source.id}
        val previousAliases=previous.groupBy {it.entry.alias()}
        val previousEntries=previous.groupBy {it.entry}
        val previousUrls=previous.groupBy {it.entry.alias() to it.entry.url}
        val previousUniqueChannel=previousAliases.mapValues {(_,rows)->rows.map {it.channelId}.distinct().singleOrNull()}
        val newAliases=entries.groupBy {it.alias()}
        val explicitAliases=newAliases.filterValues {rows->rows.first().tvgId.isNotBlank() && rows.first().tvgId!="0" && rows.map {matchName(it.tvgName.ifBlank {it.name})}.distinct().size==1}.keys
        val channels=old.channels.associateBy {it.id}.toMutableMap()
        val usedPrior=mutableSetOf<String>()
        val usedLocal=mutableMapOf<String,String>();val signals=mutableListOf<Signal>()
        entries.forEach {e->
            val known=directory.identify(e)
            val alias=e.alias()
            val prior=previousEntries[e]?.firstOrNull {it.id !in usedPrior} ?: previousUrls[alias to e.url]?.firstOrNull {it.id !in usedPrior} ?:
                previousAliases[alias]?.singleOrNull()?.takeIf {it.id !in usedPrior && newAliases[alias]?.size==1}
            prior?.let {usedPrior.add(it.id)}
            // Once a local channel has corrections, keep its identity rather than silently promoting it.
            val preserve=prior?.channelId?.takeIf {it in old.corrections}
            val explicit=alias in explicitAliases
            val localGroup=if(explicit) usedLocal[alias] ?: previousUniqueChannel[alias] else null
            val id=preserve ?: known?.let {"iptv-org:${it.id}"} ?: prior?.channelId ?: localGroup ?: "local:${newId()}"
            if(explicit) usedLocal[alias]=id
            val priorChannel=channels[id]
            val country=known?.country ?: e.country.ifBlank {priorChannel?.country.orEmpty()}
            val group=if(e.group.isNotBlank()) category(e.group) else known?.categories?.firstOrNull()?.let(::category) ?: priorChannel?.category ?: "Otros"
            channels[id]=Channel(id,e.name,known?.id ?: priorChannel?.directoryId.orEmpty(),e.logo.ifBlank {priorChannel?.logo.orEmpty().ifBlank {known?.logo.orEmpty()}},group,country,known==null && !id.startsWith("iptv-org:"),e.tvgId.ifBlank {priorChannel?.epgId.orEmpty()},known?.logo ?: priorChannel?.directoryLogo.orEmpty())
            val signalId=prior?.id ?: newId()
            signals.add(Signal(signalId,id,source.id,e))
        }
        val allSignals=old.signals.filter {it.sourceId!=source.id}+signals
        val live=allSignals.map {it.channelId}.toSet()
        // Retain orphaned corrected identities for recovery; never reassign them to approximate matches.
        commit(old.copy(sources=sources,signals=allSignals,channels=channels.values.filter {it.id in live || it.id in old.corrections}))
    }
    fun rename(id:String,name:String) {require(name.isNotBlank() && name.length<=100);commit(library.copy(sources=library.sources.map {if(it.id==id) it.copy(name=name.trim()) else it}))}
    fun enable(id:String,enabled:Boolean) {commit(library.copy(sources=library.sources.map {if(it.id==id) it.copy(enabled=enabled) else it}))}
    fun allowHttp(id:String,allowed:Boolean) {commit(library.copy(sources=library.sources.map {if(it.id==id) it.copy(allowHttp=allowed) else it}))}
    fun remove(id:String) {val old=library;val signals=old.signals.filter {it.sourceId!=id};val active=signals.map {it.channelId}.toSet();commit(old.copy(sources=old.sources.filter {it.id!=id},signals=signals,channels=old.channels.filter {it.id in active || it.id in old.corrections},preferences=old.preferences.copy(sourceFilter=old.preferences.sourceFilter.takeUnless {it==id}.orEmpty())))}
    fun correction(id:String,edit:Correction) {require(library.channels.any {it.id==id});commit(library.copy(corrections=library.corrections+(id to edit)))}
    fun preferences(value:Preferences) {commit(library.copy(preferences=value))}
    fun noteError(id:String,message:String) {commit(library.copy(sources=library.sources.map {if(it.id==id) it.copy(error=message) else it}))}
}
