package com.app.builder.ui.feature.user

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
import com.app.builder.data.theme.ThemeMode
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.image.Avatar
import com.app.builder.ui.core.button.Switch
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.core.list.LazyColumn
import com.app.builder.ui.core.list.ListItem
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A hardware row of the [UserProfile].
 *
 * @property name The translation key of the hardware's name, also the test tag of its row.
 * @property available Whether the hardware is available on this device.
 * @property enabled Whether the hardware is switched on.
 */
@Immutable
data class UserProfileHardware(
    val name: String,
    val available: Boolean = false,
    val enabled: Boolean = true,
)

/**
 * A user profile, showing the user's avatar and full name followed by grouped sections of settings.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param guest true if it is a guest account, false otherwise.
 * @param name The user's full name, shown below the avatar.
 * @param image The user's avatar image.
 * @param language The ISO code of the language the app is shown in, shown translated.
 * @param onLanguageClick Callback invoked when language is clicked, or `null` for a language row that can't be clicked.
 * @param themeMode The color scheme the app displays, shown translated.
 * @param onThemeClick Callback invoked when theme is clicked, or `null` for a theme row that can't be clicked.
 * @param appVersion The app version, shown as an informative label.
 * @param onAppVersionClick Callback invoked when the app version is clicked, or `null` for an app version row that can't be clicked.
 * @param onUserClick Callback invoked when user details is clicked, or `null` to hide user details.
 * @param onAccountClick Callback invoked when account details is clicked, or `null` to hide account details.
 * @param onChangePasswordClick Callback invoked when change password is clicked, or `null` to hide change password.
 * @param onChangePinClick Callback invoked when PIN is clicked, or `null` to hide PIN.
 * @param hardware The hardware rows, each with a switch, drawn disabled while the hardware is unavailable.
 * @param onHardwareChange Callback invoked with a hardware's [UserProfileHardware.name] and the new value when its switch is clicked.
 * @param onNavigationOrderClick Callback invoked when navigation order is clicked, or `null` to hide navigation order.
 * @param onNotificationsClick Callback invoked when notifications is clicked, or `null` to hide notifications.
 * @param onJobsClick Callback invoked when jobs is clicked, or `null` to hide jobs.
 * @param onLogoutClick Callback invoked when logout is clicked.
 * @param onResetClick Callback invoked when reset is clicked.
 * @param onHelpClick Callback invoked when help is clicked, or `null` to hide help.
 * @param onSendFeedbackClick Callback invoked when send feedback is clicked.
 * @param onCopyrightClick Callback invoked when copyright is clicked.
 * @param onPrivacyPolicyClick Callback invoked when privacy policy is clicked.
 */
