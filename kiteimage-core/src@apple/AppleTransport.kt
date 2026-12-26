@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.HttpHeaders
import io.github.yuroyami.kiteimage.HttpRequest
import io.github.yuroyami.kiteimage.HttpResponse
import io.github.yuroyami.kiteimage.HttpTransport
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionResponseDisposition
import platform.Foundation.NSURLSessionTask
import platform.Foundation.create
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.addValue
import platform.darwin.NSObject

/** `NSURLSession`, without its own cache, because the loader has one. */
internal object AppleTransport : HttpTransport {
    private val delegate = Delegate()
    private val session by lazy {
        val configuration = NSURLSessionConfiguration.defaultSessionConfiguration
        configuration.URLCache = null
        configuration.HTTPCookieStorage = null
        // The loader has its own limit for each host.
        configuration.HTTPMaximumConnectionsPerHost = 8
        NSURLSession.sessionWithConfiguration(configuration, delegate, null)
    }

    override suspend fun <T> execute(request: HttpRequest, use: suspend (HttpResponse) -> T): T {
        val url = NSURL.URLWithString(request.url) ?: throw IllegalArgumentException("This is no valid address.")
        val wanted = NSMutableURLRequest.requestWithURL(url)
        wanted.setHTTPMethod(request.method)
        request.headers.toList().forEach { (name, value) -> wanted.addValue(value, forHTTPHeaderField = name) }
        request.body?.let { body -> wanted.setHTTPBody(memScoped { NSData.create(bytes = allocArrayOf(body), length = body.size.toULong()) }) }
        val task = session.dataTaskWithRequest(wanted)
        val transfer = Transfer()
        delegate.add(task, transfer)
        try {
            task.resume()
            return use(Response(transfer.head.await(), request.url, transfer))
        } finally {
            delegate.remove(task)
            task.cancel()
        }
    }

    private class Transfer {
        val head = CompletableDeferred<NSHTTPURLResponse>()
        val chunks = Channel<ByteArray>(Channel.UNLIMITED)
    }

    private class Response(head: NSHTTPURLResponse, asked: String, private val transfer: Transfer) : HttpResponse {
        override val status: Int = head.statusCode.toInt()
        override val headers: HttpHeaders = HttpHeaders.of(head.allHeaderFields.map { (name, value) -> name.toString() to value.toString() })
        override val url: String = head.URL?.absoluteString ?: asked
        private var chunk = ByteArray(0)
        private var position = 0

        override suspend fun read(into: ByteArray, offset: Int, length: Int): Int {
            while (position == chunk.size) {
                val next = transfer.chunks.receiveCatching()
                next.exceptionOrNull()?.let { throw it }
                chunk = next.getOrNull() ?: return -1
                position = 0
            }
            val count = minOf(length, chunk.size - position)
            chunk.copyInto(into, offset, position, position + count)
            position += count
            return count
        }
    }

    private class Delegate : NSObject(), NSURLSessionDataDelegateProtocol {
        private val lock = SynchronizedObject()
        private val running = HashMap<ULong, Transfer>()

        fun add(task: NSURLSessionTask, transfer: Transfer): Unit = synchronized(lock) { running[task.taskIdentifier.toULong()] = transfer }
        fun remove(task: NSURLSessionTask): Unit = synchronized(lock) { running.remove(task.taskIdentifier.toULong()) }
        private fun of(task: NSURLSessionTask) = synchronized(lock) { running[task.taskIdentifier.toULong()] }

        override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveResponse: NSURLResponse, completionHandler: (NSURLSessionResponseDisposition) -> Unit) {
            val head = didReceiveResponse as? NSHTTPURLResponse
            if (head != null) of(dataTask)?.head?.complete(head)
            completionHandler(NSURLSessionResponseAllow)
        }

        override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) {
            of(dataTask)?.chunks?.trySend(didReceiveData.toByteArray())
        }

        override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
            val transfer = of(task) ?: return
            val error = didCompleteWithError?.let { IllegalStateException(it.localizedDescription) }
            transfer.head.completeExceptionally(error ?: IllegalStateException("The server sent no HTTP answer."))
            transfer.chunks.close(error)
        }

        /** Without a new request, the answer with the redirect itself arrives, and the loader follows it. */
        override fun URLSession(session: NSURLSession, task: NSURLSessionTask, willPerformHTTPRedirection: NSHTTPURLResponse, newRequest: NSURLRequest, completionHandler: (NSURLRequest?) -> Unit) {
            completionHandler(null)
        }
    }
}
