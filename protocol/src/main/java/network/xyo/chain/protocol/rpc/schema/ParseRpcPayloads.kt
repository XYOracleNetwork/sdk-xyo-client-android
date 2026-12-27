package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.block.SignedBlockBoundWitness
import network.xyo.chain.protocol.block.SignedHydratedBlockWithHashMeta
import network.xyo.chain.protocol.payload.elevatable.TimePayload
import network.xyo.chain.protocol.transaction.SignedHydratedTransactionWithHashMeta
import network.xyo.chain.protocol.transaction.SignedTransactionBoundWitness
import network.xyo.client.lib.JsonSerializable
import network.xyo.client.payload.Payload

internal fun canonicalWireJson(
    value: Map<String, Any?>,
    exclusion: JsonSerializable.Companion.MetaExclusion = JsonSerializable.Companion.MetaExclusion.STORAGE_META,
): String {
    val wire = rpcMoshi.adapter(Any::class.java).serializeNulls().toJson(value)
    return JsonSerializable.sortJson(wire, exclusion)
}

internal fun computeWireHash(value: Map<String, Any?>): String {
    return JsonSerializable.bytesToHex(JsonSerializable.sha256(canonicalWireJson(value)))
}

internal fun computeWireDataHash(value: Map<String, Any?>): String {
    return JsonSerializable.bytesToHex(
        JsonSerializable.sha256(canonicalWireJson(value, JsonSerializable.Companion.MetaExclusion.ALL_META)),
    )
}

internal fun normalizeContentHash(hash: String): String =
    hash.removePrefix("0x").removePrefix("0X").lowercase()

/**
 * Keep only payloads whose locally computed `hash()` or `dataHash()` is in the requested set.
 * Callers treat these APIs as content-addressed; the RPC body is not trusted.
 */
internal fun filterPayloadsByRequestedHashes(
    payloads: List<Map<String, Any?>>,
    hashes: Collection<String>,
): List<Map<String, Any?>> {
    val requested = hashes.map(::normalizeContentHash).filter { it.isNotEmpty() }.toSet()
    if (requested.isEmpty()) return emptyList()
    return payloads.filter { payload ->
        normalizeContentHash(computeWireHash(payload)) in requested ||
            normalizeContentHash(computeWireDataHash(payload)) in requested
    }
}

internal fun parseLoosePayloads(raw: Any?): List<Map<String, Any?>> {
    val list = raw as? List<*> ?: return emptyList()
    @Suppress("UNCHECKED_CAST")
    return list.mapNotNull { item -> item as? Map<String, Any?> }
}

internal fun requireMatchingLookupHash(expected: String, actual: String, label: String = "block") {
    require(normalizeContentHash(expected) == normalizeContentHash(actual)) {
        "Unexpected $label in hash lookup"
    }
}

/**
 * `blocksByHash` / `blocksByNumber` walk toward genesis: each later element must be
 * the predecessor named by the prior block's `previous` field. The lookup origin
 * is already bound; this extends that content-addressed chain through the page.
 */
internal fun requireLinkedPredecessorChain(blocks: List<SignedHydratedBlockWithHashMeta>) {
    for (index in 1 until blocks.size) {
        val newer = blocks[index - 1].boundWitness
        val older = blocks[index].boundWitness
        require(newer.block > 0 && older.block == newer.block - 1) { "Nonconsecutive block numbers in page" }
        val previous = newer.previous
        require(!previous.isNullOrBlank()) { "Unexpected extra block after a chain tail" }
        requireMatchingLookupHash(previous, blocks[index].hash)
    }
}

/**
 * Parse a block from the RPC response format: [boundWitness, payloads].
 * The hash is always calculated locally from the canonical wire witness (ignoring any untrusted `_hash`).
 * Attachment bodies must be committed in the witness `payload_hashes` / `payload_schemas`.
 */
