package app.busarrivals.data.source

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Network calls are blocking, and a bad connection can hold each one for its whole timeout. Giving them a bounded slice of the IO
 * pool means a burst of slow requests can never take every thread and starve DataStore or anything else that needs one.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
val NetworkDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO.limitedParallelism(8)

class HttpStatusException(val code: Int, url: String) : IOException("HTTP $code for $url")

/** What the repositories need from the network: a GET that returns the body or throws. Faked in tests. */
fun interface Net {
    suspend fun get(url: String): String

    /** A binary body. Fakes get this for free from [get]; [Http] reads the bytes directly. */
    suspend fun bytes(url: String): ByteArray = get(url).toByteArray(Charsets.ISO_8859_1)
}

class Http(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build(),
) : Net {
    // Blocking call on IO; callTimeout bounds it, and coroutine cancellation is honoured between requests.
    override suspend fun get(url: String): String = withContext(NetworkDispatcher) {
        val req = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", "BusArrivals/1.0").build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw HttpStatusException(r.code, url)
            r.body?.string() ?: throw IOException("Empty body from $url")
        }
    }

    override suspend fun bytes(url: String): ByteArray = withContext(NetworkDispatcher) {
        val req = Request.Builder().url(url).header("User-Agent", "BusArrivals/1.0").build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw HttpStatusException(r.code, url)
            r.body?.bytes() ?: throw IOException("Empty body from $url")
        }
    }
}
