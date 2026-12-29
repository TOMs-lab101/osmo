package ai.osmo

import ai.osmo.provider.ProviderRuntime
import android.app.Application

/**
 * Application-scoped holder for [ProviderRuntime] so both ViewModels in the
 * single activity share one instance (and therefore one config/credential
 * source of truth). Constructed once in [onCreate].
 */
class OsmoApplication : Application() {

    lateinit var providerRuntime: ProviderRuntime
        private set

    override fun onCreate() {
        super.onCreate()
        providerRuntime = ProviderRuntime(this)
    }
}

