package com.app.builder.ui.file

import androidx.compose.runtime.Composable
import com.app.builder.data.storage.PickedFile

/**
 * Remembers a function that opens the file picker of the system.
 *
 * @param onPick Invoked with the file the user picked, and not when the user picks none.
 * @return The function opening the picker.
 */
@Composable
expect fun rememberFilePicker(onPick: (PickedFile) -> Unit): () -> Unit
