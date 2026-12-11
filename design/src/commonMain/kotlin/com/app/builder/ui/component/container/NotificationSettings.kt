package com.app.builder.ui.component.container

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Switch
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.list.ListItem
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A notification type row of the [NotificationSettings].
 *
 * @property name The translation key of the type's name, also the test tag of its row.
 * @property shown Whether notifications of the type are shown.
 */
@Immutable
data class NotificationSetting(
    val name: String,
    val shown: Boolean = true,
)

/**
 * The notification settings: a section with a switch per notification type.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param settings The notification type rows.
 * @param onSettingChange Callback invoked with a type's [NotificationSetting.name] and the new value when its switch is clicked.
 */
@Composable
fun NotificationSettings(
    modifier: Modifier = Modifier,
    settings: ImmutableList<NotificationSetting> = persistentListOf(),
    onSettingChange: (String, Boolean) -> Unit = { _, _ -> },
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 24.dp),
    ) {
        if (settings.isNotEmpty()) item {
            NotificationSettingsSection(title = "notification_settings_types") {
                settings.forEachIndexed { index, setting ->
                    if (index > 0) Divider()
                    ListItem(
                        modifier = Modifier
                            .testTag(tag = setting.name)
                            .clickable { onSettingChange(setting.name, !setting.shown) },
                        headlineText = getTranslation(key = setting.name),
                        trailingContent = {
                            Switch(
                                modifier = Modifier.testTag(tag = "${setting.name}_switch"),
                                checked = setting.shown,
                                onCheckedChange = { onSettingChange(setting.name, it) },
                            )
                        },
                    )
                }
            }
        }
    }
}

/**
 * A titled group of notification settings, rendered as a [Card] of stacked rows.
 *
 * @param modifier The [Modifier] to be applied to the section's layout.
 * @param title The translation key of the section's title, shown above the card.
 * @param content The section's rows, executing inside the card's sequential [ColumnScope].
 */
@Composable
private fun NotificationSettingsSection(
    modifier: Modifier = Modifier,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val typography = LocalTypography.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        Text(text = getTranslation(key = title), style = typography.titleMedium)
        Card(content = content)
    }
}

@PreviewLightDark
@Composable
private fun NotificationSettingsPreview() = Preview {
    NotificationSettings(
        settings = persistentListOf(
            NotificationSetting(name = "Tasks"),
            NotificationSetting(name = "Time Punches", shown = false),
            NotificationSetting(name = "Buildings"),
        ),
    )
}
