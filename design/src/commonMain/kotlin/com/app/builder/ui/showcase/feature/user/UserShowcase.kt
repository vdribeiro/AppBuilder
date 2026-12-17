package com.app.builder.ui.showcase.feature.user

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.user.User
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.LinkItem
import com.app.builder.ui.component.field.LinkSection
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.feature.user.EditProfile
import com.app.builder.ui.feature.user.LanguageDialog
import com.app.builder.ui.feature.user.NotificationSetting
import com.app.builder.ui.feature.user.NotificationSettings
import com.app.builder.ui.feature.user.UserCard
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.UserList
import com.app.builder.ui.feature.user.UserMultiSelector
import com.app.builder.ui.feature.user.UserProfile
import com.app.builder.ui.feature.user.UserProfileHardware
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the user list, picker, cards, multi selector, notification settings, profile, edit profile and language dialog. */
@Composable
fun UserShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "User list") { UserListPreview() }
        ShowcaseSection(title = "User list as a picker") { UserListPickerPreview() }
        ShowcaseSection(title = "Read-only user card") { UserCardReadOnlyPreview() }
        ShowcaseSection(title = "Editable user card") { UserCardEditablePreview() }
        ShowcaseSection(title = "User multi selector") { UserMultiSelectorPreview() }
        ShowcaseSection(title = "Notification settings") { NotificationSettingsPreview() }
        ShowcaseSection(title = "User profile") { UserProfilePreview() }
        ShowcaseSection(title = "Edit profile") { EditProfilePreview() }
        ShowcaseSection(title = "Language dialog") { LanguageDialogPreview() }
    }
}

/** The fixed instant the sample users were last modified at. */
private val MODIFIED_AT = Instant.parse(input = "2026-11-09T10:00:00Z")

/** Shows a user list with every property, rows with an active, an inactive and no account and a deleted row, selecting the row clicked. */
@Composable
private fun UserListPreview() {
    val items = remember {
        persistentListOf(
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Vitor Ribeiro"), account = true),
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Jane Doe"), account = false),
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "John Roe")),
            UserItem(user = User(modifiedAt = MODIFIED_AT, deletedAt = MODIFIED_AT, name = "Gone")),
        )
    }
    var selectedUuid by remember { mutableStateOf<String?>(value = null) }
    UserList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        visibleProperties = User.Property.entries.toImmutableSet(),
        selectedUuid = selectedUuid,
        onClick = { selectedUuid = it.user.uuid.toString() }
    )
}

/** Shows a user list as a picker, ticking and unticking the row clicked. */
@Composable
private fun UserListPickerPreview() {
    val items = remember {
        persistentListOf(
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Vitor Ribeiro")),
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Jane Doe")),
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "John Roe")),
        )
    }
    var checkedUuids by remember { mutableStateOf<PersistentSet<Uuid>>(value = persistentSetOf(items.first().user.uuid)) }
    UserList(
        modifier = Modifier.height(height = 240.dp),
        items = items,
        visibleProperties = persistentSetOf(User.Property.NAME),
        checkedUuids = checkedUuids,
        onClick = {
            val uuid = it.user.uuid
            checkedUuids = if (uuid in checkedUuids) checkedUuids.removing(element = uuid) else checkedUuids.adding(element = uuid)
        }
    )
}

