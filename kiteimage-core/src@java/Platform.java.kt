package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.KiteImageModule
import io.github.yuroyami.kiteimage.KiteImageModules
import java.io.File
import java.lang.ref.WeakReference
import java.net.InetAddress
import java.util.ServiceLoader
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal actual class WeakRef<T : Any> actual constructor(value: T) {
    private val reference = WeakReference(value)
    actual fun get(): T? = reference.get()
}

internal actual val ioContext: CoroutineContext = Dispatchers.IO
internal actual val isWeb: Boolean = false
internal actual fun fileStamp(path: String): String? = File(path).takeIf { it.isFile }?.let { "${it.lastModified()}-${it.length()}" }

internal actual suspend fun addressesOf(host: String): List<String> = runInterruptible(Dispatchers.IO) {
    try { InetAddress.getAllByName(host.trim('[', ']')).mapNotNull { it.hostAddress } } catch (_: java.io.IOException) { emptyList() }
}

internal actual fun findModules() {
    ServiceLoader.load(KiteImageModule::class.java, KiteImageModule::class.java.classLoader).forEach { KiteImageModules.register(it.javaClass.name, it) }
}

internal actual fun freeBytes(path: String): Long? =
    generateSequence(File(path)) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace?.takeIf { it > 0 }
