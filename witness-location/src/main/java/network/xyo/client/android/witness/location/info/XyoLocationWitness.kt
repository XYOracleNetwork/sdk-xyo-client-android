package network.xyo.client.android.witness.location.info

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import network.xyo.client.android.witness.DeferredObserver
import network.xyo.client.android.witness.XyoWitness
import network.xyo.client.account.Account
import network.xyo.client.payload.Payload

internal typealias LocationSource = suspend (Context) -> Pair<LocationPayload, LocationPayloadRaw>?

private val deviceLocation: LocationSource = { context ->
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) XyoLocationPayloads.detect(context) else null
}

class DeferredLocationObserver internal constructor(private val source: LocationSource) : DeferredObserver<Payload>() {
    constructor() : this(deviceLocation)

    override suspend fun deferredDetect(context: Context): List<Payload>? = try {
        source(context)?.let { listOf(it.first, it.second) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

class XyoLocationWitness internal constructor(
    address: network.xyo.client.account.model.Account,
    source: LocationSource
) : XyoWitness<Payload>(DeferredLocationObserver(source), address) {
    constructor(address: network.xyo.client.account.model.Account = Account.random()) : this(address, deviceLocation)
    constructor() : this(Account.random(), deviceLocation)
}
