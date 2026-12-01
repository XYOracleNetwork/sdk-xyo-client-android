package network.xyo.chain.protocol.block

import network.xyo.chain.protocol.payload.elevatable.TimePayload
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
)

/** An attachment list alone cannot establish which clock the block signed. */
@Deprecated("Use the overload with the signed payload hashes and schemas")
@Suppress("UNUSED_PARAMETER")
fun timePayloadOf(payloads: List<Payload>): TimePayload? = null

fun timePayloadOf(hashes: List<String>, schemas: List<String>, payloads: List<Payload>): TimePayload? {
    if (hashes.size != schemas.size) return null
    val index = schemas.indices.singleOrNull { schemas[it] == TimePayload.SCHEMA } ?: return null
    return payloads.filterIsInstance<TimePayload>().firstOrNull {
        network.xyo.client.payload.PayloadHasher.hashHex(it) == hashes[index]
    }
}

/** Legacy accessor exposes the unsigned epoch only. */
@Deprecated("Pass the hydrated block to verify its time commitment")
@Suppress("UNUSED_PARAMETER")
fun epochOfBlock(boundWitnessEpoch: Long?, payloads: List<Payload>): Long? = boundWitnessEpoch

private fun blockEpoch(epoch: Long?, hashes: List<String>, schemas: List<String>, payloads: List<Payload>): Long? {
    if (hashes.size != schemas.size) return null
    return if (TimePayload.SCHEMA in schemas) timePayloadOf(hashes, schemas, payloads)?.epoch else epoch
}

fun epochOfBlock(block: HydratedBlock): Long? = with(block.boundWitness) {
    blockEpoch(epoch, payload_hashes, payload_schemas, block.payloads)
}

fun epochOfBlock(block: SignedHydratedBlock): Long? = with(block.boundWitness) {
    blockEpoch(epoch, payload_hashes, payload_schemas, block.payloads)
}

fun epochOfBlock(block: SignedHydratedBlockWithHashMeta): Long? = with(block.boundWitness) {
    blockEpoch(epoch, payload_hashes, payload_schemas, block.payloads)
}
