package org.newsms.organizer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.newsms.organizer.core.BackupCrypto

/** Choose a new backup password (typed twice), with a clear warning that it can't be recovered. */
@Composable
fun SetBackupPasswordDialog(changing: Boolean, onDismiss: () -> Unit, onSet: (CharArray) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val tooShort = first.length < BackupCrypto.MIN_PASSWORD_LENGTH
    val mismatch = second.isNotEmpty() && second != first
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (changing) "Change backup password" else "Password-protect backups") },
        text = {
            Column {
                Text(
                    "Backups will be encrypted, so only someone with this password can read them, even if the file " +
                        "is copied to Google Drive or a PC.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Write the password down somewhere safe. If you forget it, protected backups can't be opened. " +
                        "No one can reset it, not even the app.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (changing) Text(
                    "Backups you already made keep their old password.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
                )
                OutlinedTextField(
                    value = first, onValueChange = { first = it }, singleLine = true,
                    label = { Text("Password (at least ${BackupCrypto.MIN_PASSWORD_LENGTH} characters)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                OutlinedTextField(
                    value = second, onValueChange = { second = it }, singleLine = true,
                    label = { Text("Type it again") }, isError = mismatch,
                    supportingText = { if (mismatch) Text("The passwords don't match") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !tooShort && first == second, onClick = { onSet(first.toCharArray()) }) {
                Text(if (changing) "Change password" else "Protect backups")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Ask for the password of a protected backup that this phone can't open on its own (e.g. on a new phone). */
@Composable
fun EnterBackupPasswordDialog(onDismiss: () -> Unit, onEnter: (CharArray) -> Unit) {
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Password-protected backup") },
        text = {
            Column {
                Text("Enter the password that was set when this backup was made.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pw, onValueChange = { pw = it }, singleLine = true, label = { Text("Backup password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(enabled = pw.isNotEmpty(), onClick = { onEnter(pw.toCharArray()) }) { Text("Open backup") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
