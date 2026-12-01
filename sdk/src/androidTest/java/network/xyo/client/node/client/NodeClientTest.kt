package network.xyo.client.node.client

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import network.xyo.client.lib.TestConstants
import network.xyo.client.account.Account
import network.xyo.client.archivist.wrapper.ArchivistWrapper
import network.xyo.client.boundwitness.BoundWitnessFields
import network.xyo.client.payload.Payload
import org.junit.Before
import org.junit.Test
import org.junit.jupiter.api.Assertions.*

class DiscoverPayload : Payload(SCHEMA) {
    companion object {
        const val SCHEMA = "network.xyo.query.module.discover"
    }
}

class NodeClientTest {
    private fun integrationArchivist(url: String) = ArchivistWrapper(NodeClient(url, Account.random()))

    private val apiDomainBeta = "${TestConstants.nodeUrlBeta}/Archivist"

    private lateinit var appContext: Context

    @Before
    fun useAppContext() {
        // Context of the app under test.
        this.appContext = InstrumentationRegistry.getInstrumentation().targetContext
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun discoverTestBeta() {
        val account = Account.random()
        val client = NodeClient(TestConstants.nodeUrlBeta, account)
        val query = DiscoverPayload()

        runBlocking {
            val postResult = client.query(query, null)
            assertEquals(null, postResult.errors)
        }
    }

    @Test
    fun localArchivistReceivesDifferentSessionSigners() = runBlocking {
        java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 10000
            val received = async(kotlinx.coroutines.Dispatchers.IO) {
                List(2) {
                    server.accept().use { socket ->
                        socket.soTimeout = 10000
                        val input = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                        val headers = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                        val length = headers.single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                        val body = CharArray(length)
                        var offset = 0
                        while (offset < length) {
                            val read = input.read(body, offset, length - offset)
                            check(read > 0)
                            offset += read
                        }
                        socket.getOutputStream().write("HTTP/1.1 403 Forbidden\r\nConnection: close\r\n\r\n".toByteArray())
                        org.json.JSONArray(String(body)).getJSONObject(0).getJSONArray("addresses").getString(0)
                    }
                }
            }
            repeat(2) { integrationArchivist("http://127.0.0.1:" + server.localPort).insert(emptyList()) }
            assertEquals(2, received.await().distinct().size)
        }
    }

    @Test
    fun archivistInsertTest() {
        val archivist = integrationArchivist(apiDomainBeta)

        val payloads = arrayListOf(TestConstants.debugPayload)

        runBlocking {
            val (response, errors) = archivist.insert(payloads)
            assertNotEquals(response, null)
            assertEquals(errors, null)

            if (response != null) {
                assertEquals(response.bw?.schema, BoundWitnessFields.SCHEMA)
            } else {
                throw(Error("Response should not be null"))
            }
        }

        runBlocking {
            val getResult = archivist.get(arrayListOf(TestConstants.debugPayloadHash))
            assertNotEquals(getResult.response, null)

            val response = getResult.response
            if (response != null) {
                assertEquals(response.payloads?.get(0)?.schema, TestConstants.debugPayload.schema)
            } else {
                throw(Error("Response should not be null"))
            }
        }
    }
}
