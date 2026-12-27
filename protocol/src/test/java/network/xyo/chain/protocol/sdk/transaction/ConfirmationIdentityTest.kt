package network.xyo.chain.protocol.sdk.transaction

import kotlinx.coroutines.runBlocking
import network.xyo.chain.protocol.transaction.*
import network.xyo.chain.protocol.viewer.TransactionViewer
import network.xyo.client.lib.JsonSerializable
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ConfirmationIdentityTest {
    @Test
    fun viewerChecksWireExtensionsAndSuppliedAttachments() = runBlocking {
        fun digest(raw: Map<String, Any?>): String {
            val json = network.xyo.chain.protocol.rpc.schema.rpcMoshi.adapter(Any::class.java).serializeNulls().toJson(raw)
            return JsonSerializable.bytesToHex(JsonSerializable.sha256(JsonSerializable.sortJson(json)))
        }
        val attachment = mapOf("schema" to "test.transfer", "amount" to "10")
        val wire = mapOf("from" to "sender", "chain" to "chain", "nbf" to 1, "exp" to 2,
            "fees" to mapOf("base" to "0", "gasLimit" to "0", "gasPrice" to "0", "priority" to "0"),
            "payload_hashes" to listOf(digest(attachment)), "payload_schemas" to listOf("test.transfer"), "extension" to true)
        val expected = digest(wire)
        suspend fun lookup(bw: Map<String, Any?>, item: Map<String, Any?>) =
            network.xyo.chain.protocol.rpc.viewer.JsonRpcTransactionViewer(
                object : network.xyo.chain.protocol.rpc.transport.RpcTransport {
                    override suspend fun sendRawRequest(method: String, params: List<Any?>) = listOf(bw, listOf(item))
                }
            ).byHash(expected)
        val envelope = wire + ("_hash" to expected)
        assertTrue(lookup(envelope, attachment)!!.matchesHash(expected))
        val withoutHash = lookup(wire, attachment)!!
        assertEquals(expected, withoutHash.hash)
        assertTrue(withoutHash.matchesHash(expected))
        val spoofedHash = lookup(wire + ("_hash" to "00".repeat(32)), attachment)!!
        assertEquals(expected, spoofedHash.hash)
        assertTrue(spoofedHash.matchesHash(expected))
        assertTrue(runCatching { lookup(envelope + ("extension" to false), attachment) }.isFailure)
        assertTrue(runCatching { lookup(envelope, attachment + ("amount" to "11")) }.isFailure)
    }

    @Test
    fun blockAndRewardsSchemasRecalculateHashesAndValidateHex() {
        val blockWire = mapOf("block" to 7L, "chain" to "chain", "previous" to null, "_hash" to "forged")
        val expected = network.xyo.chain.protocol.rpc.schema.computeWireHash(blockWire)
        val parsed = network.xyo.chain.protocol.rpc.schema.parseSignedHydratedBlock(listOf(blockWire, emptyList<Any>()))
        assertEquals(expected, parsed.hash)
        assertEquals(expected, network.xyo.chain.protocol.rpc.schema.parseSignedHydratedBlock(listOf(blockWire - "_hash", emptyList<Any>())).hash)
        val extra = mapOf("schema" to "network.xyo.evil", "value" to "pwned")
        org.junit.jupiter.api.assertThrows<IllegalArgumentException> {
            network.xyo.chain.protocol.rpc.schema.parseSignedHydratedBlock(listOf(blockWire, listOf(extra)))
        }

        assertEquals(mapOf("0" to java.math.BigInteger.valueOf(16)), network.xyo.chain.protocol.rpc.schema.parseRewardsMap(mapOf("0" to "0x10")))
        for (invalid in listOf("-1", "0x0X10", "0x", null, "f".repeat(64))) {
            org.junit.jupiter.api.assertThrows<IllegalArgumentException> {
                network.xyo.chain.protocol.rpc.schema.parseRewardsMap(mapOf("0" to invalid))
            }
        }
    }

    @Test
    fun confirmationRequiresAMatchingBodyAndMetadata() = runBlocking {
        val witness = SignedTransactionBoundWitness("sender", "chain", 1, 2, TransactionFeesHex("0", "0", "0", "0"))
        fun digest(value: SignedTransactionBoundWitness) = JsonSerializable.bytesToHex(JsonSerializable.sha256(
            JsonSerializable.toJson(value, JsonSerializable.Companion.MetaExclusion.STORAGE_META)
        ))
        val expected = digest(witness)
        val record = SignedHydratedTransactionWithHashMeta(witness, emptyList(), expected)
        val other = witness.copy(exp = 3)
        suspend fun confirm(response: SignedHydratedTransactionWithHashMeta) = confirmSubmittedTransaction(
            object : TransactionViewer {
                override suspend fun byHash(transactionHash: String) = response
            }, expected, 0, 1
        )
        assertNull(confirm(record.copy(hash = "")))
        assertNull(confirm(record.copy(boundWitness = other, hash = digest(other))))
        assertNull(confirm(record.copy(boundWitness = other)))
        assertNull(confirm(record.copy(payloads = listOf(network.xyo.client.payload.Payload("unexpected")))))
        assertSame(record, confirm(record))
    }
}
