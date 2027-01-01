package inkless.pilot
// STORE V3: notes live in the database and are read one page at a time

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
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

// what the graph draws, and nothing more: no body, so a hundred thousand of these
// fit in memory where a hundred thousand notes would not
data class GraphNote(
    val id: Long,
    val title: String,
    val color: Int,
    val pinned: Boolean,
    val folderId: Long,
    // when the note was last saved. The graph orders by the id, which is the millis the
    // note was made, and carries this one for anything that wants the edited time too.
    // It has a default so the folder read below and the old graph can build one as before.
    val updated: Long = 0L
)

// how the home list is ordered
internal const val SORT_UPDATED = 0
internal const val SORT_CREATED = 1
internal const val SORT_TITLE = 2
internal const val SORT_COLOR = 3

private const val COLS = "id,title,body,color,updated,pinned,folderId"

private class Db(context: Context) : SQLiteOpenHelper(context, "inkless.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE notes(id INTEGER PRIMARY KEY, title TEXT, body TEXT, color INTEGER, " +
                "updated INTEGER, pinned INTEGER, folderId INTEGER)"
        )
        indexes(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        indexes(db)
    }

    // without these every page would scan the whole table
    private fun indexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_updated ON notes(updated)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_pinned ON notes(pinned, updated)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_folder ON notes(folderId, updated)")
        // a folder page is ordered pinned, then updated: without this one SQLite
        // reads every note of the folder and sorts them for each page
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_folder_pin ON notes(folderId, pinned, updated)")
        // "Date created" is ordered pinned, then id (the rowid): this orders it in the index
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_created ON notes(pinned, id)")
    }
}

class Store(context: Context) {

    private val app = context.applicationContext
    private val folderPrefs = app.getSharedPreferences("inkless_folders", Context.MODE_PRIVATE)

    // the notes of the old SharedPreferences build. This is only opened while they are
    // being moved: opening the file makes Android read the whole thing into memory at
    // every launch, and it is never read again once the move is done.
    private val old: android.content.SharedPreferences
        get() = app.getSharedPreferences("inkless_notes", Context.MODE_PRIVATE)

    // ------------------------------------------------------------------ reads

    // one page of the home list: the filter, the order and the limit all run inside SQL
    fun page(query: String, folderId: Long, sort: Int, offset: Int, limit: Int): List<Note> =
        synchronized(lock) {
            ensureReady()
            val f = filter(query, folderId)
            val out = ArrayList<Note>(limit)
            db().readableDatabase.rawQuery(
                "SELECT $COLS FROM notes ${f.where} ORDER BY ${orderBy(sort)} LIMIT $limit OFFSET $offset",
                f.args
            ).use { c ->
                while (c.moveToNext()) out.add(row(c))
            }
            out
        }

