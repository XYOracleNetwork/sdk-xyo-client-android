package network.xyo.client.node.client

import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import java.io.IOException

/** Maximum decoded JSON size accepted by the default Android network clients. */
const val DEFAULT_JSON_RESPONSE_BYTES: Long = 8L * 1024 * 1024

@Throws(IOException::class)
fun ResponseBody.readBoundedJson(limit: Long = DEFAULT_JSON_RESPONSE_BYTES): String = use {
    require(limit in 1..Int.MAX_VALUE.toLong())
    if (contentLength() > limit) throw IOException("JSON response exceeds $limit bytes")
    val buffer = Buffer()
    val input = source()
    while (buffer.size <= limit) {
        val count = input.read(buffer, minOf(8192L, limit + 1 - buffer.size))
        if (count == -1L) return@use buffer.asResponseBody(contentType(), buffer.size).string()
    }
    throw IOException("JSON response exceeds $limit bytes")
}
