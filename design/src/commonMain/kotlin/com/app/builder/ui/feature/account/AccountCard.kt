package com.app.builder.ui.feature.account

import kotlin.time.Instant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.user.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.BooleanField
import com.app.builder.ui.component.field.ChoiceField
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.component.image.Avatar
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.divider.Divider
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.getDateTime

/**
 * An account card, with the avatar and name of the user it belongs to on top, followed below a divider by the account's username, password, the ways it can log in, whether its tag is enough to log in or also needs its PIN, shown while the account can log in with a tag, the role that matches its permissions, and its permissions.
 * The user is shown when there is a [user], and the account when there is an [item].
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param user The user the account belongs to, whose name is never editable, or `null` while it's still loading.
 * @param item The account to show, or `null` while it's still loading or when the user has none.
 * @param enabled Whether the account's properties can be edited.
 * @param permissionsEnabled Whether the permissions can be edited, which follows [enabled] unless given.
 * @param onUsernameChange Callback for when the username changes.
 * @param password The password of a new account, or `null` to hide it.
 * @param onPasswordChange Callback for when the password changes.
 * @param onPermissionToggled Callback for when a permission is toggled.
 * @param roles The roles that can be selected. Selecting one applies its permissions.
 * @param role The role that matches the permissions of the account, or `null` when no role matches.
 * @param onRoleSelected Callback for when a role is selected.
 * @param onRoleSaveClick Callback for when the button saving the permissions as a role is clicked, or `null` to hide the button.
 * @param onRoleDeleteClick Callback for when the button deleting the selected role is clicked, or `null` to hide the button.
 * @param onLoginMethodChange Callback for when a login method of the account is switched on or off, with the method and whether it is allowed, or `null` to hide the login methods. They are editable whenever the permissions are.
 * @param onTagLoginTierChange Callback for when the choice between the account's tag being enough to log in and also needing its PIN changes, or `null` to hide the choice, which is also hidden while the account can't log in with a tag. The choice is editable whenever the permissions are.
 * @param actions The buttons acting on the account, shown below the ways it can log in and above its role and permissions.
 */
@Composable
fun AccountCard(
    modifier: Modifier = Modifier,
    user: UserItem? = null,
    item: AccountItem? = null,
    enabled: Boolean = false,
    permissionsEnabled: Boolean = enabled,
    onUsernameChange: (String) -> Unit = {},
    password: String? = null,
    onPasswordChange: (String) -> Unit = {},
    onPermissionToggled: (PermissionItem) -> Unit = {},
    roles: ImmutableList<RoleItem> = persistentListOf(),
    role: RoleItem? = null,
    onRoleSelected: (RoleItem) -> Unit = {},
    onRoleSaveClick: (() -> Unit)? = null,
    onRoleDeleteClick: (() -> Unit)? = null,
    onLoginMethodChange: ((LoginMethod, Boolean) -> Unit)? = null,
    onTagLoginTierChange: ((TagLoginTier) -> Unit)? = null,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    val name = user?.user?.name
    val account = item?.account

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(all = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(name = name, image = user?.avatar, contentDescription = name, size = 56.dp)
                name?.let {
                    TextField(
                        modifier = Modifier.weight(weight = 1f),
                        label = "user_name",
                        value = it,
                        editing = false,
                    )
                }
            }
            Divider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            account?.let {
                TextField(
                    label = "account_username",
                    value = it.username,
                    editing = enabled,
                    onValueChange = onUsernameChange
                )
            }
            password?.let {
                TextField(
                    label = "account_password",
                    value = it,
                    editing = enabled,
                    onValueChange = onPasswordChange,
                    keyboardType = KeyboardType.Password
                )
            }
            if (account != null && onLoginMethodChange != null) LoginMethod.entries.forEach { loginMethod ->
                BooleanField(
                    modifier = Modifier.testTag(tag = "login_method_${loginMethod.name}"),
                    label = loginMethod.translationKey,
                    checked = loginMethod in account.loginMethods,
                    editing = permissionsEnabled,
                    onCheckedChange = { onLoginMethodChange(loginMethod, it) },
                )
            }
            if (account != null && LoginMethod.TAG in account.loginMethods && onTagLoginTierChange != null) ChoiceField(
                label = "account_tag_login_tier",
                selected = account.minTagLoginTier.translationKey,
                options = TagLoginTier.entries.map { it.translationKey }.toImmutableList(),
                editing = permissionsEnabled,
                onSelect = { key -> TagLoginTier.entries.firstOrNull { it.translationKey == key }?.let { onTagLoginTierChange(it) } },
            )
            actions()
            item?.let {
                RoleSelector(
                    enabled = permissionsEnabled,
                    roles = roles,
                    selected = role,
                    onRoleSelected = onRoleSelected,
                    onSaveClick = onRoleSaveClick,
                    onDeleteClick = onRoleDeleteClick
                )
                PermissionSelector(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    enabled = permissionsEnabled,
                    permissions = it.permissions,
                    onPermissionToggled = onPermissionToggled
                )
            }
            MetadataSection(
                entries = persistentListOf(
                    "account_user_uuid" to account?.userUuid?.toString(),
                    "account_modified_at" to account?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "account_deleted_at" to account?.deletedAt?.let { getDateTime(utc = it.toString()) },
                    "account_tag_created_at" to account?.tagCreatedAt?.let { getDateTime(utc = it.toString()) },
                    "account_pin_set_at" to account?.pinSetAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

/** The translation key of the login method's label. */
private val LoginMethod.translationKey: String
    get() = when (this) {
        LoginMethod.PASSWORD -> "account_login_method_password"
        LoginMethod.TAG -> "account_login_method_tag"
    }

/** The translation key of the tier's label. */
private val TagLoginTier.translationKey: String
    get() = when (this) {
        TagLoginTier.TAG -> "account_tag_login_tier_tag"
        TagLoginTier.PIN -> "account_tag_login_tier_pin"
    }

@PreviewLightDark
@Composable
private fun AccountCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_name" to "Name",
            "account_username" to "Username",
            "account_password" to "Password",
            "account_modified_at" to "Modified At",
            "permission_title" to "Permissions",
            "permission_mine" to "Mine",
            "permission_all" to "All",
        )
    )
    val user = UserItem(user = User(name = "Vitor Ribeiro"))
    val account = Account(userUuid = user.user.uuid, modifiedAt = Instant.parse(input = "2026-11-04T10:00:00Z"), username = "vribeiro")
    val permissions = persistentListOf(
        PermissionItem(id = "TASK", name = "Task", actions = persistentListOf(PermissionActionItem(id = "READ", name = "Read", all = true), PermissionActionItem(id = "EDIT", name = "Edit", all = true))),
        PermissionItem(id = "USER", name = "User", actions = persistentListOf(PermissionActionItem(id = "READ", name = "Read", all = true), PermissionActionItem(id = "EDIT", name = "Edit", all = false))),
    )
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        AccountCard(
            user = user,
            item = AccountItem(account = account, permissions = permissions),
            enabled = false
        )
        AccountCard(
            user = user,
            item = AccountItem(account = account, permissions = permissions),
            enabled = true,
            password = ""
        )
    }
}

@PreviewLightDark
@Composable
private fun AccountCardWithoutAccountPreview() = Preview {
    InjectTranslations(translations = mapOf("user_name" to "Name"))
    AccountCard(user = UserItem(user = User(name = "Vitor Ribeiro")))
}