@Composable
fun UserProfile(
    modifier: Modifier = Modifier,
    guest: Boolean = true,
    name: String? = null,
    image: Image? = null,
    language: String = "",
    onLanguageClick: (() -> Unit)? = null,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeClick: (() -> Unit)? = null,
    appVersion: String = "",
    onAppVersionClick: (() -> Unit)? = null,
    onUserClick: (() -> Unit)? = null,
    onAccountClick: (() -> Unit)? = null,
    onChangePasswordClick: (() -> Unit)? = {},
    onChangePinClick: (() -> Unit)? = null,
    hardware: ImmutableList<UserProfileHardware> = persistentListOf(),
    onHardwareChange: (String, Boolean) -> Unit = { _, _ -> },
    onNavigationOrderClick: (() -> Unit)? = null,
    onNotificationsClick: (() -> Unit)? = null,
    onJobsClick: (() -> Unit)? = null,
    onLogoutClick: () -> Unit = {},
    onResetClick: () -> Unit = {},
    onHelpClick: (() -> Unit)? = null,
    onSendFeedbackClick: () -> Unit = {},
    onCopyrightClick: () -> Unit = {},
    onPrivacyPolicyClick: () -> Unit = {},
) {
    val typography = LocalTypography.current

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 24.dp),
    ) {
        if (!guest) item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(space = 8.dp),
            ) {
                Avatar(name = name, image = image, size = 96.dp, contentDescription = name)
                Text(text = name.orEmpty(), style = typography.titleLarge)
            }
        }

        if (!guest) item {
            UserProfileSection(title = "profile_account") {
                if (onUserClick != null) {
                    ListItem(
                        modifier = Modifier
                            .testTag(tag = "profile_user_details")
                            .clickable { onUserClick() },
                        headlineText = getTranslation(key = "profile_user_details"),
                    )
                    Divider()
                }
                if (onAccountClick != null) {
                    ListItem(
                        modifier = Modifier
                            .testTag(tag = "profile_account_details")
                            .clickable { onAccountClick() },
                        headlineText = getTranslation(key = "profile_account_details"),
                    )
                    Divider()
                }
                if (onChangePasswordClick != null) {
                    ListItem(
                        modifier = Modifier.clickable { onChangePasswordClick() },
                        headlineText = getTranslation(key = "profile_change_password"),
                    )
                    Divider()
                }
                if (onChangePinClick != null) {
                    ListItem(
                        modifier = Modifier.clickable { onChangePinClick() },
                        headlineText = getTranslation(key = "profile_change_pin"),
                    )
                    Divider()
                }
                ListItem(
                    modifier = Modifier.clickable { onLogoutClick() },
                    headlineText = getTranslation(key = "profile_logout"),
                )
            }
        }

        item {
            UserProfileSection(title = "profile_device") {
                ListItem(
                    modifier = Modifier
                        .testTag(tag = "language")
                        .then(other = onLanguageClick?.let { Modifier.clickable { it() } } ?: Modifier),
                    headlineText = getTranslation(key = "profile_language"),
                    trailingContent = { Text(text = getTranslation(key = "profile_language_$language"), style = typography.bodyMedium) },
                )
                Divider()
                ListItem(
                    modifier = Modifier
                        .testTag(tag = "theme")
                        .then(other = onThemeClick?.let { Modifier.clickable { it() } } ?: Modifier),
                    headlineText = getTranslation(key = "profile_theme"),
                    trailingContent = { Text(text = getTranslation(key = themeMode.profileTranslationKey), style = typography.bodyMedium) },
                )
                if (onNavigationOrderClick != null) {
                    Divider()
                    ListItem(
                        modifier = Modifier
                            .testTag(tag = "profile_navigation_order")
                            .clickable { onNavigationOrderClick() },
                        headlineText = getTranslation(key = "profile_navigation_order"),
                    )
                }
                if (onNotificationsClick != null) {
                    Divider()
                    ListItem(
                        modifier = Modifier
                            .testTag(tag = "profile_notifications")
                            .clickable { onNotificationsClick() },
                        headlineText = getTranslation(key = "profile_notifications"),
                    )
                }
                if (onJobsClick != null) {
                    Divider()
                    ListItem(
                        modifier = Modifier
                            .testTag(tag = "profile_jobs")
                            .clickable { onJobsClick() },
                        headlineText = getTranslation(key = "profile_jobs"),
                    )
                }
                hardware.forEach { item ->
                    Divider()
                    ListItem(
                        modifier = Modifier
                            .testTag(tag = item.name)
                            .clickable(enabled = item.available) { onHardwareChange(item.name, !item.enabled) },
                        enabled = item.available,
                        headlineText = getTranslation(key = item.name),
                        trailingContent = {
                            Switch(
                                modifier = Modifier.testTag(tag = "${item.name}_switch"),
                                enabled = item.available,
                                checked = item.enabled,
                                onCheckedChange = { onHardwareChange(item.name, it) },
                            )
                        },
                    )
                }
                if (!guest) {
                    Divider()
                    ListItem(
                        modifier = Modifier.clickable { onResetClick() },
                        headlineText = getTranslation(key = "profile_reset"),
                    )
                }
            }
        }

        item {
            UserProfileSection(title = "profile_about") {
                if (onHelpClick != null) {
                    ListItem(
                        modifier = Modifier.clickable { onHelpClick() },
                        headlineText = getTranslation(key = "profile_help"),
                    )
                    Divider()
                }
                ListItem(
                    modifier = Modifier.clickable { onSendFeedbackClick() },
                    headlineText = getTranslation(key = "profile_send_feedback"),
                )
                Divider()
                ListItem(
                    modifier = Modifier.clickable { onCopyrightClick() },
                    headlineText = getTranslation(key = "profile_copyright"),
                )
                Divider()
                ListItem(
                    modifier = Modifier.clickable { onPrivacyPolicyClick() },
                    headlineText = getTranslation(key = "profile_privacy_policy"),
                )
                Divider()
                ListItem(
                    modifier = Modifier
                        .testTag(tag = "app_version")
                        .then(other = onAppVersionClick?.let { Modifier.clickable { it() } } ?: Modifier),
                    headlineText = getTranslation(key = "profile_app_version"),
                    trailingContent = { Text(text = appVersion, style = typography.bodyMedium) },
                )
            }
        }
    }
}

/**
 * A titled group of related settings, rendered as a [Card] of stacked rows.
 *
 * @param modifier The [Modifier] to be applied to the section's layout.
 * @param title The section's title, translated, shown above the card.
 * @param content The section's rows, executing inside the card's sequential [ColumnScope].
 */
@Composable
private fun UserProfileSection(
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

/** The translation key of the mode's label in the profile. */
private val ThemeMode.profileTranslationKey: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "profile_theme_system"
        ThemeMode.LIGHT -> "profile_theme_light"
        ThemeMode.DARK -> "profile_theme_dark"
    }

@PreviewLightDark
@Composable
private fun UserProfilePreview() = Preview {
    UserProfile(
        name = "Vitor Ribeiro",
        language = "en",
        appVersion = "1.0.0",
        guest = false,
        onUserClick = {},
        hardware = persistentListOf(
            UserProfileHardware(name = "NFC", available = true),
            UserProfileHardware(name = "Location"),
        ),
        onNavigationOrderClick = {},
        onNotificationsClick = {},
        onJobsClick = {},
        onHelpClick = {},
    )
}
