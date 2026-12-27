package inkless.pilot

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Note(
    val id: Long,
    val title: String,
    val body: String,
    val color: Int,
    val updated: Long,
    val pinned: Boolean = false,
    val folderId: Long = 0L
)

data class Folder(
    val id: Long,
    val name: String,
    val color: Int,
    val emoji: String
)

class Store(context: Context) {

    private val prefs = context.getSharedPreferences("inkless_notes", Context.MODE_PRIVATE)

    fun loadNotes(): MutableList<Note> {
        val out = mutableListOf<Note>()
        val raw = prefs.getString(NOTES_KEY, null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Note(
                        id = o.optLong("id"),
                        title = o.optString("title"),
                        body = o.optString("body"),
                        color = o.optInt("color"),
                        updated = o.optLong("updated"),
                        pinned = o.optBoolean("pinned", false),
                        folderId = o.optLong("folderId", 0L)
                    )
                )
            }
        } catch (e: Exception) {
            out.clear()
        }
        return out
    }

    fun saveNotes(notes: List<Note>) {
        val arr = JSONArray()
        for (n in notes) {
            val o = JSONObject()
            o.put("id", n.id)
            o.put("title", n.title)
            o.put("body", n.body)
            o.put("color", n.color)
            o.put("updated", n.updated)
            o.put("pinned", n.pinned)
            o.put("folderId", n.folderId)
            arr.put(o)
        }
        prefs.edit().putString(NOTES_KEY, arr.toString()).apply()
    }

    fun loadFolders(): MutableList<Folder> {
        val out = mutableListOf<Folder>()
        val raw = prefs.getString(FOLDERS_KEY, null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    Folder(
                        id = o.optLong("id"),
                        name = o.optString("name"),
                        color = o.optInt("color"),
                        emoji = o.optString("emoji")
                    )
                )
            }
        } catch (e: Exception) {
            out.clear()
        }
        return out
    }

    fun saveFolders(folders: List<Folder>) {
        val arr = JSONArray()
        for (f in folders) {
            val o = JSONObject()
            o.put("id", f.id)
            o.put("name", f.name)
            o.put("color", f.color)
            o.put("emoji", f.emoji)
            arr.put(o)
        }
        prefs.edit().putString(FOLDERS_KEY, arr.toString()).apply()
    }

    companion object {
        private const val NOTES_KEY = "notes_v1"
        private const val FOLDERS_KEY = "folders_v1"
    }
}
