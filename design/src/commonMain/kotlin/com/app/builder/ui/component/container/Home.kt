package com.app.builder.ui.component.container

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.list.ListItem
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/** The areas of the application, each a translation key paired with its icon. */
private val areas: ImmutableList<Pair<String, ImageVector>> = persistentListOf(
    "home_kotlin_multiplatform" to Icons.Default.Devices,
    "home_offline_first" to Icons.Default.CloudOff,
    "home_sync" to Icons.Default.Sync,
    "home_time" to Icons.Default.Schedule,
    "home_push" to Icons.Default.Notifications,
    "home_backend" to Icons.Default.Dns,
    "home_security" to Icons.Default.Lock,
    "home_hardware" to Icons.Default.Nfc,
    "home_accounts" to Icons.Default.ManageAccounts,
    "home_design" to Icons.Default.Palette,
    "home_translations" to Icons.Default.Translate,
    "home_flags" to Icons.Default.Flag,
    "home_telemetry" to Icons.Default.BugReport,
    "home_ui" to Icons.Default.AccountTree,
    "home_testing" to Icons.AutoMirrored.Filled.FactCheck,
    "home_release" to Icons.Default.RocketLaunch,
)

/**
 * The application home: its name and what it is, followed by a card with each of its areas, showing its icon, name and description.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 */
@Composable
fun Home(modifier: Modifier = Modifier) {
    val typography = LocalTypography.current

    LazyColumn(
        modifier = modifier
            .testTag(tag = "home")
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 24.dp),
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                Text(text = getTranslation(key = "home_title"), style = typography.headlineMedium)
                Text(text = getTranslation(key = "home_intro"), style = typography.bodyLarge)
            }
        }
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                Text(text = getTranslation(key = "home_areas"), style = typography.titleMedium)
                Card {
                    areas.forEachIndexed { index, [key, icon] ->
                        if (index > 0) Divider()
                        ListItem(
                            modifier = Modifier.testTag(tag = key),
                            headlineText = getTranslation(key = key),
                            supportingText = getTranslation(key = "${key}_description"),
                            leadingContent = { Icon(imageVector = icon) },
                        )
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun HomePreview() = Preview {
    Home()
}
