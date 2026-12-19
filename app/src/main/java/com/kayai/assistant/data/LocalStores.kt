package com.kayai.assistant.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class StoredMessage(val id: Long, val text: String, val fromUser: Boolean, val createdAt: Long)

class ChatStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("kayai_chat_v1", Context.MODE_PRIVATE)

    fun load(): List<StoredMessage> {
        val array = runCatching { JSONArray(prefs.getString(KEY_MESSAGES, "[]")) }.getOrNull() ?: JSONArray()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val text = item.optString("text")
                if (text.isNotBlank()) add(
                    StoredMessage(item.optLong("id"), text, item.optBoolean("user"), item.optLong("at"))
                )
            }
        }
    }

    @Synchronized
    fun append(message: StoredMessage) {
        val current = load().takeLast(MAX_MESSAGES).toMutableList()
        current.add(message)
        val array = JSONArray()
        current.takeLast(MAX_MESSAGES).forEach {
            array.put(JSONObject().put("id", it.id).put("text", it.text)
                .put("user", it.fromUser).put("at", it.createdAt))
        }
        check(prefs.edit().putString(KEY_MESSAGES, array.toString()).commit()) {
            "Unable to save chat history"
        }
    }

    @Synchronized
    fun clear() { check(prefs.edit().remove(KEY_MESSAGES).commit()) }

    companion object {
        private const val KEY_MESSAGES = "messages"
        private const val MAX_MESSAGES = 300
    }
}

class MemoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("kayai_memory_v1", Context.MODE_PRIVATE)

    fun all(): List<String> {
        val array = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrNull() ?: JSONArray()
        return buildList { for (i in 0 until array.length()) array.optString(i).takeIf { it.isNotBlank() }?.let(::add) }
    }

    @Synchronized
    fun add(value: String) {
        val clean = value.trim().take(500)
        require(clean.isNotBlank()) { "Memory cannot be empty" }
        val items = (all().filterNot { it.equals(clean, true) } + clean).takeLast(200)
        val array = JSONArray()
        items.forEach { item -> array.put(item) }
        check(prefs.edit().putString("items", array.toString()).commit())
    }

    @Synchronized
    fun remove(value: String) {
        val array = JSONArray()
        all().filterNot { it == value }.forEach { item -> array.put(item) }
        check(prefs.edit().putString("items", array.toString()).commit())
    }

    fun clear() { check(prefs.edit().remove("items").commit()) }
}
