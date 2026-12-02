package network.xyo.client.android.witness.location.info

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi

class XyoLocationPayloads {
    companion object {

        @RequiresApi(Build.VERSION_CODES.O)
        @SuppressLint("MissingPermission")
        @JvmOverloads
        suspend fun detect(context: Context, maxAgeMillis: Long? = null): Pair<LocationPayload, LocationPayloadRaw>? {
            return XyoLocationCurrent.detect(context, maxAgeMillis)
        }
    }
}
