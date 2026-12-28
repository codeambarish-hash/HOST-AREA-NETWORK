package com.example.overlay

import android.content.Context

/**
 * Lightweight SharedPreferences persistence for the user's floating Dynamic Island
 * overlay preference so Android process recreation restores state consistently.
 */
class OverlayPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isOverlayEnabled(): Boolean = prefs.getBoolean(KEY_OVERLAY_ENABLED, false)

    fun setOverlayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_OVERLAY_ENABLED, enabled).apply()
    }

    fun hasShownDisclosure(): Boolean = prefs.getBoolean(KEY_DISCLOSURE_SHOWN, false)

    fun markDisclosureShown() {
        prefs.edit().putBoolean(KEY_DISCLOSURE_SHOWN, true).apply()
    }

    fun isPendingEnableAfterGrant(): Boolean = prefs.getBoolean(KEY_PENDING_ENABLE, false)

    fun setPendingEnableAfterGrant(pending: Boolean) {
        prefs.edit().putBoolean(KEY_PENDING_ENABLE, pending).apply()
    }

    fun hasUserExplicitlyDisabled(): Boolean = prefs.getBoolean(KEY_USER_DISABLED, false)

    fun setUserExplicitlyDisabled(disabled: Boolean) {
        prefs.edit().putBoolean(KEY_USER_DISABLED, disabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "han_phase11_overlay_prefs"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_DISCLOSURE_SHOWN = "disclosure_shown"
        private const val KEY_PENDING_ENABLE = "pending_enable_after_grant"
        private const val KEY_USER_DISABLED = "user_explicitly_disabled"
    }
}
