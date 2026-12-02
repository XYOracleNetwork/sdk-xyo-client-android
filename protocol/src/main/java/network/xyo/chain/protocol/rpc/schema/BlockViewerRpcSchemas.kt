package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.block.SignedHydratedBlockWithHashMeta
import network.xyo.chain.protocol.rpc.types.RpcMethodNames
import network.xyo.client.payload.model.Payload as PayloadInterface

val BlockViewerRpcSchemas: RpcSchemaMap = rpcSchemaMap {
    method<List<SignedHydratedBlockWithHashMeta>>(RpcMethodNames.BLOCK_VIEWER_BLOCKS_BY_HASH) { raw ->
        parseBlockList(raw)
    }
    method<List<SignedHydratedBlockWithHashMeta>>(RpcMethodNames.BLOCK_VIEWER_BLOCKS_BY_NUMBER) { raw ->
        parseBlockList(raw)
    }
    method<SignedHydratedBlockWithHashMeta>(RpcMethodNames.BLOCK_VIEWER_CURRENT_BLOCK) { raw ->
        parseSignedHydratedBlock(raw)
    }
    method<List<PayloadInterface>>(RpcMethodNames.BLOCK_VIEWER_PAYLOADS_BY_HASH)
}

@Suppress("UNCHECKED_CAST")
private fun parseBlockList(raw: Any?): List<SignedHydratedBlockWithHashMeta> {
    val list = raw as? List<Any?> ?: return emptyList()
    return list.map { parseSignedHydratedBlock(it) }
}
