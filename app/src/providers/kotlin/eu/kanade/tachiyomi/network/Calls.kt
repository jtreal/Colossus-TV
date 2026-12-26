package eu.kanade.tachiyomi.network

import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import kotlin.coroutines.resumeWithException

suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { cont.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, value, _ -> value.close() }
        }
    })
}

suspend fun Call.awaitSuccess(): Response {
    val result = await()
    if (result.isSuccessful) return result
    result.close()
    throw IOException("Provider returned HTTP ${result.code}")
}
