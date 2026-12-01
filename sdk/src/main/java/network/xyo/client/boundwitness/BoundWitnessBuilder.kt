package network.xyo.client.boundwitness

import network.xyo.client.lib.JsonSerializable
import network.xyo.client.account.model.Account
import network.xyo.client.payload.Payload
import network.xyo.client.payload.XyoValidationException

@OptIn(ExperimentalStdlibApi::class)
open class BoundWitnessBuilder {
    protected var _signers = mutableListOf<Account>()
    protected var _payload_hashes = mutableListOf<String>()
    protected var _payload_schemas = mutableListOf<String>()
    protected var _payloads = mutableListOf<Payload>()
    protected open var bw: BoundWitness = BoundWitness()

    var _timestamp: Long? = null
    protected var _sourceQuery: String? = null
    protected var _destination: String? = null

    @OptIn(ExperimentalStdlibApi::class)
    val addresses: List<String>
        get() = _signers.map { witness -> witness.addressString }

    open fun signers(signers: List<Account>): BoundWitnessBuilder {
        for (signer in signers) { signer(signer) }
        return this
    }

    open fun signer(signer: Account): BoundWitnessBuilder {
        _signers.add(signer)
        return this
    }

    /** Set the $sourceQuery field (hash of the originating query). */
    fun sourceQuery(sourceQuery: String): BoundWitnessBuilder {
        _sourceQuery = sourceQuery
        return this
    }

    /** Set the $destination field (target address for directed messages). */
    fun destination(destination: String): BoundWitnessBuilder {
        _destination = destination
        return this
    }

    @Throws(XyoValidationException::class)
    fun <T: Payload>payload(schema: String, payload: T): BoundWitnessBuilder {
        payload.validate()
        _payloads.add(payload)
        _payload_hashes.add(payload.hash().toHexString())
        _payload_schemas.add(schema)
        return this
    }

    @Throws(XyoValidationException::class)
    fun payloads(payloads: List<Payload>): BoundWitnessBuilder {
        for (it in payloads) {
            payload(it.schema, it)
        }
        return this
    }

    @OptIn(ExperimentalStdlibApi::class)
    protected suspend fun constructFields() {
        constructFields(bw)
    }

    protected suspend fun constructFields(record: BoundWitness) {
        val signers = _signers.toList()
        record.payload_hashes = _payload_hashes.toList()
        record.payload_schemas = _payload_schemas.toList()
        record.addresses = signers.map { it.addressString }
        record.__sourceQuery = _sourceQuery
        record.__destination = _destination
        network.xyo.client.account.withSigningHistory(signers) { predecessors ->
            record.previous_hashes = predecessors
            val digest = record.dataHash()
            record.__signatures = signers.map { JsonSerializable.bytesToHex(it.sign(digest)) }
        }
    }

    open suspend fun build(): Pair<BoundWitness, List<Payload>> {
        val record = BoundWitness()
        val payloads = _payloads.toList()
        constructFields(record)
        bw = record
        return record to payloads
    }
}
