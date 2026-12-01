package network.xyo.client.witness

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import kotlinx.coroutines.runBlocking
import network.xyo.client.android.witness.location.info.*
import network.xyo.client.witness.types.WitnessResult
import org.junit.Assert.*
import org.junit.Test

@SdkSuppress(minSdkVersion = 26)
class WitnessLocationHandlerTest {
    @Test
    fun handlerCapturesSuccessiveSyntheticReportsLocally() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val handler = WitnessLocationHandler { account ->
            XyoLocationWitness(account) { XyoLocationCurrent.fromLocation(syntheticFix()) }
        }
        suspend fun report() = (handler.witness(context, arrayListOf()) as WitnessResult.Success).data
        val first = report()
        val second = report()
        assertTrue(first.second is LocationPayload)
        assertTrue(first.third is LocationPayloadRaw)
        assertEquals(listOf(first.first!!.dataHash().toHexString()), second.first!!.previous_hashes)
    }
}
