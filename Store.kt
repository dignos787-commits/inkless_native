package inkless.pilot
// STORE V2: notes in a database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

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

private class Db(context: Context) : SQLiteOpenHelper(context, "inkless.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE notes(id INTEGER PRIMARY KEY, title TEXT, body TEXT, color INTEGER, " +
                "updated INTEGER, pinned INTEGER, folderId INTEGER)"
        )
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
}

class Store(context: Context) {

    private val app = context.applicationContext
    private val old = app.getSharedPreferences("inkless_notes", Context.MODE_PRIVATE)
    private val folderPrefs = app.getSharedPreferences("inkless_folders", Context.MODE_PRIVATE)

    fun loadNotes(): MutableList<Note> = synchronized(lock) {
        ready().values.sortedByDescending { it.updated }.toMutableList()
    }

    // writes only the notes that changed, in the background
    fun saveNotes(notes: List<Note>) {
        synchronized(lock) {
            val before = ready()
            val after = HashMap<Long, Note>(notes.size * 2)
            for (n in notes) after[n.id] = n
            val changed = after.values.filter { before[it.id] != it }
            val removed = before.keys.filter { it !in after }
            cache = after
            if (changed.isEmpty() && removed.isEmpty()) return
            writer.execute {
                val db = db().writableDatabase
                db.beginTransaction()
                try {
                    for (id in removed) db.delete("notes", "id=?", arrayOf(id.toString()))
                    for (n in changed) insert(db, n)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    private fun db() = helper ?: Db(app).also { helper = it }

    private fun insert(db: SQLiteDatabase, n: Note) {
        val v = ContentValues()
        v.put("id", n.id)
        v.put("title", n.title)
        v.put("body", n.body)
        v.put("color", n.color)
        v.put("updated", n.updated)
        v.put("pinned", if (n.pinned) 1 else 0)
        v.put("folderId", n.folderId)
        db.insertWithOnConflict("notes", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun ready(): HashMap<Long, Note> {
        cache?.let { return it }
        val db = db().writableDatabase
        if (!folderPrefs.getBoolean("moved", false)) moveOldNotes(db)
        val out = HashMap<Long, Note>()
        db.rawQuery("SELECT id,title,body,color,updated,pinned,folderId FROM notes", null).use { c ->
            while (c.moveToNext()) {
                val n = Note(
                    c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getInt(3),
                    c.getLong(4), c.getInt(5) == 1, c.getLong(6)
                )
                out[n.id] = n
            }
        }
        cache = out
        return out
    }

    // first run only: copy old notes into the database (the old copy is kept)
    private fun moveOldNotes(db: SQLiteDatabase) {
        val raw = old.getString("notes_v1", null)
        if (raw != null) {
            val arr = JSONArray(raw)
            db.beginTransaction()
            try {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    insert(
                        db,
                        Note(
                            o.optLong("id"), o.optString("title"), o.optString("body"),
                            o.optInt("color"), o.optLong("updated"),
                            o.optBoolean("pinned", false), o.optLong("folderId", 0L)
                        )
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        val edit = folderPrefs.edit().putBoolean("moved", true)
        old.getString("folders_v1", null)?.let { edit.putString("folders_v1", it) }
        edit.commit()
    }

    fun loadFolders(): MutableList<Folder> {
        synchronized(lock) { ready() }
        val out = mutableListOf<Folder>()
        val raw = folderPrefs.getString("folders_v1", null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Folder(o.optLong("id"), o.optString("name"), o.optInt("color"), o.optString("emoji")))
            }
        } catch (e: Exception) {
            out.clear()
        }
        return out
    }

    fun saveFolders(folders: List<Folder>) {
        val arr = JSONArray()
        for (f in folders) {
            arr.put(JSONObject().put("id", f.id).put("name", f.name).put("color", f.color).put("emoji", f.emoji))
        }
        folderPrefs.edit().putString("folders_v1", arr.toString()).apply()
    }

    companion object {
        private val lock = Any()
        private val writer = Executors.newSingleThreadExecutor()
        private var helper: Db? = null
        private var cache: HashMap<Long, Note>? = null
    }
}
