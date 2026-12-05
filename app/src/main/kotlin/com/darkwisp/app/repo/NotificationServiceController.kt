package com.darkwisp.app.repo

import android.content.Context
import com.darkwisp.app.PostillaNotificationService
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

data class PostillaNotificationConfig(
    val enabled: Boolean = false,
    val userPubkey: String = "",
    val readRelays: List<String> = emptyList(),
    val dmRelays: List<String> = emptyList(),
    val notifiedNip29Groups: List<Pair<String, String>> = emptyList(),
    val mentions: Boolean = true,
    val replies: Boolean = true,
    val reactions: Boolean = true,
    val reposts: Boolean = true,
    val directMessages: Boolean = true,
    val zaps: Boolean = true
)

object NotificationServiceController {
    private const val PREFS_NAME = "postilla_background_notifications"
    private const val KEY_CONFIG = "config"

    fun load(context: Context): PostillaNotificationConfig {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CONFIG, null) ?: return PostillaNotificationConfig()
        return runCatching {
            val root = JSONObject(raw)
            PostillaNotificationConfig(
                enabled = root.optBoolean("enabled", false),
                userPubkey = root.optString("userPubkey", ""),
                readRelays = root.optJSONArray("readRelays").toStringList(),
                dmRelays = root.optJSONArray("dmRelays").toStringList(),
                notifiedNip29Groups = root.optJSONArray("nip29Groups").toGroupPairs(),
                mentions = root.optBoolean("mentions", true),
                replies = root.optBoolean("replies", true),
                reactions = root.optBoolean("reactions", true),
                reposts = root.optBoolean("reposts", true),
                directMessages = root.optBoolean("directMessages", true),
                zaps = root.optBoolean("zaps", true)
            )
        }.getOrDefault(PostillaNotificationConfig())
    }

    fun apply(context: Context, config: PostillaNotificationConfig) {
        val app = context.applicationContext
        val root = JSONObject()
            .put("enabled", config.enabled)
            .put("userPubkey", config.userPubkey)
            .put("readRelays", JSONArray(config.readRelays.distinct()))
            .put("dmRelays", JSONArray(config.dmRelays.distinct()))
            .put("nip29Groups", JSONArray().apply {
                config.notifiedNip29Groups.distinct().forEach { (relay, group) ->
                    put(JSONObject().put("relay", relay).put("group", group))
                }
            })
            .put("mentions", config.mentions)
            .put("replies", config.replies)
            .put("reactions", config.reactions)
            .put("reposts", config.reposts)
            .put("directMessages", config.directMessages)
            .put("zaps", config.zaps)

        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIG, root.toString())
            .apply()

        val serviceIntent = android.content.Intent(app, PostillaNotificationService::class.java)
        if (config.enabled && config.userPubkey.isNotBlank()) {
            try {
                ContextCompat.startForegroundService(app, serviceIntent)
            } catch (_: Exception) {
                // The settings screen reports permission and background-start restrictions.
            }
        } else {
            app.stopService(serviceIntent)
        }
    }

    fun updateAccountSources(
        context: Context,
        userPubkey: String,
        readRelays: List<String>,
        dmRelays: List<String>,
        notifiedNip29Groups: List<Pair<String, String>>
    ) {
        val current = load(context)
        if (!current.enabled) return
        apply(
            context,
            current.copy(
                userPubkey = userPubkey,
                readRelays = readRelays,
                dmRelays = dmRelays,
                notifiedNip29Groups = notifiedNip29Groups
            )
        )
    }

    fun updateDmRelays(context: Context, userPubkey: String, dmRelays: List<String>) {
        val current = load(context)
        if (!current.enabled || current.userPubkey != userPubkey) return
        apply(context, current.copy(dmRelays = dmRelays.distinct()))
    }

    fun startIfConfigured(context: Context) {
        val config = load(context)
        if (config.enabled && config.userPubkey.isNotBlank()) apply(context, config)
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        val current = load(app)
        apply(app, current.copy(enabled = false))
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                optString(index).takeIf { it.startsWith("wss://") || it.startsWith("ws://") }
                    ?.let(::add)
            }
        }.distinct()
    }

    private fun JSONArray?.toGroupPairs(): List<Pair<String, String>> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val item = optJSONObject(index) ?: continue
                val relay = item.optString("relay")
                val group = item.optString("group")
                if ((relay.startsWith("wss://") || relay.startsWith("ws://")) && group.isNotBlank()) {
                    add(relay to group)
                }
            }
        }.distinct()
    }
}
