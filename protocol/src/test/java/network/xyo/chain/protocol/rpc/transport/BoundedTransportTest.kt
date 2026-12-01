package network.xyo.chain.protocol.rpc.transport

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import network.xyo.client.node.client.NodeClient
import network.xyo.client.payload.Payload
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.util.zip.GZIPOutputStream

class BoundedTransportTest {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun bothClientsBoundDecodedAndChunkedResponses() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val rpc = """{"jsonrpc":"2.0","id":"fixture","result":true}"""
        val node = """{"data":[{"schema":"network.xyo.boundwitness"},[]]}"""
        for ((name, json) in mapOf("rpc" to rpc, "node" to node)) {
            for (compressed in listOf(false, true)) {
                val path = "/$name/$compressed"
                server.createContext(path) { exchange ->
                    exchange.requestBody.use { it.readBytes() }
                    val bytes = if (compressed) ByteArrayOutputStream().apply {
                        GZIPOutputStream(this).use { it.write(json.toByteArray()) }
                    }.toByteArray() else json.toByteArray()
                    if (compressed) exchange.responseHeaders.add("Content-Encoding", "gzip")
                    exchange.sendResponseHeaders(200, 0)
                    exchange.responseBody.use { it.write(bytes) }
                }
            }
        }
        server.createContext("/error") { exchange ->
            exchange.sendResponseHeaders(500, 0)
            exchange.responseBody.use { it.write(rpc.toByteArray()) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:" + server.address.port
            runBlocking {
                for (compressed in listOf(false, true)) {
                    val rpcUrl = "$url/rpc/$compressed"
                    assertEquals(true, HttpRpcTransport(rpcUrl, maxResponseBytes = rpc.length.toLong()).sendRawRequest("test"))
                    assertThrows<IOException> { runBlocking { HttpRpcTransport(rpcUrl, maxResponseBytes = 12).sendRawRequest("test") } }
                    val nodeUrl = "$url/node/$compressed"
                    assertNull(NodeClient(nodeUrl, null, node.length.toLong()).query(Payload("network.test"), null).errors)
                    assertFalse(NodeClient(nodeUrl, null, 12).query(Payload("network.test"), null).errors.isNullOrEmpty())
                }
                assertThrows<IOException> { runBlocking { HttpRpcTransport("$url/error", maxResponseBytes = 12).sendRawRequest("test") } }
            }
        } finally {
            server.stop(0)
        }
    }
}