    fun count(query: String, folderId: Long): Int = synchronized(lock) {
        ensureReady()
        val f = filter(query, folderId)
        db().readableDatabase.rawQuery("SELECT COUNT(*) FROM notes ${f.where}", f.args).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun totalNotes(): Int = synchronized(lock) {
        ensureReady()
        db().readableDatabase.rawQuery("SELECT COUNT(*) FROM notes", emptyArray()).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun folderCounts(): Map<Long, Int> = synchronized(lock) {
        ensureReady()
        val out = HashMap<Long, Int>()
        db().readableDatabase.rawQuery(
            "SELECT folderId, COUNT(*) FROM notes GROUP BY folderId", emptyArray()
        ).use { c ->
            while (c.moveToNext()) out[c.getLong(0)] = c.getInt(1)
        }
        out
    }

    // the first few notes of each folder, for the folders tree
    fun previews(limit: Int): Map<Long, List<Note>> = synchronized(lock) {
        ensureReady()
        val out = HashMap<Long, List<Note>>()
        val ids = ArrayList<Long>()
        db().readableDatabase.rawQuery(
            "SELECT folderId FROM notes WHERE folderId<>0 GROUP BY folderId", emptyArray()
        ).use { c ->
            while (c.moveToNext()) ids.add(c.getLong(0))
        }
        val db = db().readableDatabase
        for (id in ids) {
            val list = ArrayList<Note>(limit)
            db.rawQuery(
                "SELECT $COLS FROM notes WHERE folderId=? ORDER BY pinned DESC, updated DESC LIMIT $limit",
                arrayOf(id.toString())
            ).use { c ->
                while (c.moveToNext()) list.add(row(c))
            }
            out[id] = list
        }
        out
    }

    fun getNote(id: Long): Note? = synchronized(lock) {
        ensureReady()
        db().readableDatabase.rawQuery("SELECT $COLS FROM notes WHERE id=?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) row(c) else null
        }
    }

    // Every note, for the graph: six columns, no bodies. The graph draws a dot and a
    // title for each note and never shows the text, so reading the text of a hundred
    // thousand notes would cost tens of megabytes to draw nothing. The id is the millis
    // the note was made and the updated is the millis it was last saved: the graph orders
    // its dots newest first by the id.
    fun graphNotes(): List<GraphNote> = synchronized(lock) {
        ensureReady()
        val out = ArrayList<GraphNote>()
        db().readableDatabase.rawQuery(
            "SELECT id,title,color,pinned,folderId,updated FROM notes", emptyArray()
        ).use { c ->
            while (c.moveToNext()) out.add(graphRow(c))
        }
        out
    }

    // one folder's notes, for the graph's folder view, again without their bodies
    fun graphNotesInFolder(folderId: Long, limit: Int): List<GraphNote> = synchronized(lock) {
        ensureReady()
        val out = ArrayList<GraphNote>(if (limit < 512) limit else 512)
        db().readableDatabase.rawQuery(
            "SELECT id,title,color,pinned,folderId,updated FROM notes WHERE folderId=? " +
                "ORDER BY pinned DESC, updated DESC LIMIT $limit",
            arrayOf(folderId.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(graphRow(c))
        }
        out
    }

    private fun graphRow(c: Cursor) = GraphNote(
        c.getLong(0), c.getString(1) ?: "", c.getInt(2), c.getInt(3) == 1, c.getLong(4),
        c.getLong(5)
    )

    // every note, for the backup file only
    fun allNotes(): List<Note> = synchronized(lock) {
        ensureReady()
        val out = ArrayList<Note>()
        db().readableDatabase.rawQuery("SELECT $COLS FROM notes ORDER BY updated DESC", emptyArray()).use { c ->
            while (c.moveToNext()) out.add(row(c))
        }
        out
    }

    // id -> updated, so a restore can tell what is new without reading a single body
    fun versions(): Map<Long, Long> = synchronized(lock) {
        ensureReady()
        val out = HashMap<Long, Long>()
        db().readableDatabase.rawQuery("SELECT id, updated FROM notes", emptyArray()).use { c ->
            while (c.moveToNext()) out[c.getLong(0)] = c.getLong(1)
        }
        out
    }

    // ----------------------------------------------------------------- writes

    // saves only the note that changed
    fun upsert(note: Note) {
        writer.execute {
            synchronized(lock) {
                ensureReady()
                val db = db().writableDatabase
                db.beginTransaction()
                try {
                    insert(db, note)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    fun deleteNote(id: Long) {
        writer.execute {
            synchronized(lock) {
                ensureReady()
                db().writableDatabase.delete("notes", "id=?", arrayOf(id.toString()))
            }
        }
    }

    // blocks the calling background thread until every queued write has landed,
    // so a reload right after a save always sees it
    fun awaitWrites() {
        val done = java.util.concurrent.CountDownLatch(1)
        writer.execute { done.countDown() }
        done.await()
    }

    // used by restore: the whole file in one transaction
    fun bulkUpsert(notes: List<Note>) {
        if (notes.isEmpty()) return
        writer.execute {
            synchronized(lock) {
                ensureReady()
                val db = db().writableDatabase
                db.beginTransaction()
                try {
                    for (n in notes) insert(db, n)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    // -------------------------------------------------------------- internals

    private class Filter(val where: String, val args: Array<String>)

    private fun filter(query: String, folderId: Long): Filter {
        val parts = ArrayList<String>(2)
        val args = ArrayList<String>(3)
        if (folderId != 0L) {
            parts.add("folderId=?")
            args.add(folderId.toString())
        }
        val q = query.trim()
        if (q.isNotEmpty()) {
            val like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
            parts.add("(title LIKE ? ESCAPE '\\' OR body LIKE ? ESCAPE '\\')")
            args.add(like)
            args.add(like)
        }
        val where = if (parts.isEmpty()) "" else "WHERE " + parts.joinToString(" AND ")
        return Filter(where, args.toTypedArray())
    }

    private fun orderBy(sort: Int): String = when (sort) {
        SORT_CREATED -> "pinned DESC, id DESC"
        SORT_TITLE -> "pinned DESC, title COLLATE NOCASE ASC, id DESC"
        SORT_COLOR -> "pinned DESC, color ASC, updated DESC, id DESC"
        else -> "pinned DESC, updated DESC, id DESC"
    }

    private fun row(c: Cursor) = Note(
        c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getInt(3),
        c.getLong(4), c.getInt(5) == 1, c.getLong(6)
    )

    private fun db(): Db = helper ?: Db(app).also { helper = it }

    // asked once per Store instead of on every query
    private var ready = false

    private fun ensureReady() {
        if (ready) return
        if (folderPrefs.getBoolean("moved", false)) {
            ready = true
            return
        }
        moveOldNotes(db().writableDatabase)
        ready = true
    }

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

    // first run only: copy the old SharedPreferences notes into the database (the old copy is kept)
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
        synchronized(lock) { ensureReady() }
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
    }
}
