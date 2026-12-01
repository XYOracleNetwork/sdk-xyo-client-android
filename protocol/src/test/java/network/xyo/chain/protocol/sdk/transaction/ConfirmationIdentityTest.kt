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
        assertTrue(runCatching { lookup(wire, attachment) }.isFailure)
        assertTrue(runCatching { lookup(envelope + ("extension" to false), attachment) }.isFailure)
        assertTrue(runCatching { lookup(envelope, attachment + ("amount" to "11")) }.isFailure)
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
