package ar.com.miflix.iptv

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.*
import com.google.gson.Gson
import kotlinx.coroutines.*
import java.io.File

data class DirectoryCache(val fetchedAt:Long=0,val channels:List<DirectoryChannel> = emptyList(),val feeds:Map<String,String> = emptyMap())
class IptvModel(app:Application):AndroidViewModel(app) {
    private lateinit var repo:LibraryRepository
    var library by mutableStateOf(Library());private set
    var busy by mutableStateOf(true);private set
    var message by mutableStateOf("Abriendo biblioteca…");private set
    var directoryNotice by mutableStateOf("");private set
    var query by mutableStateOf("")
    var page by mutableStateOf("home")
    var selected by mutableStateOf<Channel?>(null)
    var playing by mutableStateOf<Signal?>(null)
    private val directoryStore=AndroidLibraryStore(File(app.noBackupFilesDir,"directory-cache.json"))
    private var directory=Directory()
    private var directoryTime=0L
    private var initialized=false
    private var task:Job?=null
    private val fetcher=Fetcher()
    init {viewModelScope.launch {
        try {
            val loaded=withContext(Dispatchers.IO) {
                val repository=LibraryRepository(AndroidLibraryStore(File(app.noBackupFilesDir,"iptv-library.json")))
                try {directoryStore.read()?.let {val d=Gson().fromJson(it,DirectoryCache::class.java);require(d.channels.size<=100000 && d.channels.all {c->c.id.isNotBlank() && c.name.isNotBlank() && (c.logo.isBlank() || SafeNetwork.valid(c.logo,true))});val ids=d.channels.map {it.id}.toSet();require(d.feeds.size<=100000 && d.feeds.values.all {id->id in ids});directory=Directory(d.channels,d.feeds);directoryTime=d.fetchedAt}} catch(_:Exception) {directory=Directory()}
                repository
            }
            repo=loaded;library=repo.library;initialized=true;message=repo.error
        } catch(_:Exception) {message="No se pudo abrir la biblioteca local. No se modificaron tus archivos."}
        finally {busy=false}
    }}
    private suspend fun directory(force:Boolean=false):Directory {
        if(!force && directory.channels.isNotEmpty() && System.currentTimeMillis()-directoryTime<7*24*60*60*1000L) return directory
        return try {
            val updated=withContext(Dispatchers.IO) {
                val fetch=fetcher;val channels=fetch.get(DIRECTORY_CHANNELS,32*1024*1024);val logos=fetch.get(DIRECTORY_LOGOS,32*1024*1024);val feeds=fetch.get(DIRECTORY_FEEDS,32*1024*1024)
                Directory.parse(channels,logos,feeds).also {directoryStore.write(Gson().toJson(DirectoryCache(System.currentTimeMillis(),it.channels,it.feeds)))}
            }
            directory=updated;directoryTime=System.currentTimeMillis();directoryNotice="Directorio IPTV-org disponible. Identificación conservadora; logos bajo sus respectivos derechos.";updated
        } catch(e:CancellationException) {throw e}
        catch(_:Exception) {directoryNotice="El directorio no respondió. Se usa la caché disponible o identidades provisionales; las listas siguen funcionando.";directory}
    }
    private fun run(messageStart:String,action:suspend ()->Unit) {
        if(busy || !initialized) return
        fetcher.reset();busy=true;message=messageStart
        task=viewModelScope.launch {
            try {action();library=repo.library;message="Listo. Los cambios se guardaron en este dispositivo."}
            catch(e:CancellationException) {library=repo.library;message="Operación cancelada. Se conserva la última biblioteca completa.";throw e}
            catch(e:Exception) {message=when(e) {is IllegalArgumentException,is IllegalStateException->e.message ?: "No se pudo completar la operación.";else->"No se pudo guardar o importar. Se conserva la biblioteca anterior."};library=repo.library}
            finally {busy=false}
        }
    }
    fun cancel() {task?.cancel();fetcher.cancel()}
    override fun onCleared() {fetcher.cancel();super.onCleared()}
    fun importUrl(name:String,url:String,country:String="") {
        run("Importando lista y consultando identificación…") {
            require(name.trim().isNotBlank() && name.length<=100) {"Ingresá un nombre de lista (hasta 100 caracteres)."}
            val entries=withContext(Dispatchers.IO) {parse(fetcher.get(url.trim()),country.trim())}
            val d=directory();ensureActiveContext()
            withContext(Dispatchers.IO) {repo.replace(Source(name=name.trim(),location=url.trim(),country=country.trim().uppercase(),importSummary=entries.summary),entries.entries,d)}
        }
    }
    fun importFile(uri:Uri,sourceId:String?=null) {
        run("Leyendo archivo e identificando canales…") {
            val source=library.sources.find {it.id==sourceId} ?: Source(name="Lista importada")
            val entries=withContext(Dispatchers.IO) {getApplication<Application>().contentResolver.openInputStream(uri)?.use {parse(SafeNetwork.bounded(it,MAX_BYTES),source.country)} ?: error("No se pudo abrir el archivo seleccionado.")}
            val d=directory();ensureActiveContext();withContext(Dispatchers.IO) {repo.replace(source.copy(importSummary=entries.summary),entries.entries,d)}
        }
    }
    fun update(source:Source) {
        run("Actualizando ${source.name}…") {
            try {
                val entries=withContext(Dispatchers.IO) {parse(fetcher.get(source.location),source.country)}
                val d=directory();ensureActiveContext();withContext(Dispatchers.IO) {repo.replace(source.copy(importSummary=entries.summary),entries.entries,d)}
            } catch(e:CancellationException) {throw e}
            catch(e:Exception) {
                withContext(Dispatchers.IO) {repo.noteError(source.id,"Falló la actualización. Se conserva la última lista válida.")}
                throw e
            }
        }
    }
    fun editSource(id:String,name:String) = run("Guardando nombre…") {withContext(Dispatchers.IO) {repo.rename(id,name)}}
    fun enable(id:String,value:Boolean)=run("Guardando lista…") {withContext(Dispatchers.IO) {repo.enable(id,value)}}
    fun allowHttp(id:String,value:Boolean)=run("Guardando permiso HTTP…") {withContext(Dispatchers.IO) {repo.allowHttp(id,value)}}
    fun remove(id:String)=run("Eliminando sólo esta lista…") {withContext(Dispatchers.IO) {repo.remove(id)}}
    fun editChannel(id:String,edit:Correction)=run("Conservando corrección manual…") {withContext(Dispatchers.IO) {repo.correction(id,edit)}}
    fun filter(source:String=library.preferences.sourceFilter,category:String=library.preferences.categoryFilter)=run("Aplicando filtro…") {withContext(Dispatchers.IO) {repo.preferences(Preferences(source,category))}}
    private suspend fun ensureActiveContext() {currentCoroutineContext().ensureActive()}
    private suspend fun parse(bytes:ByteArray,country:String):ParsedPlaylist {
        val job=currentCoroutineContext()[Job]
        return M3u.parseReport(bytes,country) {job?.isActive==false}
    }

}
