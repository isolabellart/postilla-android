package com.darkwisp.app.repo

import android.content.Context
import android.content.res.Resources
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class InterfacePreferences(context: Context) {
    enum class TranslationEngine(val key: String) {
        MOZILLA("mozilla"),
        DEEPL("deepl");

        companion object {
            fun fromKey(key: String?): TranslationEngine =
                if (key == DEEPL.key) DEEPL else MOZILLA
        }
    }
    enum class HomeMediaStripMode(val key: String) {
        STORIES("stories"),
        LIVE_STREAMS("live_streams"),
        NONE("none");

        companion object {
            fun fromKey(key: String?): HomeMediaStripMode =
                values().firstOrNull { it.key == key } ?: STORIES
        }
    }

    enum class MediaLayoutStyle(val key: String) {
        GALLERY("gallery"),
        STACK("stack");

        companion object {
            fun fromKey(key: String?): MediaLayoutStyle =
                values().firstOrNull { it.key == key } ?: GALLERY
        }
    }

    /** How the notifications list renders each row. */
    enum class NotificationFeedStyle(val key: String) {
        /**
         * Every row renders its detail (referenced note, zap message, poll,
         * reply composer) inline without a tap — the default.
         */
        EXPANDED("expanded"),

        /** One-line rows; tapping opens a single row at a time (accordion). */
        COMPACT("compact");

        companion object {
            fun fromKey(key: String?): NotificationFeedStyle =
                values().firstOrNull { it.key == key } ?: EXPANDED
        }
    }

    private val prefs = context.getSharedPreferences("wisp_settings", Context.MODE_PRIVATE)
    private val _legacyDmEnabled = MutableStateFlow(prefs.getBoolean(KEY_LEGACY_DM_ENABLED, true))
    val legacyDmEnabled: StateFlow<Boolean> = _legacyDmEnabled

    fun isLegacyDmEnabled(): Boolean = prefs.getBoolean(KEY_LEGACY_DM_ENABLED, true)

    fun setLegacyDmEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LEGACY_DM_ENABLED, enabled).apply()
        _legacyDmEnabled.value = enabled
    }

    fun getAccentColor(): Int = prefs.getInt("accent_color", 0xFFFF9800.toInt())
    fun setAccentColor(colorInt: Int) = prefs.edit().putInt("accent_color", colorInt).apply()

    fun isLargeText(): Boolean = prefs.getBoolean("large_text", false)
    fun setLargeText(enabled: Boolean) = prefs.edit().putBoolean("large_text", enabled).apply()

    fun isHapticFeedbackEnabled(): Boolean = prefs.getBoolean("haptic_feedback_enabled", true)
    fun setHapticFeedbackEnabled(enabled: Boolean) =
        prefs.edit().putBoolean("haptic_feedback_enabled", enabled).apply()

    fun isSwipeTutorialShown(): Boolean = prefs.getBoolean("swipe_tutorial_shown", false)
    fun setSwipeTutorialShown(shown: Boolean) =
        prefs.edit().putBoolean("swipe_tutorial_shown", shown).apply()

    /** The drawer defaults to the right edge; left is available for left-handed use. */
    fun isDrawerOnRight(): Boolean = prefs.getBoolean(KEY_DRAWER_ON_RIGHT, true)
    fun setDrawerOnRight(onRight: Boolean) =
        prefs.edit().putBoolean(KEY_DRAWER_ON_RIGHT, onRight).apply()

    fun isNewNotesButtonHidden(): Boolean = prefs.getBoolean("new_notes_button_hidden", false)
    fun setNewNotesButtonHidden(hidden: Boolean) = prefs.edit().putBoolean("new_notes_button_hidden", hidden).apply()

    fun getTheme(): String = prefs.getString("theme", "custom") ?: "custom"
    fun setTheme(theme: String) = prefs.edit().putString("theme", theme).apply()

    fun isClientTagEnabled(): Boolean = prefs.getBoolean("client_tag_enabled", true)
    fun setClientTagEnabled(enabled: Boolean) = prefs.edit().putBoolean("client_tag_enabled", enabled).apply()

    fun isAutoLoadMedia(): Boolean = prefs.getBoolean("auto_load_media", true)
    fun setAutoLoadMedia(enabled: Boolean) = prefs.edit().putBoolean("auto_load_media", enabled).apply()

    fun isCellularMediaAutoLoadEnabled(): Boolean =
        prefs.getBoolean("media_auto_load_cellular", false)
    fun setCellularMediaAutoLoadEnabled(enabled: Boolean) =
        prefs.edit().putBoolean("media_auto_load_cellular", enabled).apply()

    fun isVideoAutoPlay(): Boolean = prefs.getBoolean("video_auto_play", true)
    fun setVideoAutoPlay(enabled: Boolean) = prefs.edit().putBoolean("video_auto_play", enabled).apply()

    fun getMediaLayoutStyle(): MediaLayoutStyle =
        MediaLayoutStyle.fromKey(prefs.getString("media_layout_style", null))
    fun setMediaLayoutStyle(style: MediaLayoutStyle) =
        prefs.edit().putString("media_layout_style", style.key).apply()

    /**
     * Display density of the notifications list. Defaults to
     * [NotificationFeedStyle.EXPANDED] so the feed reads end-to-end without
     * tapping every row; the user can flip back to the accordion from the
     * notifications top bar or from interface settings.
     */
    fun getNotificationFeedStyle(): NotificationFeedStyle =
        NotificationFeedStyle.fromKey(prefs.getString(KEY_NOTIFICATION_FEED_STYLE, null))
    fun setNotificationFeedStyle(style: NotificationFeedStyle) =
        prefs.edit().putString(KEY_NOTIFICATION_FEED_STYLE, style.key).apply()

    /** Translation target is independent of the app's display language. */
    fun getTranslationTargetLanguage(): String =
        prefs.getString("translation_target_language", "system") ?: "system"

    fun setTranslationTargetLanguage(language: String) =
        prefs.edit().putString("translation_target_language", language).apply()

    /** Mozilla/Bergamot needs an explicit source language; DeepL detects it automatically. */
    fun getTranslationSourceLanguage(): String =
        prefs.getString("translation_source_language", "en")?.takeIf { it.isNotBlank() && it != "system" } ?: "en"

    fun setTranslationSourceLanguage(language: String) =
        prefs.edit().putString("translation_source_language", language).apply()

    fun getResolvedTranslationTargetLanguage(): String {
        val selected = getTranslationTargetLanguage()
        if (selected != "system") return selected
        return Resources.getSystem().configuration.locales[0]?.language
            ?.takeIf { it.isNotBlank() } ?: "en"
    }

    fun getTranslationEngine(): TranslationEngine =
        TranslationEngine.fromKey(prefs.getString("translation_engine", null))

    fun setTranslationEngine(engine: TranslationEngine) =
        prefs.edit().putString("translation_engine", engine.key).apply()

    fun getLanguage(): String = prefs.getString("language", "system") ?: "system"
    fun setLanguage(language: String) = prefs.edit().putString("language", language).apply()

    fun isZapBoltIcon(): Boolean = prefs.getBoolean("zap_bolt_icon", false)
    fun setZapBoltIcon(enabled: Boolean) = prefs.edit().putBoolean("zap_bolt_icon", enabled).apply()

    /** Preserve the previous home-strip selection when upgrading older installs. */
    fun isStoriesHidden(): Boolean = prefs.getBoolean(
        KEY_STORIES_HIDDEN,
        getHomeMediaStripMode() != HomeMediaStripMode.STORIES
    )

    fun setStoriesHidden(hidden: Boolean) {
        val edit = prefs.edit().putBoolean(KEY_STORIES_HIDDEN, hidden)
        if (!hidden) edit.putBoolean(KEY_LIVE_STREAMS_HIDDEN, true)
        edit.apply()
    }

    fun isLiveStreamsHidden(): Boolean = prefs.getBoolean(
        KEY_LIVE_STREAMS_HIDDEN,
        getHomeMediaStripMode() != HomeMediaStripMode.LIVE_STREAMS
    )

    fun setLiveStreamsHidden(hidden: Boolean) {
        val edit = prefs.edit().putBoolean(KEY_LIVE_STREAMS_HIDDEN, hidden)
        if (!hidden) edit.putBoolean(KEY_STORIES_HIDDEN, true)
        edit.apply()
    }

    /** Missing preference means Stories: show the feature on first upgrade. */
    fun getHomeMediaStripMode(): HomeMediaStripMode =
        HomeMediaStripMode.fromKey(prefs.getString(KEY_HOME_MEDIA_STRIP_MODE, null))
    fun setHomeMediaStripMode(mode: HomeMediaStripMode) =
        prefs.edit().putString(KEY_HOME_MEDIA_STRIP_MODE, mode.key).apply()


    fun isStoryViewReceiptsEnabled(): Boolean = prefs.getBoolean("story_view_receipts_enabled", true)
    fun setStoryViewReceiptsEnabled(enabled: Boolean) =
        prefs.edit().putBoolean("story_view_receipts_enabled", enabled).apply()

    fun isAutoDeleteExpiredStories(): Boolean = prefs.getBoolean("delete_expired_stories", true)
    fun setAutoDeleteExpiredStories(enabled: Boolean) =
        prefs.edit().putBoolean("delete_expired_stories", enabled).apply()

    fun isFeedChromeAutoHideEnabled(): Boolean = prefs.getBoolean("feed_chrome_auto_hide", false)
    fun setFeedChromeAutoHideEnabled(enabled: Boolean) = prefs.edit().putBoolean("feed_chrome_auto_hide", enabled).apply()

    fun isPostUndoTimerEnabled(): Boolean = prefs.getBoolean("post_undo_timer_enabled", true)
    fun setPostUndoTimerEnabled(enabled: Boolean) = prefs.edit().putBoolean("post_undo_timer_enabled", enabled).apply()

    fun getPostUndoTimerSeconds(): Int {
        val stored = prefs.getInt("post_undo_timer_seconds", 10)
        return if (stored in postUndoTimerOptions) stored else 10
    }
    fun setPostUndoTimerSeconds(seconds: Int) = prefs.edit().putInt("post_undo_timer_seconds", seconds).apply()

    fun isPostUndoTimerForReplies(): Boolean = prefs.getBoolean("post_undo_timer_for_replies", false)
    fun setPostUndoTimerForReplies(enabled: Boolean) = prefs.edit().putBoolean("post_undo_timer_for_replies", enabled).apply()

    // ── Instant (a.k.a. quick) zaps ─────────────────────────────────────────
    // Hold-to-zap on the post-card fires immediately at the configured
    // amount when enabled; tap still opens the composer.
    //
    // Keys are scoped per-account via activePubkey (companion object) so
    // switching accounts never inherits the previous account's values.
    // Call reload(pubkey) on every account switch to update the scope.

    private fun quickZapKey(base: String): String =
        activePubkey?.let { "${base}_$it" } ?: base

    fun isQuickZapEnabled(): Boolean = prefs.getBoolean(quickZapKey("quick_zap_enabled"), false)
    fun setQuickZapEnabled(enabled: Boolean) =
        prefs.edit().putBoolean(quickZapKey("quick_zap_enabled"), enabled).apply()

    fun getQuickZapAmountSats(): Long =
        prefs.getLong(quickZapKey("quick_zap_amount_sats"), 21L).coerceIn(1L, QUICK_ZAP_MAX_SATS)
    fun setQuickZapAmountSats(amount: Long) {
        // Hard clamp at 10K sats so an instant zap never bypasses the soft
        // confirmation dialog in the ZapSheet (which fires at >10K).
        val clamped = amount.coerceIn(1L, QUICK_ZAP_MAX_SATS)
        prefs.edit().putLong(quickZapKey("quick_zap_amount_sats"), clamped).apply()
    }

    fun getQuickZapAmountFiat(): Double =
        prefs.getString(quickZapKey("quick_zap_amount_fiat"), "0.10")?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.10
    fun setQuickZapAmountFiat(amount: Double) {
        // Fiat clamp happens at fire time against the cached exchange rate
        // (callers in ZapSheet do `min(localFiat, sats→fiat(10_000))`).
        val clamped = amount.coerceAtLeast(0.0)
        prefs.edit().putString(quickZapKey("quick_zap_amount_fiat"), clamped.toString()).apply()
    }

    fun getQuickZapMessage(): String = prefs.getString(quickZapKey("quick_zap_message"), "") ?: ""
    fun setQuickZapMessage(message: String) =
        prefs.edit().putString(quickZapKey("quick_zap_message"), message).apply()

    /**
     * Update the active account scope for instant-zap keys. Call on every
     * account switch AND at initial app launch. On the very first call with
     * a non-null pubkey (activePubkey was null), migrates any values that
     * were stored under the old unscoped keys so existing settings survive
     * the upgrade to per-account storage.
     */
    fun reload(pubkey: String?) {
        val wasNull = activePubkey == null
        activePubkey = pubkey
        if (wasNull && pubkey != null) migrateGlobalIfNeeded(pubkey)
    }

    private fun migrateGlobalIfNeeded(pubkey: String) {
        val migKey = "quick_zap_migrated_v1_$pubkey"
        if (prefs.getBoolean(migKey, false)) return
        val edit = prefs.edit().putBoolean(migKey, true)
        if (!prefs.contains("quick_zap_amount_sats_$pubkey") && prefs.contains("quick_zap_amount_sats"))
            edit.putLong("quick_zap_amount_sats_$pubkey", prefs.getLong("quick_zap_amount_sats", 21L))
        if (!prefs.contains("quick_zap_amount_fiat_$pubkey") && prefs.contains("quick_zap_amount_fiat"))
            prefs.getString("quick_zap_amount_fiat", null)?.let { edit.putString("quick_zap_amount_fiat_$pubkey", it) }
        if (!prefs.contains("quick_zap_enabled_$pubkey") && prefs.contains("quick_zap_enabled"))
            edit.putBoolean("quick_zap_enabled_$pubkey", prefs.getBoolean("quick_zap_enabled", false))
        if (!prefs.contains("quick_zap_message_$pubkey") && prefs.contains("quick_zap_message"))
            prefs.getString("quick_zap_message", null)?.let { edit.putString("quick_zap_message_$pubkey", it) }
        edit.apply()
    }

    companion object {
        /** Shared across all InterfacePreferences instances — updated by reload(). */
        @Volatile var activePubkey: String? = null
        val postUndoTimerOptions = listOf(5, 10, 15, 20, 30)
        const val QUICK_ZAP_MAX_SATS = 10_000L

        /**
         * Pref key backing [NotificationFeedStyle]. Public so observers can
         * filter their `OnSharedPreferenceChangeListener` callbacks by it.
         */
        const val KEY_NOTIFICATION_FEED_STYLE = "notification_feed_style"
        const val KEY_DRAWER_ON_RIGHT = "drawer_on_right"
        const val KEY_HOME_MEDIA_STRIP_MODE = "home_media_strip_mode"
        const val KEY_STORIES_HIDDEN = "stories_hidden"
        const val KEY_LIVE_STREAMS_HIDDEN = "live_streams_hidden"
        private const val KEY_LEGACY_DM_ENABLED = "legacy_dm_enabled"
    }

    /** Reset all interface preferences to defaults (called on full logout). */
    fun reset() {
        prefs.edit()
            .remove("accent_color")
            .remove("theme")
            .remove("large_text")
            .remove("haptic_feedback_enabled")
            .remove("new_notes_button_hidden")
            .remove("zap_bolt_icon")
            .remove("dark_theme")
            .remove("balance_hidden")
            .remove("live_streams_hidden")
            .remove("stories_hidden")
            .remove(KEY_HOME_MEDIA_STRIP_MODE)
            .remove("delete_expired_stories")
            .remove("story_view_receipts_enabled")
            .remove("post_undo_timer_enabled")
            .remove("post_undo_timer_seconds")
            .remove("post_undo_timer_for_replies")
            .remove("media_layout_style")
            .remove("translation_target_language")
            .remove("translation_engine")
            .remove(KEY_NOTIFICATION_FEED_STYLE)
            .remove(KEY_DRAWER_ON_RIGHT)
            .remove(KEY_LEGACY_DM_ENABLED)
            .apply()
        _legacyDmEnabled.value = true
    }
}
