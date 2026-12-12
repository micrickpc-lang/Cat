package dev.cat.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal object SiteIcons {
    private const val maxBytes = 128 * 1024
    private const val maxDimension = 1024
    private const val targetDimension = 48
    private val decoder by lazy {
        ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS, ArrayBlockingQueue(4)).apply {
            allowCoreThreadTimeOut(true)
        }
    }
    private val main by lazy { Handler(Looper.getMainLooper()) }

    fun addressFor(page: String): String? {
        if (!HttpsAddress.permitsNavigation(page)) return null
        val origin = URI.create(page)
        return URI("https", null, origin.host, origin.port, "/favicon.ico", null, null).toASCIIString()
    }

    @SuppressLint("WrongConstant") // GeckoView documents bitmask flags but its IntDef omits flag = true.
    fun load(runtime: GeckoRuntime, address: String, onLoaded: (Bitmap) -> Unit) {
        val request = WebRequest.Builder(address)
            .cacheMode(WebRequest.CACHE_MODE_NO_STORE)
            .header("Accept", "image/avif,image/webp,image/png,image/*")
            .build()
        val flags = GeckoWebExecutor.FETCH_FLAGS_ANONYMOUS or GeckoWebExecutor.FETCH_FLAGS_PRIVATE or
            GeckoWebExecutor.FETCH_FLAGS_NO_REDIRECTS
        GeckoWebExecutor(runtime).fetch(request, flags).accept({ response ->
            val body = response?.body ?: return@accept
            if (response.statusCode != 200) {
                close(body)
                return@accept
            }
            response.setReadTimeoutMillis(2_000)
            try {
                decoder.execute {
                    val bitmap = try {
                        body.use(::decode)
                    } catch (_: IOException) {
                        null
                    }
                    if (bitmap != null) main.post { onLoaded(bitmap) }
                }
            } catch (_: RejectedExecutionException) {
                close(body)
            }
        }, { /* Keep the native fallback if the server has no usable icon. */ })
    }

    private fun close(body: InputStream) {
        try {
            body.close()
        } catch (_: IOException) {
            // The network stream is already unavailable.
        }
    }

    private fun decode(body: InputStream): Bitmap? {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = body.read(buffer)
            if (count < 0) break
            if (bytes.size() + count > maxBytes) return null
            bytes.write(buffer, 0, count)
        }
        val data = bytes.toByteArray()
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        val largerSide = maxOf(options.outWidth, options.outHeight)
        if (options.outWidth < 1 || options.outHeight < 1 || largerSide > maxDimension) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = Integer.highestOneBit((largerSide / targetDimension).coerceAtLeast(1))
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)
    }
}
