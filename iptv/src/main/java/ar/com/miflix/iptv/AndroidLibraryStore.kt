package ar.com.miflix.iptv

import android.util.AtomicFile
import java.io.File

class AndroidLibraryStore(file:File):LibraryStore {
    private val atomic=AtomicFile(file)
    private val lock=locks.getOrPut(file.canonicalPath) {Any()}
    companion object {private val locks=java.util.concurrent.ConcurrentHashMap<String,Any>()}
    override fun read():String?=synchronized(lock) {try {atomic.openRead().use {SafeNetwork.bounded(it,64*1024*1024).toString(Charsets.UTF_8)}} catch(_:java.io.FileNotFoundException) {null}}
    override fun write(raw:String):Unit=synchronized(lock) {
        val out=atomic.startWrite()
        try {out.write(raw.toByteArray(Charsets.UTF_8));atomic.finishWrite(out)} catch(e:Exception) {atomic.failWrite(out);throw e}
    }
}
