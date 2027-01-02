package ai.osmo

import ai.osmo.control.PhoneToolCatalog
import ai.osmo.conversation.ConversationViewModel
import ai.osmo.provider.ProviderRuntime
import ai.osmo.ui.OsmoApp
import ai.osmo.ui.SettingsViewModel
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/**
 * Entry point for Osmo. Everything visible is Compose; this activity only
 * hosts the UI surfaces. Both ViewModels share the application-scoped
 * [ProviderRuntime] so Settings and the conversation always agree on which
 * providers/credentials/models exist.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appRuntime = (application as OsmoApplication).providerRuntime
        val factory = viewModelFactory {
            initializer {
                ConversationViewModel(
                    providerRuntime = appRuntime,
                    tools = PhoneToolCatalog.createRegistry(),
                    history = (application as OsmoApplication).historyRepository,
                )
            }
            initializer {
                SettingsViewModel(appRuntime)
            }
        }
        val conversationViewModel = obtainViewModel(ConversationViewModel::class.java, factory)
        val settingsViewModel = obtainViewModel(SettingsViewModel::class.java, factory)
        setContent {
            OsmoApp(conversationViewModel, settingsViewModel, (application as OsmoApplication).historyRepository)
        }
    }

    private fun <T : ViewModel> obtainViewModel(
        modelClass: Class<T>,
        factory: ViewModelProvider.Factory,
    ): T = ViewModelProvider(this, factory).get(modelClass)
}


