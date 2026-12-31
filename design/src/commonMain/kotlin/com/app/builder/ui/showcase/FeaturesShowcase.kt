package com.app.builder.ui.showcase

import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.AppRegistration
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FilePresent
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Task
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.Preview
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.navigation.NavigationItem
import com.app.builder.ui.core.navigation.NavigationRail
import com.app.builder.ui.showcase.feature.account.AccountShowcase
import com.app.builder.ui.showcase.feature.building.BuildingShowcase
import com.app.builder.ui.showcase.feature.config.ConfigShowcase
import com.app.builder.ui.showcase.feature.devicelocation.DeviceLocationShowcase
import com.app.builder.ui.showcase.feature.equipment.EquipmentShowcase
import com.app.builder.ui.showcase.feature.file.FileShowcase
import com.app.builder.ui.showcase.feature.material.MaterialShowcase
import com.app.builder.ui.showcase.feature.push.PushShowcase
import com.app.builder.ui.showcase.feature.registry.RegistryShowcase
import com.app.builder.ui.showcase.feature.task.TaskShowcase
import com.app.builder.ui.showcase.feature.timepunch.TimePunchShowcase
import com.app.builder.ui.showcase.feature.translation.TranslationShowcase
import com.app.builder.ui.showcase.feature.user.UserShowcase

/** The items for the rail's destinations and the scrollable content beside it, one per feature, in display order. */
private val railSections: List<Triple<String, ImageVector, @Composable () -> Unit>> = listOf(
    Triple("Task", Icons.Default.Task, { TaskShowcase() }),
    Triple("File", Icons.Default.FilePresent, { FileShowcase() }),
    Triple("Time Punch", Icons.Default.Timer, { TimePunchShowcase() }),
    Triple("Material", Icons.Default.Inventory2, { MaterialShowcase() }),
    Triple("Equipment", Icons.Default.Build, { EquipmentShowcase() }),
    Triple("Building", Icons.Default.Apartment, { BuildingShowcase() }),
    Triple("User", Icons.Default.AccountCircle, { UserShowcase() }),
    Triple("Account", Icons.Default.Key, { AccountShowcase() }),
    Triple("Device Location", Icons.Default.GpsFixed, { DeviceLocationShowcase() }),
    Triple("Registry", Icons.Default.AppRegistration, { RegistryShowcase() }),
    Triple("Config", Icons.Default.Settings, { ConfigShowcase() }),
    Triple("Translation", Icons.Outlined.Translate, { TranslationShowcase() }),
    Triple("Push", Icons.Default.Notifications, { PushShowcase() }),
)

/** The catalog of the UI of each feature, with a rail of the features beside their showcases, which scroll to the one selected in the rail. */
@Composable
fun FeaturesShowcase() {
    val state = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val selectedRailIndex by remember { derivedStateOf { state.firstVisibleItemIndex.coerceIn(minimumValue = 0, maximumValue = railSections.lastIndex) } }
    Row {
        NavigationRail(
            scrollable = true,
            items = persistentListOf(
                *railSections.mapIndexed { index, [label, icon, _] ->
                    NavigationItem(
                        text = label,
                        icon = icon,
                        selected = index == selectedRailIndex,
                        onClick = { coroutineScope.launch { state.animateScrollToItem(index = index) } }
                    )
                }.toTypedArray()
            )
        )
        LazyColumn(state = state) {
            railSections.forEach { [title, _, content] ->
                item { CategorySection(title = title, content = content) }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun FeaturesShowcasePreview() = Preview {
    FeaturesShowcase()
}
