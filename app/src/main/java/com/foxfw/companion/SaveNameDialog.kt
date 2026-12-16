package com.foxfw.companion

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import com.foxfw.companion.ui.Fox

/**
 * Universal "name this file before saving" prompt for Save-to-device buttons that produce a fresh
 * single artifact with no inherent name: the Fob send/save (FobScreen), the Decode screen's
 * Save-to-Phone/Flipper, and the SubGHz Viewer/Trimmer. (Screens that already carry their own name
 * field — Painter wallpaper, Tag Maker — and the daily-appended CLI logs do their own naming.)
 * Prefilled with
 * [suggested] (a sensible auto-name) and the soft keyboard opens focused on the field. Save hands
 * back the trimmed, path-sanitized base name (callers append their own extension); Cancel or Back
 * dismisses without saving. Illegal filename characters are coerced to '_' as they are typed.
 */
@Composable
fun SaveNameDialog(
    visible: Boolean,
    suggested: String,
    onCancel: () -> Unit,
    onSave: (String) -> Unit,
) {
    if (!visible) return
    var name by remember(visible, suggested) { mutableStateOf(suggested) }
    val focus = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    fun clean() = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
    fun commit() { val n = clean(); if (n.isNotEmpty()) onSave(n) }

    BackHandler(enabled = true) { onCancel() }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Enter file name to save", color = Fox.fg, fontSize = 15.sp) },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commit() }),
            )
        },
        confirmButton = { TextButton(enabled = clean().isNotEmpty(), onClick = { commit() }) { Text("Save", color = Fox.amber) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel", color = Fox.muted) } },
        containerColor = Fox.surface,
    )
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); focus.requestFocus(); kb?.show() }
}
