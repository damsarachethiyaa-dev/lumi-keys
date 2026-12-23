package com.novakeys.app

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

/**
 * What you just copied or screenshotted, offered in the suggestion row for a short while, like Gboard.
 * Copied text is remembered only in memory; a screenshot is read only when you tap it.
 */
object Recent {
    /** How long a copy or a screenshot is offered for. */
    const val WINDOW_MS = 120_000L

    @Volatile private var clipText: String? = null
    @Volatile private var clipAt = 0L
    /** The copy you pasted or closed; not offered again. */
    @Volatile private var clipDone: String? = null
    /** The screenshot you pasted or closed; not offered again. */
    @Volatile var shotDone = -1L

    fun noteClip(text: String) { clipText = text; clipAt = System.currentTimeMillis() }
    fun pendingClip(): String? = clipText?.takeIf { System.currentTimeMillis() - clipAt < WINDOW_MS && it != clipDone }
    fun clipUsed() { clipDone = clipText }

    /**
     * A phone number, email address or link inside a longer copy, offered on its own like Gboard's "items pulled from
     * recently copied text". Null when the copy is just that item (it is offered whole anyway).
     */
    fun pulledItem(text: String): String? {
        val t = text.trim()
        val found = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.-]+").find(t)?.value
            ?: Regex("https?://\\S+|www\\.\\S+").find(t)?.value?.trimEnd('.', ',', ')', '!')
            ?: Regex("\\+?\\d[\\d \\-()]{7,}\\d").find(t)?.value
        return found?.takeIf { it != t }
    }

    class Shot(val id: Long, val uri: Uri, val takenAt: Long)

    fun canReadShots(ctx: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        return ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
    }

    /** Screenshots from the last [windowMs], newest first, for the clipboard panel (when the setting is on). */
    fun recentShots(ctx: Context, windowMs: Long): List<Shot> {
        if (!Prefs.shots(ctx) || !canReadShots(ctx)) return emptyList()
        val since = (System.currentTimeMillis() - windowMs) / 1000
        val pathCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
        val cols = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED, pathCol, MediaStore.Images.Media.DISPLAY_NAME)
        val out = ArrayList<Shot>()
        runCatching {
            ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols,
                "${MediaStore.Images.Media.DATE_ADDED} >= ?", arrayOf(since.toString()),
                "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && out.size < 12) {
                    val where = (c.getString(2).orEmpty() + " " + c.getString(3).orEmpty()).lowercase()
                    if ("screenshot" !in where) continue
                    val id = c.getLong(0)
                    out.add(Shot(id, ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), c.getLong(1) * 1000))
                }
            }
        }
        return out
    }

    /** The newest screenshot from the last two minutes, if the setting is on and it was not used yet. */
    fun latestShot(ctx: Context): Shot? {
        if (!Prefs.shots(ctx) || !canReadShots(ctx)) return null
        val since = (System.currentTimeMillis() - WINDOW_MS) / 1000
        val pathCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
        val cols = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED, pathCol, MediaStore.Images.Media.DISPLAY_NAME)
        return runCatching {
            ctx.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cols,
                "${MediaStore.Images.Media.DATE_ADDED} >= ?", arrayOf(since.toString()),
                "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val where = (c.getString(2).orEmpty() + " " + c.getString(3).orEmpty()).lowercase()
                    if ("screenshot" !in where) continue
                    if (id == shotDone) return@use null
                    return@use Shot(id, ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), c.getLong(1) * 1000)
                }
                null
            }
        }.getOrNull()
    }

    /** Copies the screenshot into the app's cache and returns a link other apps may read once granted. */
    fun shareable(ctx: Context, shot: Shot): Uri? = runCatching {
        val dir = File(ctx.cacheDir, ShotProvider.DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { if (it.lastModified() < System.currentTimeMillis() - 3_600_000) it.delete() }
        val name = "screenshot_${shot.id}.png"
        val out = File(dir, name)
        if (!out.exists()) ctx.contentResolver.openInputStream(shot.uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
        Uri.parse("content://${ShotProvider.AUTHORITY}/$name")
    }.getOrNull()
}
