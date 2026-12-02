package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.block.SignedHydratedBlockWithHashMeta
import network.xyo.chain.protocol.rpc.types.RpcMethodNames

val FinalizationViewerRpcSchemas: RpcSchemaMap = rpcSchemaMap {
    method<SignedHydratedBlockWithHashMeta>(RpcMethodNames.FINALIZATION_VIEWER_HEAD) { raw ->
        parseSignedHydratedBlock(raw)
    }
}
