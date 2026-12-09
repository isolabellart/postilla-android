package com.darkwisp.app.ui.screen

import com.darkwisp.app.ui.component.PostillaBrandMark
import com.darkwisp.app.ui.component.PostillaWordmark

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import androidx.compose.ui.res.stringResource
import com.darkwisp.app.R
import com.darkwisp.app.nostr.RemoteSignerBridge
import com.darkwisp.app.nostr.Nip49
import com.darkwisp.app.ui.component.QrScanner
import com.darkwisp.app.nostr.toHex
import com.darkwisp.app.ui.component.NsecPasteGuard
import com.darkwisp.app.ui.component.TorCornerButton
import com.darkwisp.app.viewmodel.AuthViewModel

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    showSignUp: Boolean = true,
    onAuthenticated: (isNewAccount: Boolean) -> Unit,
    onToggleTor: (Boolean) -> Unit = {},
    onCancel: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val nsecInput by viewModel.nsecInput.collectAsState()
    val error by viewModel.error.collectAsState()
    var nsecVisible by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showNcryptsecPassword by remember { mutableStateOf(false) }
    var ncryptsecPassword by remember { mutableStateOf("") }
    var decryptingNcryptsec by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val signerAvailable = remember { RemoteSignerBridge.isSignerAvailable(context) }

    // Track when signer login completes so we can navigate after the composable
    // is back to RESUMED state (activity result callbacks fire during STARTED,
    // which causes navigateSafe() to silently drop the navigation call).
    var signerLoginComplete by remember { mutableStateOf(false) }
    if (signerLoginComplete) {
        LaunchedEffect(Unit) {
            signerLoginComplete = false
            onAuthenticated(false)
        }
    }

    val signerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data ?: return@rememberLauncherForActivityResult
        val result = data.getStringExtra("result") ?: return@rememberLauncherForActivityResult
        val pkg = data.getStringExtra("package")
        // Amber returns npub bech32 — decode to hex
        val pubkeyHex = if (result.startsWith("npub1")) {
            try { com.darkwisp.app.nostr.Nip19.npubDecode(result).toHex() } catch (_: Exception) { return@rememberLauncherForActivityResult }
        } else {
            result
        }
        viewModel.loginWithSigner(pubkeyHex, pkg)
        signerLoginComplete = true
    }

    DisposableEffect(Unit) {
        NsecPasteGuard.nsecPasteAllowed = true
        onDispose {
            NsecPasteGuard.nsecPasteAllowed = false
            // Don't let a typed-but-unsubmitted key linger in the ViewModel
            // after the user backs out of this screen.
            viewModel.updateNsecInput("")
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (onCancel != null) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            PostillaBrandMark(size = 84.dp)
            PostillaWordmark(fontSize = 36.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.auth_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
    
            Spacer(Modifier.height(16.dp))
    
            if (showSignUp) {
                Button(
                    onClick = {
                        if (viewModel.signUp()) onAuthenticated(true)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.auth_sign_up))
                }
    
                Spacer(Modifier.height(24.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(24.dp))
    
                Text(
                    text = stringResource(R.string.auth_or_log_in_with_key),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
            } else {
                Spacer(Modifier.height(12.dp))
            }
    
    
            OutlinedTextField(
                value = nsecInput,
                onValueChange = { viewModel.updateNsecInput(it) },
                label = { Text(stringResource(R.string.auth_nsec_npub_ncryptsec)) },
                singleLine = true,
                visualTransformation = if (nsecVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { nsecVisible = !nsecVisible }) {
                        Icon(
                            imageVector = if (nsecVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (nsecVisible) stringResource(R.string.auth_hide_key) else stringResource(R.string.auth_show_key)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
    
            Spacer(Modifier.height(12.dp))
    
            OutlinedButton(
                onClick = {
                    val input = nsecInput.trim().removePrefix("nostr:")
                    if (Nip49.isNcryptsec(input)) {
                        showNcryptsecPassword = true
                    } else if (viewModel.logIn()) {
                        // npub/hex logins are watch-only; say so explicitly. A
                        // pasted hex private key is indistinguishable from a
                        // pubkey and would otherwise silently lack posting.
                        if (viewModel.keyRepo.isReadOnly()) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.auth_read_only_notice),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        onAuthenticated(false)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.auth_log_in))
            }
    
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showQrScanner = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.auth_scan_qr))
            }

            if (signerAvailable) {
                Spacer(Modifier.height(24.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(24.dp))
    
                OutlinedButton(
                    onClick = {
                        val permissions = """[{"type":"sign_event","kind":0},{"type":"sign_event","kind":1},{"type":"sign_event","kind":3},{"type":"sign_event","kind":5},{"type":"sign_event","kind":6},{"type":"sign_event","kind":7},{"type":"sign_event","kind":13},{"type":"sign_event","kind":9734},{"type":"sign_event","kind":10000},{"type":"sign_event","kind":10001},{"type":"sign_event","kind":10002},{"type":"sign_event","kind":10030},{"type":"sign_event","kind":10063},{"type":"sign_event","kind":22242},{"type":"sign_event","kind":24242},{"type":"sign_event","kind":30000},{"type":"sign_event","kind":30003},{"type":"sign_event","kind":30030},{"type":"nip44_encrypt"},{"type":"nip44_decrypt"}]"""
                        val intent = RemoteSignerBridge.buildGetPublicKeyIntent(permissions)
                        signerLauncher.launch(intent)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.auth_login_with_signer))
                }
            }
    
            error?.let {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (showNcryptsecPassword) {
            AlertDialog(
                onDismissRequest = {
                    if (!decryptingNcryptsec) {
                        showNcryptsecPassword = false
                        ncryptsecPassword = ""
                    }
                },
                title = { Text(stringResource(R.string.auth_unlock_ncryptsec)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ncryptsecPassword,
                            onValueChange = { ncryptsecPassword = it },
                            label = { Text(stringResource(R.string.auth_ncryptsec_password)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth()
                        )
                        error?.let {
                            Text(
                                text = it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = ncryptsecPassword.isNotEmpty() && !decryptingNcryptsec,
                        onClick = {
                            val encrypted = nsecInput.trim().removePrefix("nostr:")
                            decryptingNcryptsec = true
                            scope.launch {
                                val ok = viewModel.loginWithNcryptsec(encrypted, ncryptsecPassword)
                                decryptingNcryptsec = false
                                if (ok) {
                                    showNcryptsecPassword = false
                                    ncryptsecPassword = ""
                                    onAuthenticated(false)
                                }
                            }
                        }
                    ) {
                        Text(if (decryptingNcryptsec) stringResource(R.string.auth_decrypting) else stringResource(R.string.auth_unlock))
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !decryptingNcryptsec,
                        onClick = {
                            showNcryptsecPassword = false
                            ncryptsecPassword = ""
                        }
                    ) { Text(stringResource(R.string.btn_cancel)) }
                }
            )
        }

        if (showQrScanner) {
            Dialog(
                onDismissRequest = { showQrScanner = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().padding(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.auth_scan_qr), style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { showQrScanner = false }) {
                                Text(stringResource(R.string.btn_cancel))
                            }
                        }
                        QrScanner(
                            onResult = { raw ->
                                val scanned = raw.trim().removePrefix("nostr:")
                                showQrScanner = false
                                when {
                                    Nip49.isNcryptsec(scanned) -> {
                                        viewModel.updateNsecInput(scanned)
                                        nsecVisible = false
                                        showNcryptsecPassword = true
                                    }
                                    scanned.startsWith("nsec1", ignoreCase = true) -> {
                                        viewModel.updateNsecInput(scanned)
                                        if (viewModel.logIn()) onAuthenticated(false)
                                    }
                                    else -> Toast.makeText(
                                        context,
                                        context.getString(R.string.auth_qr_unsupported),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            promptText = stringResource(R.string.auth_scan_key_hint),
                            modifier = Modifier.fillMaxWidth().height(400.dp)
                        )
                    }
                }
            }
        }

        TorCornerButton(
            onToggle = onToggleTor,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(8.dp)
        )
    }
}

/** Superellipse-based squircle shape (n≈5) for smooth continuous-curvature corners. */
private val SquircleShape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val w = size.width
        val h = size.height
        val n = 5.0 // superellipse exponent — higher = more square, lower = more round
        val steps = 360
        for (i in 0 until steps) {
            val angle = 2.0 * Math.PI * i / steps
            val cosA = cos(angle)
            val sinA = sin(angle)
            val x = (w / 2) * abs(cosA).pow(2.0 / n) * sign(cosA) + w / 2
            val y = (h / 2) * abs(sinA).pow(2.0 / n) * sign(sinA) + h / 2
            if (i == 0) path.moveTo(x.toFloat(), y.toFloat())
            else path.lineTo(x.toFloat(), y.toFloat())
        }
        path.close()
        return Outline.Generic(path)
    }
}
