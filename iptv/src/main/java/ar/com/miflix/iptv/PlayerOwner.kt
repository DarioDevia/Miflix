package ar.com.miflix.iptv

/** Owns exactly one releasable player. Replacement and exit always release the previous one. */
internal class PlayerOwner<T>(private val release:(T)->Unit) {
    private var current:T?=null
    fun replace(create:()->T):T {close();return create().also {current=it}}
    fun close() {val old=current;current=null;old?.let(release)}
}
