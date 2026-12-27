package network.xyo.chain.protocol.block

import network.xyo.chain.protocol.payload.elevatable.TimePayload
import network.xyo.client.lib.JsonSerializable
import network.xyo.client.payload.model.Payload

data class HydratedBlock(
    val boundWitness: BlockBoundWitness,
    val payloads: List<Payload>,
)

data class SignedHydratedBlock(
    val boundWitness: SignedBlockBoundWitness,
    val payloads: List<Payload>,
)

data class SignedHydratedBlockWithHashMeta(
    val boundWitness: SignedBlockBoundWitness,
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
        require(digest == hash) { "RPC block hash does not match its contents" }
        require(committed(attachments)) { "RPC block contains an uncommitted attachment" }
        originalAttachments = projectionAttachments()
        originalProjectionHash = projectionHash(boundWitness)
        verifiedWireHash = digest
    }

    private fun projectionHash(value: Any): String {
        val json = JsonSerializable.toJson(value, JsonSerializable.Companion.MetaExclusion.STORAGE_META)
        return JsonSerializable.bytesToHex(JsonSerializable.sha256(json))
    }
}

/** An attachment list alone cannot establish which clock the block signed. */
@Deprecated("Use the overload with the signed payload hashes and schemas")
@Suppress("UNUSED_PARAMETER")
fun timePayloadOf(payloads: List<Payload>): TimePayload? = null

fun timePayloadOf(hashes: List<String>, schemas: List<String>, payloads: List<Payload>): TimePayload? {
    if (hashes.size != schemas.size) return null
    val index = schemas.indices.singleOrNull { schemas[it] == TimePayload.SCHEMA } ?: return null
    return payloads.filterIsInstance<TimePayload>().firstOrNull {
        it.matchesCommitment(hashes[index])
    }
}

/** Legacy accessor exposes the unsigned epoch only. */
@Deprecated("Pass the hydrated block to verify its time commitment")
@Suppress("UNUSED_PARAMETER")
fun epochOfBlock(boundWitnessEpoch: Long?, payloads: List<Payload>): Long? = boundWitnessEpoch

/** The committed form authenticates the clock only after the block itself has been validated. */
sealed class BlockClock(val epoch: Long) {
    class Committed(epoch: Long) : BlockClock(epoch)
    class LegacyMetadata(epoch: Long) : BlockClock(epoch)
}

private fun resolveClock(epoch: Long?, hashes: List<String>, schemas: List<String>, payloads: List<Payload>): BlockClock? {
    if (hashes.size != schemas.size) return null
    if (TimePayload.SCHEMA !in schemas) return epoch?.let { BlockClock.LegacyMetadata(it) }
    return timePayloadOf(hashes, schemas, payloads)?.let { BlockClock.Committed(it.epoch) }
}

fun clockOfBlock(block: HydratedBlock): BlockClock? = with(block.boundWitness) {
    resolveClock(epoch, payload_hashes, payload_schemas, block.payloads)
}

fun clockOfBlock(block: SignedHydratedBlock): BlockClock? = with(block.boundWitness) {
    resolveClock(epoch, payload_hashes, payload_schemas, block.payloads)
}

fun clockOfBlock(block: SignedHydratedBlockWithHashMeta): BlockClock? = with(block.boundWitness) {
    resolveClock(epoch, payload_hashes, payload_schemas, block.payloads)
}

@Deprecated("Use clockOfBlock to distinguish committed time from unsigned legacy metadata")
fun epochOfBlock(block: HydratedBlock): Long? = clockOfBlock(block)?.epoch

@Deprecated("Use clockOfBlock to distinguish committed time from unsigned legacy metadata")
fun epochOfBlock(block: SignedHydratedBlock): Long? = clockOfBlock(block)?.epoch

@Deprecated("Use clockOfBlock to distinguish committed time from unsigned legacy metadata")
fun epochOfBlock(block: SignedHydratedBlockWithHashMeta): Long? = clockOfBlock(block)?.epoch
