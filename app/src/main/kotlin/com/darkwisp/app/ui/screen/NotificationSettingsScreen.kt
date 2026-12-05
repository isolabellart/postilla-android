package com.darkwisp.app.ui.screen

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import com.darkwisp.app.R
import com.darkwisp.app.repo.NotificationServiceController
import com.darkwisp.app.repo.PostillaNotificationConfig
import com.darkwisp.app.ui.component.PostillaSettingsTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    userPubkey: String,
    readRelays: List<String>,
    dmRelays: List<String>,
    notifiedNip29Groups: List<Pair<String, String>>,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var config by remember(userPubkey) {
        mutableStateOf(NotificationServiceController.load(context).copy(userPubkey = userPubkey))
    }
    var permissionGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var batteryExempt by remember { mutableStateOf(isBatteryExempt(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (granted && notificationsEnabled && userPubkey.isNotBlank()) {
            val next = config.copy(enabled = true)
            config = next
            NotificationServiceController.apply(context, next)
        } else {
            config = config.copy(enabled = false)
            NotificationServiceController.apply(context, config)
        }
    }

    LaunchedEffect(userPubkey, readRelays, dmRelays, notifiedNip29Groups) {
        if (userPubkey.isNotBlank()) {
            val next = NotificationServiceController.load(context).copy(
                userPubkey = userPubkey,
                readRelays = readRelays,
                dmRelays = dmRelays,
                notifiedNip29Groups = notifiedNip29Groups
            )
            config = next
            if (next.enabled) NotificationServiceController.apply(context, next)
        } else {
            config = NotificationServiceController.load(context).copy(enabled = false, userPubkey = "")
            NotificationServiceController.apply(context, config)
        }
    }

    fun save(next: PostillaNotificationConfig) {
        config = next
        NotificationServiceController.apply(context, next)
    }

    fun onBackgroundToggle(enabled: Boolean) {
        if (!enabled) {
            save(config.copy(enabled = false))
            return
        }
        if (userPubkey.isBlank()) return
        if (!hasNotificationPermission(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            return
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            openAppNotificationSettings(context)
            return
        }
        save(config.copy(enabled = true))
    }

    val batteryText = if (batteryExempt) {
        stringResource(R.string.notifications_battery_exempt)
    } else {
        stringResource(R.string.notifications_battery_restricted)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    PostillaSettingsTitle(
                        stringResource(R.string.drawer_notifications),
                        Icons.Outlined.Notifications
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp).padding(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PreferenceSwitch(
                title = stringResource(R.string.notifications_background_title),
                description = stringResource(R.string.notifications_background_description),
                checked = config.enabled,
                enabled = userPubkey.isNotBlank(),
                onCheckedChange = ::onBackgroundToggle
            )
            if (!permissionGranted || !notificationsEnabled) {
                Text(
                    text = stringResource(R.string.notifications_permission_required),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Button(onClick = { openAppNotificationSettings(context) }) {
                    Text(stringResource(R.string.notifications_open_system_settings))
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.notifications_alert_me_for),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            PreferenceSwitch(
                title = stringResource(R.string.notifications_mentions),
                description = stringResource(R.string.notifications_mentions_description),
                checked = config.mentions,
                enabled = config.enabled,
                onCheckedChange = { save(config.copy(mentions = it)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceSwitch(
                title = stringResource(R.string.notifications_replies),
                description = stringResource(R.string.notifications_replies_description),
                checked = config.replies,
                enabled = config.enabled,
                onCheckedChange = { save(config.copy(replies = it)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceSwitch(
                title = stringResource(R.string.notifications_reactions),
                description = stringResource(R.string.notifications_reactions_description),
                checked = config.reactions,
                enabled = config.enabled,
                onCheckedChange = { save(config.copy(reactions = it)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceSwitch(
                title = stringResource(R.string.notifications_reposts),
                description = stringResource(R.string.notifications_reposts_description),
                checked = config.reposts,
                enabled = config.enabled,
                onCheckedChange = { save(config.copy(reposts = it)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceSwitch(
                title = stringResource(R.string.notifications_direct_messages),
                description = stringResource(R.string.notifications_direct_messages_description),
                checked = config.directMessages,
                enabled = config.enabled,
                onCheckedChange = { save(config.copy(directMessages = it)) }
            )
            if (config.directMessages && dmRelays.isEmpty()) {
                Text(
                    stringResource(R.string.notifications_nip17_relays_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PreferenceSwitch(
                title = stringResource(R.string.notifications_zaps),
                description = stringResource(R.string.notifications_zaps_description),
                checked = config.zaps,
                enabled = config.enabled,
                onCheckedChange = { save(config.copy(zaps = it)) }
            )

            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.notifications_battery_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                batteryText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = {
                    openBatterySettings(context)
                    batteryExempt = isBatteryExempt(context)
                },
                enabled = config.enabled
            ) {
                Text(stringResource(R.string.notifications_battery_button))
            }
            Text(
                stringResource(R.string.notifications_background_limitations),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PreferenceSwitch(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

private fun hasNotificationPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) true
    else ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

private fun isBatteryExempt(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val power = context.getSystemService(PowerManager::class.java) ?: return false
    return power.isIgnoringBatteryOptimizations(context.packageName)
}

private fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openBatterySettings(context: Context) {
    val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        .setData(Uri.parse("package:" + context.packageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching {
        if (request.resolveActivity(context.packageManager) != null) context.startActivity(request)
        else context.startActivity(fallback)
    }.onFailure {
        runCatching { context.startActivity(fallback) }
    }
}
