import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeViewport
import org.jetbrains.skia.*
import org.jetbrains.skia.webext.installPixelsFromArrayBuffer
import org.jetbrains.skiko.pushTexture
import org.jetbrains.skiko.wasm.awaitSkiko
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toInt8Array
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.*
import kotlinx.browser.document
import kotlinx.coroutines.suspendCancellableCoroutine

// ---- JS glue -------------------------------------------------------------------------------------------------------
private fun now(): Double = js("performance.now()")
private fun log(s: String): Unit = js("{ (globalThis.__out = globalThis.__out || []).push(s); console.log(s); }")
private fun markDone(): Unit = js("{ globalThis.__done = true; }")
private fun decode(url: String, w: Int, h: Int): Promise<JsAny> =
    js("fetch(url).then(r => r.blob()).then(b => createImageBitmap(b, { resizeWidth: w, resizeHeight: h, resizeQuality: 'high', premultiplyAlpha: 'premultiply' }))")
/** The context that Skia uses, and only while it is current. */
private fun currentGl(skiko: JsAny): JsAny? = js("(skiko.GL && skiko.GL.currentContext) ? skiko.GL.currentContext.GLctx : null")
private fun keysOf(skiko: JsAny): String = js("Object.keys(skiko).join(',')")
private fun upload(gl: JsAny, bmp: JsAny): JsAny = js("""{
    const t = gl.createTexture();
    const prev = gl.getParameter(gl.TEXTURE_BINDING_2D);
    gl.bindTexture(gl.TEXTURE_2D, t);
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, bmp);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    gl.bindTexture(gl.TEXTURE_2D, prev);
    return t;
}""")
private suspend fun <T : JsAny> Promise<T>.awaitIt(): T = suspendCancellableCoroutine { c ->
    then(onFulfilled = { c.resume(it); null }, onRejected = { c.resumeWithException(RuntimeException("js: $it")); null })
}

// ---- The spike -----------------------------------------------------------------------------------------------------
private const val W = 1920
private const val H = 1080

@Composable
private fun App() {
    var rasterImage by remember { mutableStateOf<Image?>(null) }
    var browserBitmap by remember { mutableStateOf<JsAny?>(null) }
    var skiko by remember { mutableStateOf<JsAny?>(null) }
    val gpu = remember { arrayOfNulls<Image>(1) }
    val info = remember { ImageInfo(W, H, ColorType.RGBA_8888, ColorAlphaType.PREMUL) }

    LaunchedEffect(Unit) {
        val module = awaitSkiko.unsafeCast<Promise<JsAny>>().awaitIt()
        skiko = module
        log("skiko keys: " + keysOf(module))
        val pixels = ByteArray(W * H * 4) { i -> if (i % 4 == 3) -1 else (i / 4 % W * 255 / W).toByte() }
        repeat(5) { round ->
            val a = Bitmap(); var t = now()
            a.installPixels(info, pixels, W * 4)
            log("A installPixels(ByteArray) round=$round ms=${now() - t}"); a.close()
            val b = Bitmap(); t = now()
            val buffer = pixels.toInt8Array().buffer
            val t2 = now()
            b.installPixelsFromArrayBuffer(info, buffer, W * 4)
            log("B toInt8Array ms=${t2 - t} installPixelsFromArrayBuffer ms=${now() - t2}")
            b.setImmutable(); if (round == 4) rasterImage = Image.makeFromBitmap(b) else b.close()
        }
        var t = now()
        val bmp = decode("photo.jpg", W, H).awaitIt()
        log("C createImageBitmap wall ms=${now() - t}")
        browserBitmap = bmp
    }

    Column {
        Canvas(Modifier.size(480.dp, 270.dp)) {
            val image = rasterImage ?: return@Canvas
            drawIntoCanvas { it.nativeCanvas.drawImageRect(image, Rect.makeWH(size.width, size.height)) }
        }
        Canvas(Modifier.size(480.dp, 270.dp)) {
            val bmp = browserBitmap ?: return@Canvas
            val module = skiko ?: return@Canvas
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val image = gpu[0] ?: run {
                    val context = native.recordingContext
                    val gl = currentGl(module)
                    log("C in draw: recordingContext=${context != null} gl=${gl != null}")
                    if (context == null || gl == null) return@drawIntoCanvas
                    val t = now()
                    val id = pushTexture(upload(gl, bmp))
                    context.resetGLAll()
                    val backend = BackendTexture.makeGL(W, H, false, id, 0x0DE1, 0x8058)
                    val made = Image.adoptTextureFrom(context, backend, SurfaceOrigin.TOP_LEFT, ColorType.RGBA_8888, ColorAlphaType.PREMUL)
                    log("C upload+adopt on the main thread ms=${now() - t}")
                    gpu[0] = made
                    markDone()
                    made
                }
                native.drawImageRect(image, Rect.makeWH(size.width, size.height))
            }
        }
    }
}

fun main() {
    ComposeViewport(document.body!!) { App() }
}
