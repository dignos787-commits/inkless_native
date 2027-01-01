package inkless.pilot
// BACKUP + MORE PAGE

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

// ============================ file format ============================
// Same JSON the WebView app writes, so old backups restore here and a backup
// taken here restores in the old app:
//   { app:"notes", version:2, saved:"...", notes:[...], folders:[...], links:{...} }
// note:   { id, title, body, color:"red|yellow|green|blue|purple|pink|"", pinned, folder, updated }
// folder: { id, name, parent, updated, hue, icon }

internal class Restored(
    val notes: List<Note>,
    val folders: List<Folder>,
    val message: String
)

internal object InklessIO {

    private val COLORS = listOf("", "red", "yellow", "green", "blue", "purple", "pink")

    // FolderLight order: blue, pink, amber, purple, red, teal, green, orange
    private val HUES = intArrayOf(209, 338, 36, 261, 359, 179, 139, 23)

    private fun treePrefs(c: Context) = c.getSharedPreferences("inkless_tree", Context.MODE_PRIVATE)
    private fun isoNow(): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date())
    }

    // The links field of the format: an object of note id -> the ids it is linked to,
    // the shape the old web app wrote and reads. A link is kept once in the table, so it
    // is written from both ends here: the old app expects each note to list its own.
    private fun linksOf(store: Store): JSONObject {
        val heads = HashMap<Long, MutableList<String>>()
        for ((a, b) in store.allLinks()) {
            heads.getOrPut(a) { ArrayList() }.add(b.toString())
            heads.getOrPut(b) { ArrayList() }.add(a.toString())
        }
        val out = JSONObject()
        for ((id, list) in heads) out.put(id.toString(), JSONArray(list))
        return out
    }

    private fun colorIndexOf(v: Any?): Int {
        if (v is Number) {
            val i = v.toInt()
            return if (i in 1..6) i else 0
        }
        val s = v?.toString()?.trim()?.lowercase(Locale.US) ?: return 0
        val i = COLORS.indexOf(s)
        if (i > 0) return i
        val n = s.toIntOrNull()
        return if (n != null && n in 1..6) n else 0
    }

    private fun nearestHue(hue: Double): Int {
        var best = 0
        var bestD = 361.0
        for (i in HUES.indices) {
            var d = abs(HUES[i] - hue)
            if (d > 180) d = 360 - d
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    // ids that came from the old web app are text: keep them stable across restores
    private fun stableId(s: String): Long = 4_000_000_000L + (s.hashCode().toLong() and 0x7FFFFFFFL)

    private fun idOf(raw: String): Long {
        val n = raw.trim().toLongOrNull()
        return if (n != null && n > 0L) n else stableId(raw.trim())
    }

    // ------------------------------------------------------------------
    fun backup(context: Context, store: Store): String {
        store.awaitWrites()
        val notes = store.allNotes()
        val folders = store.loadFolders()
        val parents = treePrefs(context).all

        val farr = JSONArray()
        for (f in folders) {
            val o = JSONObject()
            o.put("id", f.id.toString())
            o.put("name", f.name)
            val p = parents[f.id.toString()] as? Long ?: 0L
            o.put("parent", if (p == 0L) "" else p.toString())
            o.put("updated", 0)
            o.put("hue", HUES[if (f.color in 0..7) f.color else 0])
            o.put("icon", f.emoji)
            farr.put(o)
        }

        val narr = JSONArray()
        for (n in notes) {
            val o = JSONObject()
            o.put("id", n.id.toString())
            o.put("title", n.title)
            o.put("body", n.body)
            o.put("color", if (n.color in 1..6) COLORS[n.color] else "")
            o.put("pinned", n.pinned)
            o.put("folder", if (n.folderId == 0L) "" else n.folderId.toString())
            o.put("updated", n.updated)
            narr.put(o)
        }

        val root = JSONObject()
        root.put("app", "notes")
        root.put("version", 2)
        root.put("saved", isoNow())
        root.put("notes", narr)
        root.put("folders", farr)
        root.put("links", linksOf(store))
        return root.toString()
    }

    // ------------------------------------------------------------------
    // returns null when the file is not a backup at all
    fun restore(context: Context, store: Store, text: String): Restored? {
        val raw = text.trim()
        if (raw.isEmpty()) return null
        val isArray = raw.startsWith("[")
        val root: JSONObject? = if (isArray) null else try {
            JSONObject(raw)
        } catch (e: Exception) {
            null
        }
        val notesArr: JSONArray? = if (isArray) {
            try {
                JSONArray(raw)
            } catch (e: Exception) {
                null
            }
        } else {
            root?.optJSONArray("notes")
        }
        if (notesArr == null) return null
        val foldersArr = root?.optJSONArray("folders") ?: JSONArray()

        store.awaitWrites()
        val existing = store.versions()
        val fById = LinkedHashMap<Long, Folder>()
        for (f in store.loadFolders()) fById[f.id] = f

        // ---- folders ----
        val fmap = HashMap<String, Long>()
        val incomingParent = HashMap<Long, Long>()
        var fAdded = 0
        for (i in 0 until foldersArr.length()) {
            val o = foldersArr.optJSONObject(i) ?: continue
            val rawId = o.optString("id", "").trim()
            if (rawId.isEmpty() || rawId == "null") continue
            val name = o.optString("name", "").take(60)
            if (name.isBlank()) continue
            val id = idOf(rawId)
            fmap[rawId] = id
            if (!fById.containsKey(id)) {
                val hue = if (o.has("hue") && !o.isNull("hue")) o.optDouble("hue", Double.NaN) else Double.NaN
                val color = if (hue.isNaN()) colorIndexOf(o.opt("color")) else nearestHue(hue)
                fById[id] = Folder(id, name, color, o.optString("icon", ""))
                fAdded++
            }
            val rawParent = o.optString("parent", "").trim()
            val pid = if (rawParent.isEmpty() || rawParent == "null") 0L else idOf(rawParent)
            if (pid != 0L && pid != id) incomingParent[id] = pid
        }

        // keep folder nesting sane: drop a parent that loops back on itself
        val pmap = HashMap<Long, Long>()
        for (k in incomingParent.keys) pmap[k] = incomingParent[k] ?: 0L
        for (k in pmap.keys.toList()) {
            var cur = k
            var guard = 0
            val seen = HashSet<Long>()
            while (true) {
                if (!seen.add(cur)) {
                    pmap.remove(k)
                    break
                }
                val p = pmap[cur] ?: break
                if (p == k) {
                    pmap.remove(k)
                    break
                }
                cur = p
                if (++guard > 60) {
                    pmap.remove(k)
                    break
                }
            }
        }
        if (pmap.isNotEmpty()) {
            val ed = treePrefs(context).edit()
            for ((k, v) in pmap) ed.putLong(k.toString(), v)
            ed.apply()
        }

        // ---- notes ----
        var added = 0
        var updated = 0
        val writes = ArrayList<Note>()
        for (i in 0 until notesArr.length()) {
            val o = notesArr.optJSONObject(i) ?: continue
            val rawId = o.optString("id", "").trim()
            if (rawId.isEmpty() || rawId == "null") continue
            val id = idOf(rawId)
            val title = o.optString("title", "")
            val body = o.optString("body", "")
            val color = colorIndexOf(o.opt("color"))
            val pinned = o.optBoolean("pinned", false)
            var updatedAt = o.optLong("updated", 0L)
            if (updatedAt <= 0L) updatedAt = System.currentTimeMillis()
            val rawFolder = o.optString("folder", "").trim()
            val folderId = if (rawFolder.isEmpty() || rawFolder == "null") 0L else idOf(rawFolder)
            val note = Note(id, title, body, color, updatedAt, pinned, folderId)
            val old = existing[id]
            if (old == null) {
                writes.add(note)
                added++
            } else if (updatedAt > old) {
                writes.add(note)
                updated++
            }
        }

        // ---- note to note links ----
        // The same "links" object the old web app wrote: id -> the ids it is linked to.
        // A file may name a link from one end only, so each pair is taken once, with the
        // smaller id first, and the whole set goes into the links table in one go.
        var linkCount = 0
        val pairs = ArrayList<Pair<Long, Long>>()
        val seen = HashSet<String>()
        root?.optJSONObject("links")?.let { inLinks ->
            for (k in inLinks.keys()) {
                val a = idOf(k)
                if (a <= 0L) continue
                val arr = inLinks.optJSONArray(k) ?: continue
                for (j in 0 until arr.length()) {
                    val t = arr.optString(j, "").trim()
                    if (t.isEmpty() || t == "null") continue
                    val b = idOf(t)
                    if (b <= 0L || b == a) continue
                    val lo = if (a < b) a else b
                    val hi = if (a < b) b else a
                    if (!seen.add(lo.toString() + ":" + hi)) continue
                    pairs.add(lo to hi)
                    linkCount++
                }
            }
        }
        store.importLinks(pairs)

        store.bulkUpsert(writes)
        store.saveFolders(fById.values.toList())

        val msg = "Restored. New notes: " + added + ", updated: " + updated +
            ", folders: " + fAdded + ", links: " + linkCount + "."
        return Restored(writes, fById.values.toList(), msg)
    }
}

// ============================ drawing bits ============================

private const val I_SAVE = "M12 3.5v11M8 11l4 4 4-4M4.5 17.5v1A2 2 0 0 0 6.5 20.5h11a2 2 0 0 0 2-2v-1"
private const val I_LOAD = "M4.5 10.5A7.5 7.5 0 1 1 6.7 16M4.5 4.8v5.7h5.7"
private const val I_BACK = "M15 5l-7 7 7 7"

@Composable
private fun BLine(d: String, tint: Color, size: Int = 22, width: Float = 1.8f) {
    val path = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(Modifier.size(size.dp)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(path, tint, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun PersonGlyph(tint: Color, size: Int) {
    Canvas(Modifier.size(size.dp)) {
        val w = this.size.width
        val head = w * 0.30f
        drawCircle(tint, head, Offset(w * 0.5f, w * 0.34f), style = Stroke(w * 0.10f))
        val p = Path().apply {
            moveTo(w * 0.18f, w * 0.86f)
            cubicTo(w * 0.22f, w * 0.62f, w * 0.78f, w * 0.62f, w * 0.82f, w * 0.86f)
        }
        drawPath(p, tint, style = Stroke(w * 0.10f, cap = StrokeCap.Round))
    }
}

@Composable
private fun Chev(tint: Color) {
    Canvas(Modifier.size(10.dp)) {
        val w = size.width
        val t = w * 0.16f
        drawLine(tint, Offset(0f, 0f), Offset(w * 0.5f, w * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(w, 0f), Offset(w * 0.5f, w * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
    }
}

// ============================ more page ============================

@Composable
internal fun MorePage(
    noteCount: Int,
    folderCount: Int,
    dark: Boolean,
    themeId: Int,
    onTheme: (Int) -> Unit,
    fg: Color,
    muted: Color,
    cardBg: Color,
    cardBrd: Color,
    onRestored: (List<Note>, List<Folder>) -> Unit
) {
    var backupOpen by remember { mutableStateOf(false) }
    var lookOpen by remember { mutableStateOf(false) }

    if (backupOpen) {
        BackHandler { backupOpen = false }
        BackupPage(
            fg = fg,
            muted = muted,
            cardBg = cardBg,
            cardBrd = cardBrd,
            onBack = { backupOpen = false },
            onRestored = onRestored
        )
    } else if (lookOpen) {
        BackHandler { lookOpen = false }
        AppearancePage(
            themeId = themeId,
            onTheme = onTheme,
            fg = fg,
            muted = muted,
            cardBg = cardBg,
            cardBrd = cardBrd,
            onBack = { lookOpen = false }
        )
    } else {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Text(
                "Profile",
                color = fg,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 14.dp, bottom = 14.dp)
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cardBg)
                    .border(1.dp, cardBrd, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(LocalInk.current.iconBg),
                    contentAlignment = Alignment.Center
                ) { PersonGlyph(LocalInk.current.iconFg, 22) }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Inkless", color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("$noteCount notes, $folderCount folders", color = muted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            for (row in listOf("Backup & restore", "Appearance", "Folders", "About Inkless")) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            when (row) {
                                "Backup & restore" -> backupOpen = true
                                "Appearance" -> lookOpen = true
                            }
                        }
                        .padding(vertical = 15.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(row, color = fg, fontSize = 15.sp)
                    Spacer(Modifier.weight(1f))
                    if (row == "Appearance") {
                        Text(InkTheme.name(themeId), color = muted, fontSize = 13.sp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Chev(fg.copy(alpha = 0.5f))
                }
            }
        }
    }
}

// ============================ appearance page ============================
// Three looks, each shown as a small page of itself, so the choice is made by looking
// rather than by reading a name. The one in use carries the tick.

@Composable
private fun AppearancePage(
    themeId: Int,
    onTheme: (Int) -> Unit,
    fg: Color,
    muted: Color,
    cardBg: Color,
    cardBrd: Color,
    onBack: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) { BLine(I_BACK, fg, 20, 2f) }
                Spacer(Modifier.width(4.dp))
                Text("Appearance", color = fg, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(8.dp))
            ThemeOption(
                name = "Light",
                sub = "White pages, the way Inkless looks in daylight",
                look = InkLight,
                picked = themeId == THEME_LIGHT,
                fg = fg, muted = muted, cardBg = cardBg, cardBrd = cardBrd
            ) { onTheme(THEME_LIGHT) }
            Spacer(Modifier.height(10.dp))
            ThemeOption(
                name = "Dark",
                sub = "Black pages with bright text",
                look = InkDark,
                picked = themeId == THEME_DARK,
                fg = fg, muted = muted, cardBg = cardBg, cardBrd = cardBrd
            ) { onTheme(THEME_DARK) }
            Spacer(Modifier.height(10.dp))
            ThemeOption(
                name = "Keep dark",
                sub = "Soft grey pages and lighter cards, easier on the eyes than black",
                look = InkKeep,
                picked = themeId == THEME_KEEP,
                fg = fg, muted = muted, cardBg = cardBg, cardBrd = cardBrd
            ) { onTheme(THEME_KEEP) }

            Spacer(Modifier.height(16.dp))
            Text(
                "The choice is kept when the app closes. Until one is picked, Inkless follows the phone's light and dark setting.",
                color = muted,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun ThemeOption(
    name: String,
    sub: String,
    look: InkColors,
    picked: Boolean,
    fg: Color,
    muted: Color,
    cardBg: Color,
    cardBrd: Color,
    onClick: () -> Unit
) {
    val accent = LocalInk.current.accent
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBg)
            .border(if (picked) 2.dp else 1.dp, if (picked) accent else cardBrd, shape)
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // a tiny page of that theme: its background, one of its cards, its accent
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(look.bg)
                .border(1.dp, look.cardBorder, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(
                    Modifier.size(26.dp, 9.dp).clip(RoundedCornerShape(3.dp)).background(look.card)
                )
                Box(
                    Modifier.size(18.dp, 9.dp).clip(RoundedCornerShape(3.dp))
                        .background(look.accent.copy(alpha = 0.75f))
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(sub, color = muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        if (picked) {
            Spacer(Modifier.width(8.dp))
            Text("\u2713", color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ============================ backup page ============================

@Composable
private fun BackupPage(
    fg: Color,
    muted: Color,
    cardBg: Color,
    cardBrd: Color,
    onBack: () -> Unit,
    onRestored: (List<Note>, List<Folder>) -> Unit
) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    val saver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            busy = "Saving backup…"
            status = ""
            scope.launch {
                val out = withContext(Dispatchers.IO) {
                    try {
                        val text = InklessIO.backup(context, store)
                        val bytes = text.toByteArray(Charsets.UTF_8)
                        val stream = context.contentResolver.openOutputStream(uri, "wt")
                            ?: return@withContext null
                        stream.use {
                            it.write(bytes)
                            it.flush()
                        }
                        bytes.size
                    } catch (e: Exception) {
                        -1
                    }
                }
                busy = ""
                failed = out == null || out < 0
                status = if (failed) "Could not save the backup." else "Backup saved."
            }
        }
    }

    val loader = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            busy = "Reading backup…"
            status = ""
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    try {
                        val text = context.contentResolver.openInputStream(uri)?.use {
                            it.bufferedReader().readText()
                        } ?: return@withContext null
                        InklessIO.restore(context, store, text)?.also { store.awaitWrites() }
                    } catch (e: Exception) {
                        null
                    }
                }
                busy = ""
                if (res == null) {
                    failed = true
                    status = "This file is not a valid backup."
                } else {
                    failed = false
                    status = res.message
                    onRestored(res.notes, res.folders)
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) { BLine(I_BACK, fg, 20, 2f) }
                Spacer(Modifier.width(4.dp))
                Text("Backup & restore", color = fg, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(8.dp))
            ActionCard(
                title = "Save backup file",
                sub = "Writes every note, folder and link to a JSON file you can keep",
                icon = I_SAVE,
                fg = fg,
                muted = muted,
                cardBg = cardBg,
                cardBrd = cardBrd,
                enabled = busy.isEmpty()
            ) {
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                saver.launch("inkless-backup-$day.json")
            }
            Spacer(Modifier.height(12.dp))
            ActionCard(
                title = "Restore from backup",
                sub = "Pick a backup file and add its notes, folders and links here",
                icon = I_LOAD,
                fg = fg,
                muted = muted,
                cardBg = cardBg,
                cardBrd = cardBrd,
                enabled = busy.isEmpty()
            ) {
                loader.launch(arrayOf("*/*"))
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "Restore only adds to what you already have. It never deletes a note.",
                color = muted,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )

            if (status.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    status,
                    color = if (failed) LocalInk.current.danger else LocalInk.current.accent,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            Spacer(Modifier.height(30.dp))
        }

        if (busy.isNotEmpty()) {
            Box(
                Modifier.fillMaxSize().background(LocalInk.current.scrim),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(cardBg)
                        .padding(horizontal = 26.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = LocalInk.current.accent,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(busy, color = fg, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun ActionCard(
    title: String,
    sub: String,
    icon: String,
    fg: Color,
    muted: Color,
    cardBg: Color,
    cardBrd: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(1.dp, cardBrd, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(LocalInk.current.iconBg),
            contentAlignment = Alignment.Center
        ) { BLine(icon, LocalInk.current.iconFg, 22) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(sub, color = muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}
