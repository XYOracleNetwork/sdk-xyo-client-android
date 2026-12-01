package network.xyo.client.android.settings

import android.content.Context
import network.xyo.client.account.model.Account
import network.xyo.client.android.datastore.accounts.AccountPrefsRepository
import network.xyo.client.settings.DefaultXyoSdkSettings
import network.xyo.client.settings.SettingsInterface

class XyoSdk private constructor(context: Context, val settings: SettingsInterface) {
    private val accounts = AccountPrefsRepository(context.applicationContext, settings)

    @Suppress("UNUSED_PARAMETER")
    suspend fun getAccount(context: Context): Account = accounts.getAccount()

    companion object {
        @Volatile private var instance: XyoSdk? = null

        @Synchronized
        fun getInstance(context: Context, settings: SettingsInterface? = null): XyoSdk {
            val current = instance
            return if (current != null && (settings == null || current.settings === settings)) current
            else refresh(context, settings ?: DefaultXyoSdkSettings())
        }

        @Synchronized
        fun refresh(context: Context, settings: SettingsInterface = DefaultXyoSdkSettings()): XyoSdk =
            XyoSdk(context, settings).also { instance = it }

        @Synchronized
        fun resetInstance() { instance = null }
    }
}
