package com.darkwisp.app.ui.component

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Dialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.darkwisp.app.R
import com.darkwisp.app.nostr.Nip49
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Nip49ExportDialog(
    privateKey: ByteArray,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val secret = remember { privateKey.copyOf() }
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var encryptedKey by remember { mutableStateOf<String?>(null) }
    var isEncrypting by remember { mutableStateOf(false) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var showQr by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            secret.fill(0)
            password = ""
            confirmation = ""
            encryptedKey = null
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val value = encryptedKey ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            output.write(value.toByteArray(Charsets.UTF_8))
                            output.flush()
                        } ?: error("Could not open the selected file.")
                    }
                    Toast.makeText(context, context.getString(R.string.nip49_export_saved), Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    exportError = e.message ?: context.getString(R.string.nip49_export_failed)
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isEncrypting) onDismiss() },
        title = { Text(stringResource(R.string.nip49_export_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (encryptedKey == null) {
                    Text(
                        stringResource(R.string.nip49_export_explanation),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; exportError = null },
                        label = { Text(stringResource(R.string.nip49_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it; exportError = null },
                        label = { Text(stringResource(R.string.nip49_confirm_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        stringResource(R.string.nip49_export_ready),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        encryptedKey.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val clip = ClipData.newPlainText("ncryptsec", encryptedKey)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    clip.description.extras = PersistableBundle().apply {
                                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                                    }
                                }
                                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                                Toast.makeText(context, context.getString(R.string.nip49_export_copied), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.nip49_copy)) }
                        OutlinedButton(
                            onClick = { showQr = true },
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.nip49_show_qr)) }
                    }
                    OutlinedButton(
                        onClick = { saveLauncher.launch("postilla-ncryptsec.txt") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.nip49_save_file)) }
                }
                exportError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (encryptedKey == null) {
                Button(
                    enabled = password.length >= 8 && password == confirmation && !isEncrypting,
                    onClick = {
                        isEncrypting = true
                        scope.launch {
                            try {
                                val passwordCopy = password
                                val result = withContext(Dispatchers.Default) {
                                    Nip49.encrypt(secret, passwordCopy)
                                }
                                encryptedKey = result
                                secret.fill(0)
                            } catch (e: Exception) {
                                exportError = e.message ?: context.getString(R.string.nip49_export_failed)
                            } finally {
                                isEncrypting = false
                                password = ""
                                confirmation = ""
                            }
                        }
                    }
                ) {
                    if (isEncrypting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.nip49_encrypt_export))
                    }
                }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_done)) }
            }
        },
        dismissButton = {
            if (encryptedKey == null) {
                TextButton(
                    enabled = !isEncrypting,
                    onClick = onDismiss
                ) { Text(stringResource(R.string.btn_cancel)) }
            }
        }
    )

    if (showQr && encryptedKey != null) {
        Dialog(
            onDismissRequest = { showQr = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(20.dp)
                ) {
                    Image(
                        bitmap = remember(encryptedKey) {
                            generateQrBitmap(encryptedKey.orEmpty(), 640).asImageBitmap()
                        },
                        contentDescription = stringResource(R.string.nip49_qr_content_description),
                        modifier = Modifier.size(280.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.nip49_qr_warning),
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = { showQr = false }) {
                        Text(stringResource(R.string.btn_done))
                    }
                }
            }
        }
    }
}
