package network.xyo.client.android.witness.location.info

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import network.xyo.client.android.witness.DeferredObserver
import network.xyo.client.android.witness.XyoWitness
import network.xyo.client.account.Account
import network.xyo.client.payload.Payload

internal typealias LocationSource = suspend (Context) -> Pair<LocationPayload, LocationPayloadRaw>?

private fun deviceLocation(maxAgeMillis: Long? = null): LocationSource {
    require(maxAgeMillis == null || maxAgeMillis >= 0)
    return { context ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) XyoLocationPayloads.detect(context, maxAgeMillis) else null
    }
}

class DeferredLocationObserver internal constructor(private val source: LocationSource) : DeferredObserver<Payload>() {
    @JvmOverloads
    constructor(maxAgeMillis: Long? = null) : this(deviceLocation(maxAgeMillis))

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
    @JvmOverloads
    constructor(
        address: network.xyo.client.account.model.Account = Account.random(),
        maxAgeMillis: Long? = null,
    ) : this(address, deviceLocation(maxAgeMillis))
}
