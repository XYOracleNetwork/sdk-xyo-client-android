package network.xyo.client.boundwitness

import network.xyo.client.account.model.Account
import network.xyo.client.payload.Payload
import network.xyo.client.types.Hash


@OptIn(ExperimentalStdlibApi::class)
class QueryBoundWitnessBuilder : BoundWitnessBuilder() {
    private lateinit var queryHash: Hash

    fun query(query: Payload): QueryBoundWitnessBuilder {
        this.queryHash = query.dataHash()
        this.payload(query.schema, query)
        return this
    }

    override fun signer(signer: Account): QueryBoundWitnessBuilder {
        super.signer(signer)
        return this
    }

    override fun signers(signers: List<Account>): QueryBoundWitnessBuilder {
        super.signers(signers)
        return this
    }

    override suspend fun build(): Pair<QueryBoundWitness, List<Payload>> {
        val record = QueryBoundWitness().apply { query = queryHash.toHexString() }
        val payloads = _payloads.toList()
        constructFields(record)
        bw = record
        return record to payloads
    }

}
