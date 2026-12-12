package com.darkwisp.app.ui.screen

import android.app.Activity
import android.app.KeyguardManager
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.darkwisp.app.R

@Composable
internal fun SecretWindow(hide: () -> Unit) {
    val window = LocalContext.current.findFragmentActivity()?.window
    val owner = LocalLifecycleOwner.current
    val clear by rememberUpdatedState(hide)
    DisposableEffect(window, owner) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val alreadySecure = ((window?.attributes?.flags ?: 0) and flag) != 0
        window?.addFlags(flag)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) clear()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            clear()
            if (!alreadySecure) window?.clearFlags(flag)
        }
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun rememberCredentialCheck(title: String, reason: String, success: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val activity = context.findFragmentActivity()
    val currentSuccess by rememberUpdatedState(success)
    val owner = LocalLifecycleOwner.current
    var pending by remember { mutableStateOf(false) }
    val authorize = {
        if (pending && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) currentSuccess()
        pending = false
    }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) authorize() else pending = false
    }
    DisposableEffect(owner) { onDispose { pending = false } }
    return checkCredentials@{
        if (pending) return@checkCredentials
        try {
            val host = checkNotNull(activity)
            val manager = checkNotNull(context.getSystemService(KeyguardManager::class.java))
            check(manager.isDeviceSecure)
            pending = true
            if (Build.VERSION.SDK_INT < 30) {
                legacy.launch(checkNotNull(manager.createConfirmDeviceCredentialIntent(title, reason)))
            } else {
                val type = BiometricManager.Authenticators.DEVICE_CREDENTIAL
                check(BiometricManager.from(host).canAuthenticate(type) == BiometricManager.BIOMETRIC_SUCCESS)
                val callback = object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = authorize()
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { pending = false }
                }
                BiometricPrompt(host, ContextCompat.getMainExecutor(host), callback).authenticate(
                    BiometricPrompt.PromptInfo.Builder().setTitle(title).setDescription(reason)
                        .setAllowedAuthenticators(type).build()
                )
            }
        } catch (_: Exception) {
            pending = false
            Toast.makeText(context, R.string.secure_lock_required, Toast.LENGTH_LONG).show()
        }
    }
}
