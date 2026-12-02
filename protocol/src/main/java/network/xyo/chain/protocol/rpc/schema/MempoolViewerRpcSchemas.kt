package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.block.SignedHydratedBlockWithHashMeta
import network.xyo.chain.protocol.rpc.types.RpcMethodNames
import network.xyo.chain.protocol.transaction.SignedHydratedTransactionWithHashMeta

val MempoolViewerRpcSchemas: RpcSchemaMap = rpcSchemaMap {
    method<List<SignedHydratedTransactionWithHashMeta>>(RpcMethodNames.MEMPOOL_VIEWER_PENDING_TRANSACTIONS) { raw ->
        parseTransactionList(raw)
    }
    method<List<SignedHydratedBlockWithHashMeta>>(RpcMethodNames.MEMPOOL_VIEWER_PENDING_BLOCKS) { raw ->
        parseMempoolBlockList(raw)
    }
}

@Suppress("UNCHECKED_CAST")
private fun parseTransactionList(raw: Any?): List<SignedHydratedTransactionWithHashMeta> {
    val list = raw as? List<Any?> ?: return emptyList()
    return list.map { parseSignedHydratedTransaction(it) }
}

@Suppress("UNCHECKED_CAST")
private fun parseMempoolBlockList(raw: Any?): List<SignedHydratedBlockWithHashMeta> {
    val list = raw as? List<Any?> ?: return emptyList()
    return list.map { parseSignedHydratedBlock(it) }
}
