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
    @Transient private var verifiedWireHash: String? = null
    @Transient private var originalProjectionHash: String? = null

    @Transient private var originalAttachments: List<Pair<String, String>>? = null

    private fun projectionAttachments() = payloads.map { it.schema to projectionHash(it) }

    private fun committed(attachments: List<Pair<String, String>>): Boolean {
        if (boundWitness.payload_schemas.size != boundWitness.payload_hashes.size) return false
        val refs = boundWitness.payload_schemas.zip(boundWitness.payload_hashes).toHashSet()
        return attachments.all { it in refs }
    }

    internal fun bindWireIdentity(canonicalWitness: String, attachments: List<Pair<String, String>>) {
        val digest = JsonSerializable.bytesToHex(JsonSerializable.sha256(canonicalWitness))
        require(digest == hash) { "RPC transaction hash does not match its contents" }
        require(committed(attachments)) { "RPC transaction contains an uncommitted attachment" }
        originalAttachments = projectionAttachments()
        originalProjectionHash = projectionHash(boundWitness)
        verifiedWireHash = digest
    }

    fun matchesHash(expected: String): Boolean {
        if (expected != hash) return false
        val current = projectionHash(boundWitness)
        val attachments = projectionAttachments()
        return if (verifiedWireHash == null) current == expected && committed(attachments)
        else verifiedWireHash == expected && originalProjectionHash == current && originalAttachments == attachments
    }

    private fun projectionHash(value: Any): String {
        val json = JsonSerializable.toJson(value, JsonSerializable.Companion.MetaExclusion.STORAGE_META)
        return JsonSerializable.bytesToHex(JsonSerializable.sha256(json))
    }
}
