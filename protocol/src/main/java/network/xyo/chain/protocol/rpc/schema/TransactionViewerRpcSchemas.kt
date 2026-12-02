package network.xyo.chain.protocol.rpc.schema

import network.xyo.chain.protocol.rpc.types.RpcMethodNames
import network.xyo.chain.protocol.transaction.SignedHydratedTransactionWithHashMeta

val TransactionViewerRpcSchemas: RpcSchemaMap = rpcSchemaMap {
    method<SignedHydratedTransactionWithHashMeta?>(RpcMethodNames.TX_VIEWER_BY_HASH) { raw ->
        if (raw == null) null else parseSignedHydratedTransaction(raw)
    }
    method<SignedHydratedTransactionWithHashMeta?>(RpcMethodNames.TX_VIEWER_TRANSACTION_BY_HASH) { raw ->
        if (raw == null) null else parseSignedHydratedTransaction(raw)
    }
    method<SignedHydratedTransactionWithHashMeta?>(RpcMethodNames.TX_VIEWER_BY_BLOCK_HASH_AND_INDEX) { raw ->
        if (raw == null) null else parseSignedHydratedTransaction(raw)
    }
    method<SignedHydratedTransactionWithHashMeta?>(RpcMethodNames.TX_VIEWER_BY_BLOCK_NUMBER_AND_INDEX) { raw ->
        if (raw == null) null else parseSignedHydratedTransaction(raw)
    }
}
