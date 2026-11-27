package com.ihe1b.downloader

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.textclassifier.TextClassifier

/**
 * Reads the clipboard the way Android 10+ allows: only while one of our windows has focus.
 * Privacy rules:
 * - a clip is looked at once (its timestamp is remembered), so returning to the app does not
 *   re-read it or show Android's "pasted from clipboard" notice again;
 * - clips marked sensitive (passwords) are never read;
 * - on Android 12+, clips the system classified as "no link" are not read at all;
 * - only the extracted link leaves this object; nothing is stored except a hash (see QuickPrefs).
 */
object ClipboardReader {
    private const val KEY_TS = "clip_last_ts"

    /** Link from a NEW clip, or null. For automatic detection. */
    fun readNewLink(ctx: Context): String? {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return null
        val desc = cm.primaryClipDescription ?: return null
        val prefs = ctx.getSharedPreferences("app", 0)
        val ts = desc.timestamp
        if (ts != 0L && ts <= prefs.getLong(KEY_TS, 0L)) return null
        prefs.edit().putLong(KEY_TS, ts).apply()
        if (!isReadable(desc)) return null
        if (Build.VERSION.SDK_INT >= 31 && desc.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
            desc.getConfidenceScore(TextClassifier.TYPE_URL) <= 0f
        ) return null
        return read(cm, ctx)
    }

    /** Link on the clipboard right now. For an explicit "Paste" tap. */
    fun readLinkNow(ctx: Context): String? {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return null
        val desc = cm.primaryClipDescription ?: return null
        markSeen(ctx) // already handled: do not offer it again as a "new" copied link
        if (!isReadable(desc)) return null
        return read(cm, ctx)
    }

    /** Remembers the current clip as seen (e.g. right after the app copied its own text). */
    fun markSeen(ctx: Context) {
        val ts = ctx.getSystemService(ClipboardManager::class.java)?.primaryClipDescription?.timestamp ?: return
        ctx.getSharedPreferences("app", 0).edit().putLong(KEY_TS, ts).apply()
    }

    private fun isReadable(desc: ClipDescription): Boolean {
        if (!desc.hasMimeType("text/*")) return false
        val sensitive = desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        return !sensitive
    }

    private fun read(cm: ClipboardManager, ctx: Context): String? = try {
        extractUrl(cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString())
    } catch (t: Throwable) { null } // SecurityException when Android denies access: just no link
}

/** Android 13+: asks once for the notification permission so download progress can be shown. */
object NotifPermission {
    fun shouldAsk(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        if (ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        return !ctx.getSharedPreferences("app", 0).getBoolean("asked_notif", false)
    }

    fun markAsked(ctx: Context) = ctx.getSharedPreferences("app", 0).edit().putBoolean("asked_notif", true).apply()
}
