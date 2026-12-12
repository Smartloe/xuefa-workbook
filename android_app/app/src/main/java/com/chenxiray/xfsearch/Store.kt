package com.chenxiray.xfsearch

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class WrongItem(val id: Int, val ts: Long)

data class HistoryItem(
    val query: String,
    val options: List<String>,
    val ts: Long,
    val qid: Int,
    val answer: String,
    val type: String,
)

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("xf_store", Context.MODE_PRIVATE)

    @Synchronized
    fun addHistory(query: String, options: List<String>, q: Question?) {
        val arr = JSONArray()
        val obj = JSONObject().apply {
            put("q", query)
            put("o", JSONArray(options))
            put("t", System.currentTimeMillis())
            put("id", q?.id ?: 0)
            put("a", q?.answer ?: "")
            put("ty", q?.type ?: "")
        }
        arr.put(obj)
        val old = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optString("q") == query && item.optString("o") == JSONArray(options).toString()) continue
            arr.put(item)
            if (arr.length() >= 100) break
        }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    fun history(): List<HistoryItem> {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val out = ArrayList<HistoryItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val opts = ArrayList<String>()
            val oa = o.optJSONArray("o")
            if (oa != null) for (j in 0 until oa.length()) opts.add(oa.optString(j, ""))
            out.add(HistoryItem(
                o.optString("q", ""), opts, o.optLong("t", 0L),
                o.optInt("id", 0), o.optString("a", ""),
                o.optString("ty", ""),
            ))
        }
        return out
    }

    fun clearHistory() = prefs.edit().remove("history").apply()

    @Synchronized
    fun toggleFavorite(id: Int): Boolean {
        val set = ids("favorites").toMutableSet()
        val added = if (set.contains(id)) {
            set.remove(id)
            false
        } else {
            set.add(id)
            true
        }
        prefs.edit().putString("favorites", JSONArray(set.toList()).toString()).apply()
        return added
    }

    fun isFavorite(id: Int): Boolean = ids("favorites").contains(id)

    fun favorites(): List<Int> = ids("favorites")

    fun clearFavorites() = prefs.edit().remove("favorites").apply()

    @Synchronized
    fun addWrong(id: Int) {
        val set = ids("wrong").toMutableSet()
        set.add(id)
        prefs.edit().putString("wrong", JSONArray(set.toList()).toString()).apply()

        val old = JSONArray(prefs.getString("wrong_history", "[]"))
        val arr = JSONArray()
        arr.put(JSONObject().apply {
            put("id", id)
            put("t", System.currentTimeMillis())
        })
        for (i in 0 until minOf(old.length(), 199)) {
            val o = old.optJSONObject(i) ?: continue
            arr.put(o)
        }
        prefs.edit().putString("wrong_history", arr.toString()).apply()
    }

    fun wrong(): List<Int> = ids("wrong")

    fun wrongHistory(): List<WrongItem> {
        val arr = JSONArray(prefs.getString("wrong_history", "[]"))
        val out = ArrayList<WrongItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("id", 0)
            if (id != 0) out.add(WrongItem(id, o.optLong("t", 0L)))
        }
        return out
    }

    fun clearWrong() = prefs.edit().remove("wrong").remove("wrong_history").apply()

    fun clearWrongHistory() = prefs.edit().remove("wrong_history").apply()

    fun fontScale(): Float = prefs.getFloat("font_scale", 1.0f)

    fun autoUpdateCheck(): Boolean = prefs.getBoolean("auto_update", true)

    fun setAutoUpdateCheck(value: Boolean) = prefs.edit().putBoolean("auto_update", value).apply()

    fun setFontScale(value: Float) = prefs.edit().putFloat("font_scale", value).apply()

    private fun ids(key: String): List<Int> {
        val arr = JSONArray(prefs.getString(key, "[]"))
        val out = ArrayList<Int>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optInt(i, 0)
            if (v != 0) out.add(v)
        }
        return out
    }
}
