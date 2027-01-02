package ai.osmo

import ai.osmo.provider.ProviderRuntime
import ai.osmo.provider.SecretKeystoreStore
import android.app.Application
import android.content.Context

/**
 * Application-scoped holder for [ProviderRuntime] so both ViewModels in the
 * single activity share one instance (and therefore one config/credential
 * source of truth). Constructed once in [onCreate].
 */
class OsmoApplication : Application() {

    lateinit var providerRuntime: ProviderRuntime
        private set

    lateinit var historyRepository: ai.osmo.data.HistoryRepository
        private set

    override fun onCreate() {
        super.onCreate()
        providerRuntime = ProviderRuntime(
            credentials = SecretKeystoreStore(this),
            prefs = this.getSharedPreferences(ProviderRuntime.STORE_NAME, Context.MODE_PRIVATE),
        )
        historyRepository = ai.osmo.data.HistoryRepository(ai.osmo.data.OsmoDatabase.get(this))
    }
}


