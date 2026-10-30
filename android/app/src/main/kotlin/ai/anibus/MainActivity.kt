package ai.anibus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ai.anibus.ui.AnibusApp

/**
 * Entry point for Anibus. Everything visible is Compose; this activity only
 * hosts the UI surfaces.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AnibusApp()
        }
    }
}
