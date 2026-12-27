package network.xyo.chain.protocol.rpc.viewer

import kotlinx.coroutines.runBlocking
import network.xyo.chain.protocol.block.XL1BlockNumber
import network.xyo.chain.protocol.rpc.schema.computeWireHash
import network.xyo.chain.protocol.rpc.transport.RpcTransport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ContentAddressedLookupTest {
    private fun digest(raw: Map<String, Any?>) = computeWireHash(raw)

    private fun dataLake(result: Any?) = JsonRpcDataLakeViewer(
        object : RpcTransport {
            override suspend fun sendRawRequest(method: String, params: List<Any?>) = result
        },
    )

    private fun blocks(result: Any?) = JsonRpcBlockViewer(
        object : RpcTransport {
            override suspend fun sendRawRequest(method: String, params: List<Any?>) = result
        },
    )

    @Test
    fun `data lake get drops payloads that do not match requested hashes`() = runBlocking {
        val wanted = mapOf("schema" to "network.xyo.test", "value" to "hello")
        val hash = digest(wanted)
        val result = dataLake(
            listOf(wanted, mapOf("schema" to "network.xyo.evil", "value" to "pwned")),
        ).get(listOf(hash))
        assertEquals(1, result.size)
        assertEquals("hello", result[0]["value"])
        assertEquals("network.xyo.test", result[0]["schema"])
    }

    @Test
    fun `data lake get returns empty when the node substitutes every payload`() = runBlocking {
        val wanted = mapOf("schema" to "network.xyo.test", "value" to "hello")
        val result = dataLake(listOf(mapOf("schema" to "network.xyo.evil", "amount" to "999")))
            .get(listOf(digest(wanted)))
        assertTrue(result.isEmpty())
    }

    @Test
    fun `blockByHash rejects a block whose computed hash is not the lookup key`() {
        val requested = mapOf("block" to 7L, "chain" to "chain", "previous" to null as String?)
        val other = mapOf("block" to 8L, "chain" to "chain", "previous" to null as String?)
        assertThrows<IllegalArgumentException> {
            runBlocking {
                blocks(listOf(listOf(other, emptyList<Any>()))).blockByHash(digest(requested))
            }
        }
    }

    @Test
    fun `blockByHash returns the block when the computed hash matches`() = runBlocking {
        val wire = mapOf("block" to 7L, "chain" to "chain", "previous" to null as String?)
        val block = blocks(listOf(listOf(wire, emptyList<Any>()))).blockByHash(digest(wire))
        assertEquals(digest(wire), block!!.hash)
        assertEquals(7L, block.boundWitness.block)
    }

    @Test
    fun `blockByHash rejects payload bodies that are not committed in the witness`() {
        val extra = mapOf("schema" to "network.xyo.evil", "value" to "pwned")
        val wire = mapOf(
            "block" to 7L,
            "chain" to "chain",
            "previous" to null as String?,
            "payload_hashes" to listOf(digest(mapOf("schema" to "network.xyo.test", "value" to "hello"))),
            "payload_schemas" to listOf("network.xyo.test"),
        )
        assertThrows<IllegalArgumentException> {
            runBlocking {
                blocks(listOf(listOf(wire, listOf(extra)))).blockByHash(digest(wire))
            }
        }
    }

    @Test
    fun `blockByHash returns committed payload bodies`() = runBlocking {
        val payload = mapOf("schema" to "network.xyo.test", "value" to "hello")
        val wire = mapOf(
            "block" to 7L,
            "chain" to "chain",
            "previous" to null as String?,
            "payload_hashes" to listOf(digest(payload)),
            "payload_schemas" to listOf("network.xyo.test"),
        )
        val block = blocks(listOf(listOf(wire, listOf(payload)))).blockByHash(digest(wire))
        assertEquals(digest(wire), block!!.hash)
        assertEquals(1, block.payloads.size)
        assertEquals("network.xyo.test", block.payloads[0].schema)
    }

    @Test
    fun `blockByHash rejects committed hash with mismatched payload schema`() {
        val payload = mapOf("schema" to "network.xyo.test", "value" to "hello")
        val wire = mapOf(
            "block" to 7L,
            "chain" to "chain",
            "previous" to null as String?,
            "payload_hashes" to listOf(digest(payload)),
            "payload_schemas" to listOf("network.xyo.other"),
        )
        assertThrows<IllegalArgumentException> {
            runBlocking {
                blocks(listOf(listOf(wire, listOf(payload)))).blockByHash(digest(wire))
            }
        }
    }

    @Test
    fun `blockByHash normalizes 0x-prefixed uppercase committed payload hashes`() = runBlocking {
        val payload = mapOf("schema" to "network.xyo.test", "value" to "hello")
        val wire = mapOf(
            "block" to 7L,
            "chain" to "chain",
            "previous" to null as String?,
            "payload_hashes" to listOf("0x" + digest(payload).uppercase()),
            "payload_schemas" to listOf("network.xyo.test"),
        )
        val block = blocks(listOf(listOf(wire, listOf(payload)))).blockByHash(digest(wire))
        assertEquals(digest(wire), block!!.hash)
        assertEquals(1, block.payloads.size)
        assertEquals("network.xyo.test", block.payloads[0].schema)
    }

    @Test
    fun `payloadsByHash drops substituted payloads`() = runBlocking {
        val wanted = mapOf("schema" to "network.xyo.test", "value" to "hello")
        val result = blocks(
            listOf(wanted, mapOf("schema" to "network.xyo.evil", "value" to "pwned")),
        ).payloadsByHash(listOf(digest(wanted)))
        assertEquals(1, result.size)
        assertEquals("network.xyo.test", result[0].schema)
    }

    @Test
    fun `blocksByHash accepts a predecessor page linked through previous`() = runBlocking {
        val genesis = mapOf("block" to 1L, "chain" to "chain", "previous" to null as String?)
        val genesisHash = digest(genesis)
        val head = mapOf("block" to 2L, "chain" to "chain", "previous" to genesisHash)
        val page = blocks(
            listOf(
                listOf(head, emptyList<Any>()),
                listOf(genesis, emptyList<Any>()),
            ),
        ).blocksByHash(digest(head), 2)
        assertEquals(2, page.size)
        assertEquals(digest(head), page[0].hash)
        assertEquals(genesisHash, page[1].hash)
    }

    @Test
    fun `blocksByHash rejects a page whose later blocks are not the named predecessor`() {
        val genesis = mapOf("block" to 1L, "chain" to "chain", "previous" to null as String?)
        val head = mapOf("block" to 2L, "chain" to "chain", "previous" to digest(genesis))
        val other = genesis + ("protocol" to 2)
        assertThrows<IllegalArgumentException> {
            runBlocking {
                blocks(
                    listOf(
                        listOf(head, emptyList<Any>()),
                        listOf(other, emptyList<Any>()),
                    ),
                ).blocksByHash(digest(head), 2)
            }
        }
    }

    @Test
    fun `number lookups start at the requested height even for a single block`() {
        val wire = mapOf("block" to 7L, "chain" to "chain", "previous" to null as String?)
        val viewer = blocks(listOf(listOf(wire, emptyList<Any>())))
        val found = runBlocking { viewer.blockByNumber(XL1BlockNumber(7)) }
        assertEquals(7L, found?.boundWitness?.block)
        assertThrows<IllegalArgumentException> {
            runBlocking { viewer.blockByNumber(XL1BlockNumber(8)) }
        }
        val empty = runBlocking { blocks(emptyList<Any>()).blocksByNumber(XL1BlockNumber(8), 2) }
        assertTrue(empty.isEmpty())
    }

    @Test
    fun `number pages require contiguous heights even when hashes link`() {
        val first = mapOf("block" to 1L, "chain" to "chain", "previous" to null as String?)
        fun page(height: Long): JsonRpcBlockViewer {
            val head = mapOf("block" to height, "chain" to "chain", "previous" to digest(first))
            return blocks(listOf(listOf(head, emptyList<Any>()), listOf(first, emptyList<Any>())))
        }
        val valid = runBlocking { page(2L).blocksByNumber(XL1BlockNumber(2), 2) }
        assertEquals(listOf(2L, 1L), valid.map { it.boundWitness.block })
        assertThrows<IllegalArgumentException> {
            runBlocking { page(3L).blocksByNumber(XL1BlockNumber(3), 2) }
        }
    }
}
