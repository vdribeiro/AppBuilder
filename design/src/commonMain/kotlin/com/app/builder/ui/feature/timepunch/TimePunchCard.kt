package com.app.builder.ui.feature.timepunch

import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.core.security.uuid
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.DateTimeField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.MetadataSection
import com.app.builder.ui.core.button.Chip
import com.app.builder.ui.core.card.Card
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getDateTime
import com.app.builder.ui.getTranslation

/**
 * A time punch card, showing every property of the time punch, its warning only when it has one, or none while [item] is `null`.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param item The time punch to show, or `null` while it's still loading.
 * @param enabled Whether the time punch's properties can be edited.
 * @param onUserClick Callback for when the user is clicked while [enabled], or `null` when the user cannot be changed.
 * @param onTimeChange Callback for when the time changes, with the new time as a UTC ISO-8601 string.
 * @param onLocationClick Callback for when the location is clicked, or `null` when the location cannot be opened.
 */
@Composable
fun TimePunchCard(
    modifier: Modifier = Modifier,
    item: TimePunchItem? = null,
    enabled: Boolean = false,
    onUserClick: (() -> Unit)? = null,
    onTimeChange: (String) -> Unit = {},
    onLocationClick: (() -> Unit)? = null,
) {
    val typography = LocalTypography.current
    val timePunch = item?.timePunch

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
            if (enabled && onUserClick != null) Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(space = 4.dp),
            ) {
                Text(
                    text = getTranslation(key = "time_punch_user_name"),
                    maxLines = 1,
                    marquee = true,
                    style = typography.labelMedium
                )
                Chip(
                    modifier = Modifier.testTag(tag = "time_punch_user_pick"),
                    text = item?.userName,
                    onClick = onUserClick
                )
            } else item?.userName?.let {
                FieldValue(
                    modifier = Modifier.testTag(tag = "time_punch_user_name"),
                    label = "time_punch_user_name",
                    value = it
                )
            }
            if (timePunch != null) {
                DateTimeField(
                    modifier = Modifier.testTag(tag = "time_punch_time"),
                    label = "time_punch_time",
                    value = timePunch.time.toString(),
                    editing = enabled,
                    confirmLabel = "time_punch_picker_apply",
                    dismissLabel = "time_punch_picker_cancel",
                    onValueChange = onTimeChange
                )
                FieldValue(
                    modifier = Modifier.testTag(tag = "time_punch_source"),
                    label = "time_punch_source",
                    value = getTranslation(key = timePunch.source.translationKey)
                )
                timePunch.warning?.let {
                    FieldValue(
                        modifier = Modifier.testTag(tag = "time_punch_warning"),
                        label = "time_punch_warning",
                        value = getTranslation(key = it.translationKey)
                    )
                }
            }
            item?.location?.let {
                if (onLocationClick != null) Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(space = 4.dp),
                ) {
                    Text(
                        text = getTranslation(key = "time_punch_location"),
                        maxLines = 1,
                        marquee = true,
                        style = typography.labelMedium
                    )
                    Chip(
                        modifier = Modifier.testTag(tag = "time_punch_location"),
                        text = it,
                        onClick = onLocationClick
                    )
                } else FieldValue(
                    modifier = Modifier.testTag(tag = "time_punch_location"),
                    label = "time_punch_location",
                    value = it
                )
            }
            MetadataSection(
                entries = persistentListOf(
                    "time_punch_uuid" to timePunch?.uuid?.toString(),
                    "time_punch_user_uuid" to timePunch?.userUuid?.toString(),
                    "time_punch_created_at" to timePunch?.createdAt?.let { getDateTime(utc = it.toString()) },
                    "time_punch_modified_at" to timePunch?.modifiedAt?.let { getDateTime(utc = it.toString()) },
                    "time_punch_deleted_at" to timePunch?.deletedAt?.let { getDateTime(utc = it.toString()) },
                )
            )
        }
    }
}

/** The translation key of the time punch source's label. */
private val TimePunch.Source.translationKey: String
    get() = when (this) {
        TimePunch.Source.MANUAL -> "time_punch_source_manual"
        TimePunch.Source.NFC -> "time_punch_source_nfc"
    }

/** The translation key of the time punch warning's label. */
val TimePunch.Warning.translationKey: String
    get() = when (this) {
        TimePunch.Warning.UNREGISTERED -> "time_punch_warning_unregistered"
        TimePunch.Warning.OUT_OF_PLACE -> "time_punch_warning_out_of_place"
        TimePunch.Warning.LOCATION_UNKNOWN -> "time_punch_warning_location_unknown"
    }

@PreviewLightDark
@Composable
private fun TimePunchCardPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "time_punch_user_name" to "User Name",
            "time_punch_time" to "Date and time",
            "time_punch_source" to "Source",
            "time_punch_source_manual" to "Manual",
            "time_punch_location" to "Location",
            "time_punch_modified_at" to "Modified At",
        )
    )
    TimePunchCard(
        item = TimePunchItem(
            timePunch = TimePunch(
                modifiedAt = Instant.parse(input = "2026-11-09T10:00:00Z"),
                userUuid = uuid(),
                time = Instant.parse(input = "2026-11-09T09:00:00Z")
            ),
            userName = "Vitor Ribeiro",
            location = "38.7223, -9.1393"
        ),
        onLocationClick = {}
    )
}

@PreviewLightDark
@Composable
private fun TimePunchCardLoadingPreview() = Preview {
    TimePunchCard()
}
