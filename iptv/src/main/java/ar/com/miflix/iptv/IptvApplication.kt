package ar.com.miflix.iptv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import java.io.File

class IptvApplication:Application(),ImageLoaderFactory {
    override fun newImageLoader()=ImageLoader.Builder(this).okHttpClient(SafeNetwork.client())
        .memoryCache {MemoryCache.Builder(this).maxSizeBytes(16*1024*1024).build()}
        .diskCache {DiskCache.Builder().directory(File(cacheDir,"iptv-logos")).maxSizeBytes(50L*1024*1024).build()}.build()
}
