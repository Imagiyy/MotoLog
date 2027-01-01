package com.abrar.motolog.data.routing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Lightweight abstraction over HTTP networking.
 * Enables easy mock testing and prevents tight coupling to a specific HTTP client.
 */
interface HttpTransport {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResponse

    /**
     * POSTs [form] as `application/x-www-form-urlencoded`. Used for Overpass queries, which are
     * too long for a URL. Transports that don't support it fail, so callers fail quietly.
     */
    suspend fun postForm(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String> = emptyMap()
    ): HttpResponse = throw UnsupportedOperationException("POST is not supported by this transport")
}

data class HttpResponse(
    val statusCode: Int,
    val body: String
)

/**
 * Standard Android/JVM HTTP transport using [HttpURLConnection].
 * Zero extra dependencies, fully asynchronous on [Dispatchers.IO], with timeout and size bounds.
 */
@Singleton
class DefaultHttpTransport @Inject constructor() : HttpTransport {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        /** Overpass may take up to its own 25 s server timeout to answer. */
        private const val POST_READ_TIMEOUT_MS = 30_000
        private const val MAX_RESPONSE_BYTES = 5 * 1024 * 1024 // 5 MB
    }

    override suspend fun get(url: String, headers: Map<String, String>): HttpResponse =
        execute(url, headers, formBody = null, readTimeoutMs = READ_TIMEOUT_MS)

    override suspend fun postForm(
        url: String,
        form: Map<String, String>,
        headers: Map<String, String>
    ): HttpResponse {
        val body = form.entries.joinToString("&") { (k, v) ->
            URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
        }
        return execute(url, headers, formBody = body, readTimeoutMs = POST_READ_TIMEOUT_MS)
    }

    private suspend fun execute(
        url: String,
        headers: Map<String, String>,
        formBody: String?,
        readTimeoutMs: Int
    ): HttpResponse =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                coroutineContext.ensureActive()
                val targetUrl = URL(url)
                require(targetUrl.protocol.equals("http", ignoreCase = true) ||
                    targetUrl.protocol.equals("https", ignoreCase = true)
                ) {
                    "Unsupported URL scheme '${targetUrl.protocol}'"
                }
                connection = (targetUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = if (formBody != null) "POST" else "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = readTimeoutMs
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "MotoLog-Android/2.0")
                    for ((k, v) in headers) {
                        setRequestProperty(k, v)
                    }
                }

                if (formBody != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    connection.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
                }

                coroutineContext.ensureActive()
                val statusCode = connection.responseCode

                val stream = if (statusCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream ?: runCatching { connection.inputStream }.getOrNull()
                }

                val body = if (stream == null) {
                    ""
                } else {
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                        val builder = StringBuilder()
                        val buffer = CharArray(4096)
                        var bytesRead: Int
                        var totalChars = 0

                        while (reader.read(buffer).also { bytesRead = it } != -1) {
                            coroutineContext.ensureActive()
                            totalChars += bytesRead
                            if (totalChars > MAX_RESPONSE_BYTES) {
                                throw IllegalStateException("Response payload exceeded maximum allowed size of $MAX_RESPONSE_BYTES bytes")
                            }
                            builder.append(buffer, 0, bytesRead)
                        }
                        builder.toString()
                    }
                }

                HttpResponse(statusCode = statusCode, body = body)
            } catch (e: SocketTimeoutException) {
                throw e
            } finally {
                connection?.disconnect()
            }
        }
}
