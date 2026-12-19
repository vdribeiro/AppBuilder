package com.app.builder.ui.feature.registry

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.DateTimeField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.list.EntityRow
import com.app.builder.ui.core.button.Chip
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * The activity of a user in the registry: a card with the user and the range, both of which can be changed, the number of logins and of logins with a tag warning, and the time of the last activity, followed by a row for each item, in the order given.
 * An item row shows the icon of its kind, its title and subject, its time and its text, its note when it has one, and a warning when it has one. A row of an item with a registry can be clicked.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param userName The name of the user the report is for.
 * @param onUserClick Callback for when the user is clicked.
 * @param from The start of the range, as a UTC ISO-8601 string shown as a localized date-time.
 * @param onFromChange Callback for when the start of the range changes, with the new time as a UTC ISO-8601 string.
 * @param to The end of the range, as a UTC ISO-8601 string shown as a localized date-time.
 * @param onToChange Callback for when the end of the range changes, with the new time as a UTC ISO-8601 string.
 * @param logins The number of logins, shown as given.
 * @param tagWarnings The number of logins with a tag that failed the check of its place, shown as given.
 * @param lastActivity The time of the last activity, as a UTC ISO-8601 string shown as a localized date-time, or `null` when there is none.
 * @param items An [ImmutableList] of [RegistryReportItem]s.
 * @param onClick Callback for when the row of an item with a registry is clicked.
 */
@Composable
fun RegistryReport(
    modifier: Modifier = Modifier,
    userName: String? = null,
    onUserClick: () -> Unit = {},
    from: String? = null,
    onFromChange: (String) -> Unit = {},
    to: String? = null,
    onToChange: (String) -> Unit = {},
    logins: String? = null,
    tagWarnings: String? = null,
    lastActivity: String? = null,
    items: ImmutableList<RegistryReportItem> = persistentListOf(),
    onClick: (RegistryReportItem) -> Unit = {},
) {
    val typography = LocalTypography.current

    LazyColumn(
        modifier = modifier
            .testTag(tag = "registry_report")
            .fillMaxSize(),
        horizontalAlignment = Alignment.Start,
    ) {
        item(key = "configuration") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(all = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(space = 4.dp),
                    ) {
                        Text(
                            text = getTranslation(key = "report_registry_user"),
                            maxLines = 1,
                            marquee = true,
                            style = typography.labelMedium
                        )
                        Chip(
                            modifier = Modifier.testTag(tag = "registry_report_user_pick"),
                            text = userName,
                            onClick = onUserClick
                        )
                    }
                    DateTimeField(
                        modifier = Modifier.testTag(tag = "registry_report_from"),
                        label = "report_registry_from",
                        value = from,
                        editing = true,
                        confirmLabel = "report_registry_picker_apply",
                        dismissLabel = "report_registry_picker_cancel",
                        onValueChange = onFromChange
                    )
                    DateTimeField(
                        modifier = Modifier.testTag(tag = "registry_report_to"),
                        label = "report_registry_to",
                        value = to,
                        editing = true,
                        confirmLabel = "report_registry_picker_apply",
                        dismissLabel = "report_registry_picker_cancel",
                        onValueChange = onToChange
                    )
                    FieldValue(
                        modifier = Modifier.testTag(tag = "registry_report_logins"),
                        label = "report_registry_logins",
                        value = logins
                    )
                    FieldValue(
                        modifier = Modifier.testTag(tag = "registry_report_tag_warnings"),
                        label = "report_registry_tag_warnings",
                        value = tagWarnings
                    )
                    FieldValue(
                        modifier = Modifier.testTag(tag = "registry_report_last_activity"),
                        label = "report_registry_last_activity",
                        value = lastActivity?.let { getDateTime(utc = it) }
                    )
                }
            }
        }
        if (items.isEmpty()) item(key = "empty") {
            Text(
                modifier = Modifier
                    .testTag(tag = "registry_report_empty")
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                text = getTranslation(key = "report_registry_empty"),
                style = typography.bodyMedium
            )
        }
        itemsIndexed(items = items, key = { _, item -> item.key }) { index, item ->
            val warning = item.warning?.let { getTranslation(key = it) }
            EntityRow(
                modifier = Modifier
                    .testTag(tag = "registry_report_item_$index")
                    .then(other = if (item.registryUuid != null) Modifier.clickable { onClick(item) } else Modifier),
                headline = listOfNotNull(getTranslation(key = item.title), item.subject?.let { getTranslation(key = it) }).joinToString(separator = " "),
                supporting = listOfNotNull(item.time?.let { getDateTime(utc = it) }, item.text).joinToString(separator = " · "),
                metadata = listOf(item.note?.let { getTranslation(key = it) }, warning),
                leadingContent = { Icon(imageVector = item.kind.icon) },
                trailingContent = if (warning != null) {
                    {
                        Icon(
                            modifier = Modifier.testTag(tag = "registry_report_item_warning_$index"),
                            imageVector = Icons.Default.Warning,
                            contentDescription = warning
                        )
                    }
                } else null
            )
        }
    }
}

