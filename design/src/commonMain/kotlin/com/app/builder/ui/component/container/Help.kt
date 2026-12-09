package com.app.builder.ui.component.container

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyOff
import androidx.compose.material.icons.filled.NoAccounts
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SyncDisabled
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Delete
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

/** The status icons of the top action bar, each a translation key paired with its icon. */
private val statusIcons: ImmutableList<Pair<String, ImageVector>> = persistentListOf(
    "help_session_expired" to Icons.Default.Warning,
    "help_not_synced" to Icons.Default.SyncDisabled,
    "help_clock_untrusted" to Icons.Default.Schedule,
)

/** The buttons of the top action bar, each a translation key paired with its icon. */
private val buttons: ImmutableList<Pair<String, ImageVector>> = persistentListOf(
    "help_back" to Icons.AutoMirrored.Filled.ArrowBack,
    "help_login" to Icons.AutoMirrored.Filled.Login,
    "help_add" to Icons.Default.Add,
    "help_edit" to Icons.Default.Edit,
    "help_save" to Icons.Default.Save,
    "help_cancel" to Icons.Default.Close,
    "help_delete" to Icons.Default.Delete,
    "help_restore" to Icons.Default.Restore,
    "help_filters" to Icons.Default.FilterAlt,
    "help_search" to Icons.Default.Search,
    "help_search_properties" to Icons.AutoMirrored.Filled.ManageSearch,
    "help_sort_direction" to Icons.Default.ArrowUpward,
    "help_sort_property" to Icons.Default.FilterList,
    "help_visible_properties" to Icons.Default.Visibility,
    "help_show_deleted" to Icons.Outlined.Delete,
)

/** The states of the account button of a user, each a translation key paired with its icon. */
private val accountStates: ImmutableList<Pair<String, ImageVector>> = persistentListOf(
    "help_account_active" to Icons.Default.Key,
    "help_account_inactive" to Icons.Default.KeyOff,
    "help_account_none" to Icons.Default.NoAccounts,
)

/**
 * The application help, explaining each status icon and each button of the top action bar, and each state of the account button shown there for a user.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 */
@Composable
fun Help(modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 24.dp),
    ) {
        item { HelpSection(title = "help_status_icons", entries = statusIcons) }
        item { HelpSection(title = "help_buttons", entries = buttons) }
        item { HelpSection(title = "help_account", entries = accountStates) }
    }
}

/**
 * A titled card of help entries, each showing its icon, name and description.
 *
 * @param title The translation key of the section title.
 * @param entries The entries, each a translation key paired with its icon. The key is the entry's name and test tag, and with a `_description` suffix the key of its description.
 */
@Composable
private fun HelpSection(title: String, entries: ImmutableList<Pair<String, ImageVector>>) {
    val typography = LocalTypography.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(space = 8.dp),
    ) {
        Text(text = getTranslation(key = title), style = typography.titleMedium)
        Card {
            entries.forEachIndexed { index, [key, icon] ->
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

@PreviewLightDark
@Composable
private fun HelpPreview() = Preview {
    Help()
}
