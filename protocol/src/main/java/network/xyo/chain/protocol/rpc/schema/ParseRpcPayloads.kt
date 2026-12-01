package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.payload.elevatable.TimePayload
import network.xyo.client.lib.JsonSerializable
import network.xyo.client.payload.PayloadHasher
import network.xyo.client.payload.Payload

internal fun parseRpcPayloads(payloadsList: List<Map<String, Any?>>): List<Payload> {
    return payloadsList.map { payloadMap ->
        val schema = payloadMap["schema"] as? String ?: "unknown"
        when (schema) {
            TimePayload.SCHEMA -> runCatching {
                val time = rpcMoshi.adapter(TimePayload::class.java).fromJsonValue(payloadMap)
                val json = rpcMoshi.adapter(Any::class.java).serializeNulls().toJson(payloadMap)
                val wire = JsonSerializable.sortJson(json, JsonSerializable.Companion.MetaExclusion.STORAGE_META)
                time?.takeIf { PayloadHasher.hashHex(it) == JsonSerializable.bytesToHex(JsonSerializable.sha256(wire)) }
            }.getOrNull() ?: Payload(TimePayload.SCHEMA)
            else -> runCatching {
                rpcMoshi.adapter(Payload::class.java).fromJsonValue(payloadMap)
            }.getOrNull() ?: Payload(schema)
        }
    }
}