/** Shows a read-only user card with a linked account. */
@Composable
private fun UserCardReadOnlyPreview() {
    val item = remember { UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Vitor Ribeiro"), account = true) }
    val links = remember { persistentListOf(LinkItem(name = "vribeiro")) }
    UserCard(
        item = item,
        enabled = false,
        links = { LinkSection(label = "user_account", items = links, collapsible = false) }
    )
}

/** Shows an editable user card whose name follows what is typed, with a link button for an account. */
@Composable
private fun UserCardEditablePreview() {
    var item by remember { mutableStateOf(value = UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Vitor Ribeiro"))) }
    UserCard(
        item = item,
        enabled = true,
        onNameChange = { item = item.copy(user = item.user.copy(name = it)) },
        links = { LinkSection(label = "user_account", editing = true, collapsible = false, linkLabel = "user_link_account", onLinkClick = {}) }
    )
}

/** Shows a user multi selector, selecting and unselecting the user toggled. */
@Composable
private fun UserMultiSelectorPreview() {
    val users = remember {
        persistentListOf(
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Tolkien")),
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Bob")),
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Alice")),
            UserItem(user = User(modifiedAt = MODIFIED_AT, name = "Eve")),
        )
    }
    var selectedUsers by remember { mutableStateOf<PersistentList<UserItem>>(value = persistentListOf(users[0], users[1])) }
    UserMultiSelector(
        users = users,
        selectedUsers = selectedUsers,
        onUserToggled = { selectedUsers = if (it in selectedUsers) selectedUsers.removing(element = it) else selectedUsers.adding(element = it) }
    )
}

/** Shows the notification settings, switching the type clicked. */
@Composable
private fun NotificationSettingsPreview() {
    var settings by remember {
        mutableStateOf<ImmutableList<NotificationSetting>>(
            value = persistentListOf(
                NotificationSetting(name = "Tasks"),
                NotificationSetting(name = "Time Punches", shown = false),
                NotificationSetting(name = "Buildings"),
            )
        )
    }
    NotificationSettings(
        modifier = Modifier.height(height = 240.dp),
        settings = settings,
        onSettingChange = { name, shown -> settings = settings.map { if (it.name == name) it.copy(shown = shown) else it }.toImmutableList() }
    )
}

/** Shows a signed-in user profile with every row, switching the hardware clicked. */
@Composable
private fun UserProfilePreview() {
    var hardware by remember {
        mutableStateOf<ImmutableList<UserProfileHardware>>(
            value = persistentListOf(
                UserProfileHardware(name = "NFC", available = true),
                UserProfileHardware(name = "Location"),
            )
        )
    }
    UserProfile(
        modifier = Modifier.height(height = 480.dp),
        guest = false,
        name = "Vitor Ribeiro",
        language = "en",
        onLanguageClick = {},
        appVersion = "1.0.0",
        onAppVersionClick = {},
        hardware = hardware,
        onHardwareChange = { name, enabled -> hardware = hardware.map { if (it.name == name) it.copy(enabled = enabled) else it }.toImmutableList() },
        onNotificationsClick = {},
        onHelpClick = {},
    )
}

/** Shows an edit profile form whose name and avatar URL follow what is typed. */
@Composable
private fun EditProfilePreview() {
    var name by remember { mutableStateOf(value = "Vitor Ribeiro") }
    var avatar by remember { mutableStateOf(value = "") }
    EditProfile(
        name = name,
        onNameValueChange = { name = it },
        avatar = avatar,
        onAvatarValueChange = { avatar = it },
        onSubmit = {}
    )
}

/** Shows a button that opens the language dialog, and the language applied last. */
@Composable
private fun LanguageDialogPreview() {
    var showDialog by remember { mutableStateOf(value = false) }
    var applied by remember { mutableStateOf<String?>(value = null) }
    var selected by remember { mutableStateOf<String?>(value = null) }

    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        Button(text = "Open language dialog", onClick = { showDialog = true })
        Text(text = "Language: ${applied ?: "system"}")
    }

    if (showDialog) {
        LanguageDialog(
            languages = persistentListOf("en", "pt"),
            selectedLanguage = selected,
            onLanguageSelected = { selected = it },
            onApply = {
                applied = selected
                showDialog = false
            },
            onDismiss = {
                selected = applied
                showDialog = false
            }
        )
    }
}

/** Previews [UserShowcase] in light and dark themes. */
@PreviewLightDark
@Composable
private fun UserShowcasePreview() = Preview {
    UserShowcase()
}
