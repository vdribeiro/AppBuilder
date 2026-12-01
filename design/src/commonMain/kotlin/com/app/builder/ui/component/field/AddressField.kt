package com.app.builder.ui.component.field

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.getTranslation

/**
 * A place property: its postal address on a line, its latitude and longitude side by side below it and a button below them, to fill the coordinates while [editing] and to show the place on a map otherwise.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param editing Whether the values can be changed.
 * @param addressLabel The label of the address, translated.
 * @param address The postal address, or `null` to hide it.
 * @param onAddressChange Callback for when the address changes.
 * @param latitudeLabel The label of the latitude, translated.
 * @param latitude The latitude as typed, or `null` to hide it.
 * @param onLatitudeChange Callback for when the latitude changes.
 * @param latitudeError Whether the latitude is invalid.
 * @param longitudeLabel The label of the longitude, translated.
 * @param longitude The longitude as typed, or `null` to hide it.
 * @param onLongitudeChange Callback for when the longitude changes.
 * @param longitudeError Whether the longitude is invalid.
 * @param useLocationLabel The label of the button filling the coordinates, translated.
 * @param onUseLocationClick Callback for filling the coordinates while [editing], or `null` to hide the button.
 * @param showMapLabel The label of the button showing the place on a map, translated.
 * @param onShowMapClick Callback for showing the place on a map while not [editing], or `null` to hide the button.
 */
@Composable
fun AddressField(
    modifier: Modifier = Modifier,
    editing: Boolean = false,
    addressLabel: String = "",
    address: String? = null,
    onAddressChange: (String) -> Unit = {},
    latitudeLabel: String = "",
    latitude: String? = null,
    onLatitudeChange: (String) -> Unit = {},
    latitudeError: Boolean = false,
    longitudeLabel: String = "",
    longitude: String? = null,
    onLongitudeChange: (String) -> Unit = {},
    longitudeError: Boolean = false,
    useLocationLabel: String = "",
    onUseLocationClick: (() -> Unit)? = null,
    showMapLabel: String = "",
    onShowMapClick: (() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        address?.let {
            TextField(
                modifier = Modifier.testTag(tag = addressLabel),
                label = addressLabel,
                value = it,
                editing = editing,
                onValueChange = onAddressChange,
                maxLines = Int.MAX_VALUE
            )
        }
        if (latitude != null || longitude != null) Row(modifier = Modifier.fillMaxWidth()) {
            latitude?.let {
                TextField(
                    modifier = Modifier
                        .weight(weight = 1f)
                        .testTag(tag = latitudeLabel),
                    label = latitudeLabel,
                    value = it,
                    editing = editing,
                    onValueChange = onLatitudeChange,
                    keyboardType = KeyboardType.Decimal,
                    isError = latitudeError
                )
            }
            longitude?.let {
                TextField(
                    modifier = Modifier
                        .weight(weight = 1f)
                        .testTag(tag = longitudeLabel),
                    label = longitudeLabel,
                    value = it,
                    editing = editing,
                    onValueChange = onLongitudeChange,
                    keyboardType = KeyboardType.Decimal,
                    isError = longitudeError
                )
            }
        }
        if (editing && onUseLocationClick != null) Button(
            modifier = Modifier
                .testTag(tag = useLocationLabel)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            text = getTranslation(key = useLocationLabel),
            content = { Icon(imageVector = Icons.Filled.MyLocation) },
            onClick = { onUseLocationClick() }
        )
        if (!editing && onShowMapClick != null) Button(
            modifier = Modifier
                .testTag(tag = showMapLabel)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            text = getTranslation(key = showMapLabel),
            content = { Icon(imageVector = Icons.Filled.Map) },
            onClick = { onShowMapClick() }
        )
    }
}

@PreviewLightDark
@Composable
private fun AddressFieldPreview() = Preview {
    Column {
        AddressField(
            addressLabel = "Address",
            address = "Rua de Santa Catarina 1, Porto",
            latitudeLabel = "Latitude",
            latitude = "41.1579",
            longitudeLabel = "Longitude",
            longitude = "-8.6291",
            showMapLabel = "Show on a map",
            onShowMapClick = {}
        )
        AddressField(
            editing = true,
            addressLabel = "Address",
            address = "Rua de Santa Catarina 1, Porto",
            latitudeLabel = "Latitude",
            latitude = "91",
            latitudeError = true,
            longitudeLabel = "Longitude",
            longitude = "-8.6291",
            useLocationLabel = "Use my location",
            onUseLocationClick = {}
        )
        AddressField(
            latitudeLabel = "Latitude",
            latitude = "38.7223",
            longitudeLabel = "Longitude",
            longitude = "-9.1393"
        )
    }
}
