package com.example.core.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

/**
 * Type-safe clipboard utility eliminating duplicated unsafe `as ClipboardManager` casts across screens.
 */
object ClipboardHelper {

    /**
     * Copies [text] to the system clipboard under [label].
     * When [isSensitive] is true, marks the clip as sensitive so Android 13+ hides it from clipboard previews.
     *
     * @return `true` if the clipboard service accepted the clip, `false` otherwise.
     */
    fun copyText(
        context: Context,
        label: String,
        text: String,
        isSensitive: Boolean = false,
    ): Boolean {
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return false
        return runCatching {
            val clip = ClipData.newPlainText(label, text)
            if (isSensitive) {
                val extras = PersistableBundle().apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                    } else {
                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                    }
                }
                clip.description.extras = extras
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
