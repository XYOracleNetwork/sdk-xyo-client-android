package network.xyo.chain.protocol.transaction

import network.xyo.client.lib.JsonSerializable
import network.xyo.client.payload.model.Payload

data class HydratedTransaction(
    val boundWitness: TransactionBoundWitness,
    val payloads: List<Payload>,
)

data class SignedHydratedTransaction(
    val boundWitness: SignedTransactionBoundWitness,
    val payloads: List<Payload>,
)

data class HydratedTransactionWithHashMeta(
    val boundWitness: TransactionBoundWitness,
    val payloads: List<Payload>,
    val hash: String,
)

data class SignedHydratedTransactionWithHashMeta(
    val boundWitness: SignedTransactionBoundWitness,
    val payloads: List<Payload>,
    val hash: String,
) {
    // Wire witnesses may contain protocol extensions absent from the Kotlin projection.
    // Retain their verified identity only while the projection still matches the parsed value.
    private var verifiedWireHash: String? = null
    private var originalProjectionHash: String? = null

    internal fun bindWireIdentity(canonicalWitness: String) {
        val digest = JsonSerializable.bytesToHex(JsonSerializable.sha256(canonicalWitness))
        require(digest == hash) { "RPC transaction hash does not match its contents" }
        originalProjectionHash = projectionHash()
        verifiedWireHash = digest
    }

    fun matchesHash(expected: String): Boolean {
        if (expected != hash) return false
        val current = projectionHash()
        return if (verifiedWireHash == null) current == expected
            else verifiedWireHash == expected && originalProjectionHash == current
    }

    private fun projectionHash(): String {
        val json = JsonSerializable.toJson(boundWitness, JsonSerializable.Companion.MetaExclusion.STORAGE_META)
        return JsonSerializable.bytesToHex(JsonSerializable.sha256(json))
    }
}
