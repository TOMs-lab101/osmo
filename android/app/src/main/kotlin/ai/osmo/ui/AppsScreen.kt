package ai.osmo.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class InstalledApp(val label: String, val packageName: String)

/** Real installed launchable apps; tapping starts an app-control task. */
@Composable
fun AppsScreen(onAppChosen: (String) -> Unit) {
    val context = LocalContext.current
    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        context.packageManager.queryIntentActivities(intent, 0)
            .map { InstalledApp(it.loadLabel(context.packageManager).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }
    Column {
        SectionHeader("Apps", "${apps.size} launchable apps. Tap one to start a task.")
        LazyColumn {
            items(apps) { app ->
                Column(
                    Modifier.fillMaxWidth().clickable { onAppChosen(app.label) }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(app.label, color = OsmoTokens.TextPrimary, fontSize = 16.sp)
                    Text(app.packageName, color = OsmoTokens.TextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}
