package network.xyo.client.prefs

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.os.Process
import kotlinx.coroutines.runBlocking

/** Installed only in the instrumentation APK, in a second process of the test app. */
class SigningTestProvider : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        require(method == "sign")
        val records = runBlocking { reports(checkNotNull(context), TestProfile(checkNotNull(arg)), "remote") }
        return Bundle().apply {
            putInt("pid", Process.myPid())
            putStringArrayList("records", ArrayList(records))
        }
    }
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?): Int = throw UnsupportedOperationException()
}
