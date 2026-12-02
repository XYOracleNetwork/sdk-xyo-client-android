package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.block.SignedBlockBoundWitness
import network.xyo.chain.protocol.block.SignedHydratedBlockWithHashMeta
import network.xyo.chain.protocol.payload.elevatable.TimePayload
import network.xyo.chain.protocol.transaction.SignedHydratedTransactionWithHashMeta
import network.xyo.chain.protocol.transaction.SignedTransactionBoundWitness
import network.xyo.client.lib.JsonSerializable
import network.xyo.client.payload.Payload

internal fun canonicalWireJson(value: Map<String, Any?>): String {
    val wire = rpcMoshi.adapter(Any::class.java).serializeNulls().toJson(value)
    return JsonSerializable.sortJson(wire, JsonSerializable.Companion.MetaExclusion.STORAGE_META)
}

internal fun computeWireHash(value: Map<String, Any?>): String {
    return JsonSerializable.bytesToHex(JsonSerializable.sha256(canonicalWireJson(value)))
}

/**
 * Parse a block from the RPC response format: [boundWitness, payloads].
 * The hash is always calculated locally from the canonical wire witness (ignoring any untrusted `_hash`).
 */
@Suppress("UNCHECKED_CAST")
internal fun parseSignedHydratedBlock(raw: Any?): SignedHydratedBlockWithHashMeta {
    val tuple = raw as? List<Any?> ?: error("Expected block tuple [boundWitness, payloads]")
    val bwMap = tuple[0] as Map<String, Any?>
    val payloadsList = tuple.getOrNull(1) as? List<Map<String, Any?>> ?: emptyList()
    val hash = computeWireHash(bwMap)
    val boundWitness = rpcMoshi.adapter(SignedBlockBoundWitness::class.java).fromJsonValue(bwMap)
        ?: error("Failed to deserialize SignedBlockBoundWitness")
    val payloads = parseRpcPayloads(payloadsList)
    return SignedHydratedBlockWithHashMeta(boundWitness, payloads, hash)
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
