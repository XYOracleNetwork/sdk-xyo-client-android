package network.xyo.chain.protocol.sdk.transaction

import kotlinx.coroutines.runBlocking
import network.xyo.chain.protocol.transaction.*
import network.xyo.chain.protocol.viewer.TransactionViewer
import network.xyo.client.lib.JsonSerializable
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ConfirmationIdentityTest {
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
        assertSame(record, confirm(record))
    }
}
