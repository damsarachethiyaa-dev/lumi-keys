package com.novakeys.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Clipboard history, like Gboard's: what you copy is kept for an hour, pinned items for good. Stored in the app's
 * private files on this phone only. Used from the main thread.
 */
object ClipStore {
    class Item(val text: String, var time: Long, var pinned: Boolean)

    const val KEEP_MS = 3_600_000L
    private const val FILE = "lumi_clips.json"
    private const val MAX_UNPINNED = 30
    private val items = ArrayList<Item>()   // newest first
    private var loaded = false

    private fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val f = File(ctx.applicationContext.filesDir, FILE)
            if (!f.exists()) return
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                items.add(Item(o.getString("t"), o.getLong("at"), o.optBoolean("pin")))
            }
        }
    }

    private fun save(ctx: Context) {
        val arr = JSONArray()
        for (it in items) arr.put(JSONObject().put("t", it.text).put("at", it.time).put("pin", it.pinned))
        val dir = ctx.applicationContext.filesDir
        val text = arr.toString()
        Thread { runCatching { File(dir, "$FILE.tmp").apply { writeText(text); renameTo(File(dir, FILE)) } } }.start()
    }

    private fun trim() {
        val now = System.currentTimeMillis()
        items.removeAll { !it.pinned && now - it.time > KEEP_MS }
        val loose = items.filter { !it.pinned }
        if (loose.size > MAX_UNPINNED) items.removeAll(loose.drop(MAX_UNPINNED).toSet())
    }

    fun add(ctx: Context, text: String) {
        load(ctx)
        val old = items.firstOrNull { it.text == text }
        if (old != null) { old.time = System.currentTimeMillis(); if (!old.pinned) { items.remove(old); items.add(0, old) } }
        else items.add(0, Item(text.take(20000), System.currentTimeMillis(), false))
        trim(); save(ctx)
    }

    /** Copied in the last hour, newest first. */
    fun recent(ctx: Context): List<Item> { load(ctx); val now = System.currentTimeMillis(); return items.filter { !it.pinned && now - it.time < KEEP_MS } }
    fun pinned(ctx: Context): List<Item> { load(ctx); return items.filter { it.pinned } }

    fun setPinned(ctx: Context, item: Item, on: Boolean) { item.pinned = on; if (!on) item.time = System.currentTimeMillis(); save(ctx) }
    fun delete(ctx: Context, gone: Collection<Item>) { items.removeAll(gone.toSet()); save(ctx) }
}
