package com.textsnap.ocr.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ScanHistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(): List<ScanHistoryItem> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        ScanHistoryItem(
                            id = obj.optString("id"),
                            text = obj.optString("text"),
                            timestamp = obj.optLong("timestamp"),
                            blockCount = obj.optInt("blockCount", 1)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(text: String, blockCount: Int): List<ScanHistoryItem> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return loadAll()

        val current = loadAll().toMutableList()
        // Avoid duplicating identical consecutive scans
        if (current.firstOrNull()?.text == trimmed) {
            return current
        }

        current.add(
            0,
            ScanHistoryItem(
                id = UUID.randomUUID().toString(),
                text = trimmed,
                timestamp = System.currentTimeMillis(),
                blockCount = blockCount
            )
        )

        val limited = current.take(MAX_ITEMS)
        persist(limited)
        return limited
    }

    fun delete(id: String): List<ScanHistoryItem> {
        val updated = loadAll().filterNot { it.id == id }
        persist(updated)
        return updated
    }

    fun clearAll() {
        prefs.edit().remove(KEY_ITEMS).apply()
    }

    private fun persist(items: List<ScanHistoryItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("text", item.text)
                    put("timestamp", item.timestamp)
                    put("blockCount", item.blockCount)
                }
            )
        }
        prefs.edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "textsnap_history"
        private const val KEY_ITEMS = "items"
        private const val MAX_ITEMS = 50
    }
}