@Suppress("UNCHECKED_CAST")
internal fun parseSignedHydratedBlock(raw: Any?): SignedHydratedBlockWithHashMeta {
    val tuple = raw as? List<Any?> ?: error("Expected block tuple [boundWitness, payloads]")
    val bwMap = tuple[0] as Map<String, Any?>
    val payloadsList = tuple.getOrNull(1) as? List<Map<String, Any?>> ?: emptyList()
    val boundWitness = rpcMoshi.adapter(SignedBlockBoundWitness::class.java).fromJsonValue(bwMap)
        ?: error("Failed to deserialize SignedBlockBoundWitness")
    val payloads = parseRpcPayloads(payloadsList)
    val canonicalWitness = canonicalWireJson(bwMap)
    val hash = JsonSerializable.bytesToHex(JsonSerializable.sha256(canonicalWitness))
    val attachments = payloadsList.map { payload ->
        val schema = payload["schema"] as? String ?: error("Missing attachment schema")
        schema to JsonSerializable.bytesToHex(JsonSerializable.sha256(canonicalWireJson(payload)))
    }
    return SignedHydratedBlockWithHashMeta(boundWitness, payloads, hash).apply {
        bindWireIdentity(canonicalWitness, attachments)
    }
}

/**
 * Parse a transaction from the RPC response format: [boundWitness, payloads].
 * The hash is always calculated locally from the canonical wire witness (ignoring any untrusted `_hash`).
 */
@Suppress("UNCHECKED_CAST")
internal fun parseSignedHydratedTransaction(raw: Any?): SignedHydratedTransactionWithHashMeta {
    val tuple = raw as? List<Any?> ?: error("Expected transaction tuple [boundWitness, payloads]")
    val bwMap = tuple[0] as Map<String, Any?>
    val payloadsList = tuple.getOrNull(1) as? List<Map<String, Any?>> ?: error("Expected transaction attachments")
    val boundWitness = rpcMoshi.adapter(SignedTransactionBoundWitness::class.java).fromJsonValue(bwMap)
        ?: error("Failed to deserialize SignedTransactionBoundWitness")
    val payloads = payloadsList.map { payloadMap ->
        rpcMoshi.adapter(Payload::class.java).fromJsonValue(payloadMap)
            ?: Payload(payloadMap["schema"] as? String ?: "unknown")
    }
    val canonicalWitness = canonicalWireJson(bwMap)
    val hash = JsonSerializable.bytesToHex(JsonSerializable.sha256(canonicalWitness))
    val attachments = payloadsList.map { payload ->
        val schema = payload["schema"] as? String ?: error("Missing attachment schema")
        schema to JsonSerializable.bytesToHex(JsonSerializable.sha256(canonicalWireJson(payload)))
    }
    return SignedHydratedTransactionWithHashMeta(boundWitness, payloads, hash).apply {
        bindWireIdentity(canonicalWitness, attachments)
    }
}

internal fun parseRpcPayloads(payloadsList: List<Map<String, Any?>>): List<Payload> {
    return payloadsList.map { payloadMap ->
        val schema = payloadMap["schema"] as? String ?: "unknown"
        when (schema) {
            TimePayload.SCHEMA -> runCatching {
                val epoch = (payloadMap["epoch"] as? Number)?.toDouble() ?: error("Missing numeric clock epoch")
                require(epoch in 0.0..TimePayload.MAX_EPOCH.toDouble() && epoch == Math.rint(epoch))
                if ("\$version" in payloadMap) {
                    require((payloadMap["\$version"] as? Number)?.toDouble() == TimePayload.SUPPORTED_VERSION.toDouble())
                }
                val time = rpcMoshi.adapter(TimePayload::class.java).fromJsonValue(payloadMap)
                val wire = canonicalWireJson(payloadMap)
                time?.apply { retainWireHash(JsonSerializable.bytesToHex(JsonSerializable.sha256(wire))) }
            }.getOrNull() ?: Payload(TimePayload.SCHEMA)
            else -> runCatching {
                rpcMoshi.adapter(Payload::class.java).fromJsonValue(payloadMap)
            }.getOrNull() ?: Payload(schema)
        }
    }
}