/**
 * The kinds of item of a registry report, each with the icon shown for it.
 *
 * @property icon The icon of the kind.
 */
enum class RegistryReportKind(internal val icon: ImageVector) {
    /** An entity was saved. */
    SAVED(icon = Icons.Outlined.Save),
    /** An entity was created. */
    CREATED(icon = Icons.Outlined.AddCircleOutline),
    /** An entity was updated. */
    UPDATED(icon = Icons.Outlined.Edit),
    /** A deleted entity was restored. */
    RESTORED(icon = Icons.Outlined.RestoreFromTrash),
    /** An entity was deleted. */
    DELETED(icon = Icons.Outlined.Delete),
    /** An entity was viewed. */
    VIEWED(icon = Icons.Outlined.Visibility),
    /** A login. */
    LOGIN(icon = Icons.AutoMirrored.Outlined.Login),
    /** A logout. */
    LOGOUT(icon = Icons.AutoMirrored.Outlined.Logout),
    /** A change of a password. */
    PASSWORD(icon = Icons.Outlined.Password),
    /** A change of a PIN. */
    PIN(icon = Icons.Outlined.Pin),
    /** A change of a login tag. */
    TAG(icon = Icons.Outlined.Nfc),
    /** Any other request. */
    OTHER(icon = Icons.Outlined.SwapVert),
}

/**
 * An item of a registry report.
 *
 * @property key A unique identifier of the item.
 * @property kind The kind of the item, which gives its icon.
 * @property title The translation key of the title.
 * @property subject The translation key of what the title is about, shown after it, or `null` when it has none.
 * @property time The time of the item, as a UTC ISO-8601 string shown as a localized date-time, or `null` when it has none.
 * @property text A text shown as given, or `null` when it has none.
 * @property note The translation key of a note about the item, or `null` when it has none.
 * @property warning The translation key of the warning of the item, or `null` when it has none.
 * @property registryUuid The unique identifier of the registry the item is about, or `null` when it is about none.
 */
@Immutable
data class RegistryReportItem(
    val key: String,
    val kind: RegistryReportKind = RegistryReportKind.OTHER,
    val title: String,
    val subject: String? = null,
    val time: String? = null,
    val text: String? = null,
    val note: String? = null,
    val warning: String? = null,
    val registryUuid: String? = null,
)

@PreviewLightDark
@Composable
private fun RegistryReportPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "report_registry_user" to "User",
            "report_registry_from" to "From",
            "report_registry_to" to "To",
            "report_registry_logins" to "Logins",
            "report_registry_tag_warnings" to "NFC Tag logins with a warning",
            "report_registry_last_activity" to "Last activity",
            "report_registry_event_password_login" to "Password login",
            "report_registry_event_tag_login_out_of_place" to "NFC Tag login away from its place",
            "report_registry_tag_warning" to "The NFC Tag failed the check of its place",
            "registry_request_type_post" to "Saved",
            "registry_entity_type_task" to "Task",
        )
    )
    RegistryReport(
        userName = "Vitor Ribeiro",
        from = "2026-11-09T00:00:00Z",
        to = "2026-11-16T00:00:00Z",
        logins = "2",
        tagWarnings = "1",
        lastActivity = "2026-11-10T08:00:00Z",
        items = persistentListOf(
            RegistryReportItem(key = "1", kind = RegistryReportKind.LOGIN, title = "report_registry_event_tag_login_out_of_place", time = "2026-11-10T08:00:00Z", text = "Google Pixel 8", warning = "report_registry_tag_warning", registryUuid = "1"),
            RegistryReportItem(key = "2", kind = RegistryReportKind.SAVED, title = "registry_request_type_post", subject = "registry_entity_type_task", time = "2026-11-09T09:00:00Z", text = "Paint the wall · Google Pixel 8", registryUuid = "2"),
            RegistryReportItem(key = "3", kind = RegistryReportKind.LOGIN, title = "report_registry_event_password_login", time = "2026-11-09T08:00:00Z", text = "Google Pixel 8", registryUuid = "3"),
        )
    )
}
