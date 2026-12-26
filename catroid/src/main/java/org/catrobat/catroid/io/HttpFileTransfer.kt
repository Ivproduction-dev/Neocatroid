package org.catrobat.catroid.io

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.catrobat.catroid.utils.FileMetaDataExtractor
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection.HTTP_OK
import java.util.concurrent.TimeUnit
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal suspend fun <T> Call.readResponse(read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
    // Disconnection can close a socket on the caller of Job.cancel(), often the GL thread.
    continuation.invokeOnCancellation { Dispatchers.IO.dispatch(EmptyCoroutineContext) { cancel() } }
    if (!continuation.isActive) return@suspendCancellableCoroutine
    try {
        continuation.resume(execute().use(read))
    } catch (error: Exception) {
        continuation.resumeWithException(error)
    }
}

internal class HttpStatusException(val status: Int) : IOException("HTTP $status")

internal object HttpFileTransfer {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val dependencies = client.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    enum class Destination { DEPENDENCY, DOWNLOADS, LEGACY }

    suspend fun download(
        url: String,
        destination: File,
        kind: Destination,
        job: Job,
        report: ((Int, Int) -> Unit)? = null
    ) {
        val request = Request.Builder().url(url.toHttpUrl()).apply {
            if (kind == Destination.LEGACY) header("User-Agent", "Mozilla/5.0")
        }.build()
        val http = if (kind == Destination.DEPENDENCY) dependencies else client
        http.newCall(request).readResponse { response ->
            val code = response.code
            report?.invoke(code, 0)
            if (!response.isSuccessful || (kind != Destination.DOWNLOADS && code != HTTP_OK)) {
                throw HttpStatusException(code)
            }
            val body = response.body ?: throw IOException("Missing HTTP response body")
            write(destination, body.byteStream(), job, body.contentLength()) { percent ->
                report?.invoke(code, percent)
            }
        }
    }

    fun write(
        destination: File,
        input: InputStream,
        job: Job,
        length: Long,
        progress: (Int) -> Unit = {}
    ) {
        job.ensureActive()
        val directory = destination.absoluteFile.parentFile ?: throw IOException("Missing target directory")
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("Cannot create $directory")
        val temp = File.createTempFile("download-", ".part", directory)
        try {
            var total = 0L
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            temp.outputStream().use { output ->
                while (true) {
                    job.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    total += count
                    if (length > 0L) progress((total * 100L / length).toInt())
                }
            }
            if (length >= 0L && total != length) throw IOException("Incomplete HTTP response")
            job.ensureActive()
            if (!FileMetaDataExtractor.moveFileAtomically(temp, destination)) {
                throw IOException("Failed to replace $destination")
            }
        } finally {
            temp.delete()
        }
    }
}
