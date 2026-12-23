package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.rpc.types.RpcMethodNames

val DataLakeViewerRpcSchemas: RpcSchemaMap = rpcSchemaMap {
    method<List<Map<String, Any?>>>(RpcMethodNames.DATA_LAKE_VIEWER_GET) { raw -> parseLoosePayloads(raw) }
    method<List<Map<String, Any?>>>(RpcMethodNames.DATA_LAKE_VIEWER_NEXT) { raw -> parseLoosePayloads(raw) }
}
