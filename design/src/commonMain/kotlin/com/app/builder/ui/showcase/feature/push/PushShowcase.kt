package com.app.builder.ui.showcase.feature.push

import kotlin.time.Instant
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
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
import com.app.builder.ui.feature.push.PushForm
import com.app.builder.ui.feature.push.PushPayloadType
import com.app.builder.ui.feature.push.PushTypeSelector
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.showcase.ShowcaseSection

/** Displays the push form and the push type selector. */
@Composable
fun PushShowcase() {
    Column(
        modifier = Modifier.padding(all = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 32.dp),
    ) {
        ShowcaseSection(title = "Push form") { PushFormPreview() }
        ShowcaseSection(title = "Push type selector") { PushTypeSelectorPreview() }
    }
}

/** Displays a push form whose type, broadcast toggle, title, description and selected users change as they are edited; sending does nothing. */
@Composable
private fun PushFormPreview() {
    val users = remember {
        persistentListOf(
            UserItem(user = User(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Tolkien")),
            UserItem(user = User(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Alice")),
            UserItem(user = User(modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"), name = "Bob")),
        )
    }
    var type by remember { mutableStateOf(value = PushPayloadType.NOTIFICATION) }
    var broadcast by remember { mutableStateOf(value = false) }
    var title by remember { mutableStateOf(value = "New book is out!") }
    var description by remember { mutableStateOf(value = "Check it in stores.") }
    var selectedUsers by remember { mutableStateOf<PersistentList<UserItem>>(value = persistentListOf(users.first())) }
    PushForm(
        modifier = Modifier.height(height = 480.dp),
        type = type,
        onTypeSelected = { type = it },
        broadcast = broadcast,
        onBroadcastChange = { broadcast = it },
        title = title,
        onTitleChange = { title = it },
        description = description,
        onDescriptionChange = { description = it },
        users = users,
        selectedUsers = selectedUsers,
        onUserToggled = { user ->
            selectedUsers = if (user in selectedUsers) selectedUsers.removing(element = user) else selectedUsers.adding(element = user)
        },
        onSendClick = {}
    )
}

/** Displays a push type selector whose selected type changes when another is picked. */
@Composable
private fun PushTypeSelectorPreview() {
    var type by remember { mutableStateOf(value = PushPayloadType.NOTIFICATION) }
    PushTypeSelector(
        type = type,
        onTypeSelected = { type = it }
    )
}

/** Previews the push showcase in light and dark themes. */
@PreviewLightDark
@Composable
private fun PushShowcasePreview() = Preview {
    PushShowcase()
}
