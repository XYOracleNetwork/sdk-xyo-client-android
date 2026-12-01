package network.xyo.client.witness

import android.content.Context
import android.location.Location
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import network.xyo.client.account.Account
import network.xyo.client.android.witness.XyoPanel
import network.xyo.client.android.witness.location.info.*
import org.junit.Assert.*
import org.junit.Test

internal fun syntheticFix() = Location("fixture").apply {
    latitude = 12.34567
    longitude = -23.45678
    altitude = 45.6789
    speed = 4.567f
    bearing = 56.789f
    time = 1_700_000_000_000L
    elapsedRealtimeNanos = 1_000_000L
}

@SdkSuppress(minSdkVersion = 26)
class LocationWitnessTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun panelCapturesBothSignedPayloadsLocally() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val account = Account.random()
        val fix = syntheticFix()
        val witness = XyoLocationWitness(account) { XyoLocationCurrent.fromLocation(fix) }
        val report = XyoPanel(context, account, arrayListOf(), listOf(witness)).reportAsyncQuery()
        val payloads = report.payloads!!
        assertEquals(listOf(LocationPayload.SCHEMA, LocationPayloadRaw.SCHEMA), payloads.map { it.schema })
        val location = (payloads.first() as LocationPayload).currentLocation!!
        assertEquals(fix.time, location.timestamp)
        assertEquals(fix.latitude, location.coords.latitude, 0.0)
        assertEquals(fix.time, (payloads.last() as LocationPayloadRaw).time)
        assertEquals(payloads.map { it.hash().toHexString() }, report.bw.payload_hashes)
        assertTrue(report.apiResults!!.isEmpty())
        val ui = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        val logs = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            ui.executeShellCommand("logcat -d --pid=" + android.os.Process.myPid() + " -s xyoClient")
        ).bufferedReader().use { it.readText() }
        for (value in listOf(fix.latitude, fix.longitude, fix.altitude, fix.speed, fix.bearing)) {
            assertFalse(logs.contains(value.toString()))
        }
        assertNull(XyoLocationCurrent.fromLocation(fix, 1, 2_000_001))
        assertNotNull(XyoLocationCurrent.fromLocation(fix, 1, 2_000_000))
    }
}
