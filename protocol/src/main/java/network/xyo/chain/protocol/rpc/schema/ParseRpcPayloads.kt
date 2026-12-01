package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.payload.elevatable.TimePayload
import network.xyo.client.lib.JsonSerializable
import network.xyo.client.payload.Payload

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
                val json = rpcMoshi.adapter(Any::class.java).serializeNulls().toJson(payloadMap)
                val wire = JsonSerializable.sortJson(json, JsonSerializable.Companion.MetaExclusion.STORAGE_META)
                time?.apply { retainWireHash(JsonSerializable.bytesToHex(JsonSerializable.sha256(wire))) }
            }.getOrNull() ?: Payload(TimePayload.SCHEMA)
            else -> runCatching {
                rpcMoshi.adapter(Payload::class.java).fromJsonValue(payloadMap)
            }.getOrNull() ?: Payload(schema)
        }
    }
}
