package network.xyo.chain.protocol.block

import network.xyo.chain.protocol.payload.elevatable.TimePayload
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EpochOfBlockTest {

    @Test
    fun `prefers signed time payload over unsigned epoch meta`() {
        val block = HydratedBlock(
            boundWitness = BlockBoundWitness(
                block = 1L, chain = "abc123", previous = null, epoch = 5L,
                payload_hashes = listOf(network.xyo.client.payload.PayloadHasher.hashHex(TimePayload(9L))),
                payload_schemas = listOf(TimePayload.SCHEMA),
            ),
            payloads = listOf(TimePayload(8L), TimePayload(9L)),
        )
        val signed = SignedBlockBoundWitness(1L, "abc123", null, epoch = 5L,
            payload_hashes = block.boundWitness.payload_hashes, payload_schemas = block.boundWitness.payload_schemas)
        assertEquals(9L, epochOfBlock(SignedHydratedBlock(signed, block.payloads)))
        assertEquals(9L, epochOfBlock(SignedHydratedBlockWithHashMeta(signed, block.payloads, "block-hash")))
        val wire = mapOf("schema" to TimePayload.SCHEMA, "epoch" to 9L)
        val extended = network.xyo.chain.protocol.rpc.schema.parseRpcPayloads(listOf(wire + ("extra" to "value")))
        assertNull(epochOfBlock(block.copy(payloads = extended)))
        assertEquals(9L, epochOfBlock(block.copy(payloads = network.xyo.chain.protocol.rpc.schema.parseRpcPayloads(listOf(wire)))))
        assertEquals(9L, epochOfBlock(block))
        assertNull(epochOfBlock(block.copy(payloads = listOf(TimePayload(8L)))))
        assertEquals(5L, epochOfBlock(block.copy(boundWitness = block.boundWitness.copy(payload_hashes = emptyList(), payload_schemas = emptyList()))))
    }

    @Test
    fun `falls back to unsigned epoch for blocks that predate the time payload`() {
        val block = HydratedBlock(
            boundWitness = BlockBoundWitness(
                block = 1L, chain = "abc123", previous = null, epoch = 5L,
            ),
            payloads = emptyList(),
        )
        assertEquals(5L, epochOfBlock(block))
    }

    @Test
    fun `returns null when the block carries no clock`() {
        val block = HydratedBlock(
            boundWitness = BlockBoundWitness(
                block = 1L, chain = "abc123", previous = null,
            ),
            payloads = emptyList(),
        )
        assertNull(epochOfBlock(block))
    }
}
