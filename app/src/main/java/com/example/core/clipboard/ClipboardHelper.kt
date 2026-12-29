package com.example.core.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

/**
 * Type-safe clipboard utility eliminating duplicated unsafe `as ClipboardManager` casts across screens
 * and marking sensitive payloads with [ClipDescription.EXTRA_IS_SENSITIVE] on Android 13+.
 */
object ClipboardHelper {

    private fun isLikelySensitiveLabel(label: String): Boolean {
        val lower = label.lowercase()
        return lower.contains("token") ||
            lower.contains("backup") ||
            lower.contains("password") ||
            lower.contains("secret") ||
            lower.contains("key")
    }

    /**
     * Copies [text] to the system clipboard under [label].
     *
     * When [sensitive] is true (or [label] indicates credentials/tokens/backups), marks the clip
     * with [ClipDescription.EXTRA_IS_SENSITIVE] on Android 13+ so the system clipboard overlay
     * masks the preview.
     *
     * @return `true` if the clipboard service accepted the clip, `false` otherwise.
     */
    fun copyText(
        context: Context,
        label: String,
        text: String,
        sensitive: Boolean = isLikelySensitiveLabel(label),
    ): Boolean {
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return false
        return runCatching {
            val clip = ClipData.newPlainText(label, text)
            if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            manager.setPrimaryClip(clip)
            true
        }.getOrDefault(false)
    }

    /**
     * Reads plain text from the primary system clipboard item, or returns an empty string if absent.
     */
    fun readText(context: Context): String {
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return ""
        return runCatching {
            manager.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        }.getOrDefault("")
    }
}
