package inkless.pilot
// MAIN V6: the tabs slide, the folders keep their state, and a cold start draws the
// last home page from disk instead of a blank screen

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

// how many notes the home list holds at a time
private const val PAGE = 60

// how long a load may take before a spinner is worth showing; a page that arrives
// faster than this never shows one at all
private const val SPINNER_AFTER = 150L

internal val PaletteLight = listOf(
    Color(0xFFF2C4C0), Color(0xFFF6E6A8), Color(0xFFCFE6CD),
    Color(0xFFCFDFF5), Color(0xFFDDD0F5), Color(0xFFF6D5E3)
)
internal val PaletteDark = listOf(
    Color(0xFF7D1F2E), Color(0xFF6B5417), Color(0xFF1F5537),
    Color(0xFF1E3F6B), Color(0xFF452A63), Color(0xFF6B2340)
)
internal val FolderLight = listOf(
    Color(0xFF1E88E5), Color(0xFFE0457B), Color(0xFFF2A93B), Color(0xFF7B4DE0),
    Color(0xFFE5484D), Color(0xFF12B5B0), Color(0xFF35B85A), Color(0xFFF2762E)
)

internal fun lighten(c: Color, f: Float) = Color(
    red = c.red + (1f - c.red) * f,
    green = c.green + (1f - c.green) * f,
    blue = c.blue + (1f - c.blue) * f,
    alpha = 1f
)
internal val FolderDark = listOf(
    Color(0xFF5A2A5A), Color(0xFF24406A), Color(0xFF6A5018), Color(0xFF3E2E6A),
    Color(0xFF6A2440), Color(0xFF1E5050), Color(0xFF1E5A38), Color(0xFF6A3418)
)
internal val Emojis = listOf(
    "\uD83D\uDCC1", "\uD83D\uDCDA", "\uD83D\uDCBC", "\uD83D\uDED2", "\uD83D\uDCA1", "\u2708",
    "\uD83C\uDFB5", "\uD83C\uDFE0", "\u2764", "\u2B50", "\uD83D\uDCDD", "\uD83C\uDFAF",
    "\uD83C\uDF7D", "\uD83C\uDFCB", "\uD83C\uDF31", "\uD83C\uDF81", "\uD83D\uDC8A", "\uD83D\uDCB0",
    "\uD83D\uDCDE", "\uD83E\uDDFE"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // read the page the last run left behind before anything is drawn: a few
        // kilobytes, so the first frame already has notes on it instead of nothing
        val cached = HomeCache.read(this)
        if (cached != null) {
            Warm.page = cached
            Warm.fromDisk = true
            // the folders are a short list in SharedPreferences already, so they are read
            // here too and the folders row never draws empty first. Only done when there
            // is a page to draw, so a first launch does nothing extra here.
            Warm.folders = Store(this).loadFolders()
        }
        // the theme picked in Profile, or the phone's own light and dark until one is
        // picked: this is what the bars and the window behind the first frame use
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val ink = InkTheme.of(InkTheme.resolve(InkTheme.read(this), systemDark))
        InkTheme.bars(this, ink)
        // the window behind the first frame is the page's own colour, so a cold start
        // does not flash another shade before the notes are drawn
        window.setBackgroundDrawable(ColorDrawable(ink.bg.toArgb()))
        val store = Store(this)
        setContent { InklessApp(store) }
    }
}

// a note with everything its card shows already worked out, so drawing a card
// never formats a date or lays out a whole body
internal class Card(
    val note: Note,
    val title: String,
    val preview: String,
    val date: String
)

// how much of a body a card can show; a card shows at most four short lines, and
// a Text with maxLines still lays out every character it is given
private const val PREVIEW = 320

// the first PREVIEW characters of a body, never cutting an emoji in half
private fun previewOf(body: String): String {
    if (body.length <= PREVIEW) return body
    val end = if (Character.isHighSurrogate(body[PREVIEW - 1])) PREVIEW - 1 else PREVIEW
    return body.substring(0, end)
}

// built on the database thread, never while the list is being drawn
private fun cards(rows: List<Note>): List<Card> {
    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.ENGLISH)
    return rows.map { n ->
        Card(
            note = n,
            title = n.title.ifBlank { "Untitled" },
            preview = previewOf(n.body),
            date = fmt.format(Date(n.updated))
        )
    }
}

// one read of the home page: the rows on screen, how many there are in all, and the folder numbers
private class Page(
    val cards: List<Card>,
    val count: Int,
    val all: Int,
    val counts: Map<Long, Int>
)

// the home page exactly as it was drawn
private class Snapshot(
    val cards: List<Card>,
    val count: Int,
    val all: Int,
    val counts: Map<Long, Int>
)

// What the home page looked like the last time it was drawn, held for the life of the
// process. Closing and reopening the app keeps the process, so the first frame can draw
// these notes straight away and nothing is blank while the database is read again.
// It is replaced whenever the page is reloaded or a note is added, edited or deleted.
private object Warm {
    @Volatile var page: Snapshot? = null
    @Volatile var folders: List<Folder>? = null
    // true when page came from the disk cache and the database has not been read yet
    @Volatile var fromDisk = false
}

// The same page, written to a small file so it survives the app being closed for a
// while (the process dies, Warm goes with it). Only the cards on the first page and
// the counts are kept: about twenty kilobytes, read once before the first frame and
// written on a background thread whenever the page changes.
private object HomeCache {
    private const val PREFS = "inkless_cache"
    private const val KEY = "home_v1"
    private val writer = Executors.newSingleThreadExecutor()
    @Volatile private var last: String? = null

    fun read(context: Context): Snapshot? {
        val raw = try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        } catch (e: Exception) {
            null
        } ?: return null
        return try {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("cards") ?: JSONArray()
            val list = ArrayList<Card>(arr.length())
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i)
                val body = c.optString("body")
                list.add(
                    Card(
                        // the body kept here is only the card's first characters, so a
                        // note opened straight from the cache is read again in full
                        note = Note(
                            id = c.optLong("id"),
                            title = c.optString("title"),
                            body = body,
                            color = c.optInt("color"),
                            updated = c.optLong("updated")
                        ),
                        title = c.optString("shown"),
                        preview = c.optString("preview"),
                        date = c.optString("date")
                    )
                )
            }
            val counts = HashMap<Long, Int>()
            o.optJSONObject("counts")?.let { co ->
                for (k in co.keys()) {
                    val id = k.toLongOrNull() ?: continue
                    counts[id] = co.optInt(k)
                }
            }
            last = raw
            Snapshot(list, o.optInt("count"), o.optInt("all"), counts)
        } catch (e: Exception) {
            null
        }
    }

    fun save(context: Context, snap: Snapshot?) {
        val app = context.applicationContext
        if (snap == null) {
            last = null
            writer.execute {
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
            }
            return
        }
        val raw = encode(snap)
        // the page often comes back identical: nothing to write then
        if (raw == last) return
        last = raw
        writer.execute {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, raw).apply()
        }
    }

    private fun encode(s: Snapshot): String {
        val cards = JSONArray()
        for (c in s.cards) {
            cards.put(
                JSONObject()
                    .put("id", c.note.id)
                    .put("title", c.note.title)
                    .put("body", c.note.body)
                    .put("color", c.note.color)
                    .put("updated", c.note.updated)
                    .put("shown", c.title)
                    .put("preview", c.preview)
                    .put("date", c.date)
            )
        }
        val counts = JSONObject()
        for ((k, v) in s.counts) counts.put(k.toString(), v)
        return JSONObject()
            .put("cards", cards)
            .put("count", s.count)
            .put("all", s.all)
            .put("counts", counts)
            .toString()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InklessApp(store: Store) {
    val context = LocalContext.current
    val ui = remember { context.getSharedPreferences("inkless_ui", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    // THEME_SYSTEM until he picks one in Profile, so a phone in dark mode keeps opening
    // on the same black pages it always did
    var themeChoice by remember { mutableStateOf(InkTheme.read(context)) }
    val themeId = InkTheme.resolve(themeChoice, isSystemInDarkTheme())
    val ink = InkTheme.of(themeId)
    val dark = ink.dark

    // what the last visit left behind, read once at the start of this one
    val warm = remember { Warm.page }
    val warmFolders = remember { Warm.folders }
    // the list on screen came from the disk cache and has not been checked against the
    // database yet: a note opened now is read in full first
    var fromDisk by remember { mutableStateOf(Warm.fromDisk) }

    // only the notes in view are held in memory
    val notes = remember {
        mutableStateListOf<Card>().apply { warm?.let { addAll(it.cards) } }
    }
    val folders = remember {
        mutableStateListOf<Folder>().apply { warmFolders?.let { addAll(it) } }
    }
    var total by remember { mutableStateOf(warm?.count ?: 0) }
    var allNotes by remember { mutableStateOf(warm?.all ?: 0) }
    var counts by remember { mutableStateOf(warm?.counts ?: emptyMap<Long, Int>()) }
    // a warm start already has the notes, so there is nothing to wait for
    var loaded by remember { mutableStateOf(warm != null) }
    var loadingMore by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(ui.getInt("sort", 0)) }
    var chosen by remember { mutableStateOf(0L) }
    // bump these to ask for fresh data
    var reload by remember { mutableStateOf(0) }
    var dataKey by remember { mutableStateOf(0) }
    // counts reads so a slow load cannot land on top of a newer one
    var seq by remember { mutableStateOf(0) }

    // the list state lives out here: Home leaves composition when another tab is
    // picked, and with the state inside it the list went back to the top every time
    val grid = rememberLazyGridState()

    var editing by remember { mutableStateOf<Note?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var newFolderOpen by remember { mutableStateOf(false) }

    // the four pages sit side by side and slide: the tab that is showing is the page
    // the pager settled on, so the nav bar and the page can never disagree
    val pager = rememberPagerState { 4 }
    val tab = pager.currentPage
    fun goTo(i: Int) {
        val from = pager.currentPage
        if (i == from) return
        scope.launch {
            // One tab away slides, the way a swipe would. Two or three away cuts
            // straight there: animating across would compose and lay out the pages in
            // between for a few frames each, which is the heaviest thing this screen
            // can do, and nobody sees them.
            if (abs(i - from) <= 1) pager.animateScrollToPage(i) else pager.scrollToPage(i)
        }
    }

    // the page as it is drawn, kept for the next frame and for the next cold start
    fun keepPage(snap: Snapshot?) {
        Warm.page = snap
        Warm.fromDisk = false
        HomeCache.save(context, snap)
    }

    // opening a note whose card came from the cache: the cached card only holds the
    // first characters of the body, so the whole note is read before the editor opens
    fun openNote(n: Note) {
        if (!fromDisk) {
            editing = n
            editorOpen = true
            return
        }
        scope.launch {
            val full = withContext(Dispatchers.IO) {
                store.awaitWrites()
                store.getNote(n.id)
            } ?: n
            editing = full
            editorOpen = true
        }
    }

    // the graph knows a note by its id only, so the whole note is read before the
    // editor opens on it (the graph holds no bodies)
    fun openNoteById(id: Long) {
        scope.launch {
            val full = withContext(Dispatchers.IO) {
                store.awaitWrites()
                store.getNote(id)
            }
            if (full != null) {
                editing = full
                editorOpen = true
            }
        }
    }

    val bg = ink.bg
    val fg = ink.fg
    val muted = ink.muted
    val cardBg = ink.card
    val cardBrd = ink.cardBorder

    // the spinner is not shown straight away: a first page that arrives quickly is
    // drawn without one, so reopening the app goes from the last frame to the notes
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        if (loaded) {
            slow = false
        } else {
            delay(SPINNER_AFTER)
            if (!loaded) slow = true
        }
    }

    // the folder list is small, so it is read once
    LaunchedEffect(Unit) {
        val f = withContext(Dispatchers.IO) { store.loadFolders() }
        // a warm start drew the same folders already: leave them where they are
        if (f != folders) {
            folders.clear()
            folders.addAll(f)
        }
        Warm.folders = f
    }

    // the home page: a search, a sort or a folder tap asks the database for the first page again
    LaunchedEffect(query, sort, chosen, reload) {
        seq += 1
        val mine = seq
        if (query.isNotEmpty()) delay(160)
        val page = withContext(Dispatchers.IO) {
            store.awaitWrites()
            Page(
                cards = cards(store.page(query, chosen, sort, 0, PAGE)),
                count = store.count(query, chosen),
                all = store.totalNotes(),
                counts = store.folderCounts()
            )
        }
        if (mine != seq) return@LaunchedEffect
        // the same notes the frame is already showing: leave the list alone, so a
        // reload after a warm start rebuilds nothing under the user's eyes
        val same = total == page.count && notes.size == page.cards.size &&
            notes.indices.all {
                notes[it].note.id == page.cards[it].note.id &&
                    notes[it].note.updated == page.cards[it].note.updated
            }
        if (!same) {
            notes.clear()
            notes.addAll(page.cards)
        }
        total = page.count
        allNotes = page.all
        counts = page.counts
        loaded = true
        // a filtered or searched list cannot stand in for the home page next time, so
        // only the unfiltered page is kept
        if (query.isEmpty() && chosen == 0L) {
            keepPage(Snapshot(page.cards, page.count, page.all, page.counts))
        }
        fromDisk = false
    }

    // a new search, sort or folder starts at the top of the list (only when one of
    // them really changed, not every time the Home tab comes back)
    LaunchedEffect(query, chosen, sort) { grid.scrollToItem(0) }

    // folder numbers only, after a note was saved or deleted in place
    LaunchedEffect(dataKey) {
        if (dataKey == 0) return@LaunchedEffect
        val c = withContext(Dispatchers.IO) {
            store.awaitWrites()
            store.folderCounts() to store.totalNotes()
        }
        counts = c.first
        allNotes = c.second
        // keep what the next open draws in step with the list on screen
        keepPage(
            if (query.isEmpty() && chosen == 0L) Snapshot(notes.toList(), total, allNotes, counts) else null
        )
    }

    // Nothing is done for the graph here. Reading and mapping every note at start-up
    // made the whole app slow on a big collection, so the graph does no work until its
    // tab is opened; what it builds then stays in memory for the rest of the process
    // (see GraphWarm and GraphTab in GraphScreen.kt).

    fun loadMore() {
        if (loadingMore || notes.size >= total) return
        val mine = seq
        val at = notes.size
        val q = query
        val s = sort
        val f = chosen
        loadingMore = true
        scope.launch {
            val more = withContext(Dispatchers.IO) { cards(store.page(q, f, s, at, PAGE)) }
            if (mine == seq && q == query && s == sort && f == chosen) notes.addAll(more)
            loadingMore = false
        }
    }

    // the bars follow the page, and a change of theme repaints them without a restart
    LaunchedEffect(themeId) { InkTheme.bars(context as? Activity, ink) }
    CompositionLocalProvider(LocalInk provides ink) {
    MaterialTheme(colorScheme = InkTheme.scheme(ink)) {
        Box(Modifier.fillMaxSize().background(bg)) {
            if (loaded) {
            Scaffold(containerColor = bg) { pad ->
                // the pages follow the finger: left goes to the next tab, right to the
                // one before, and the ends simply do not move. A page scrolls its own
                // list vertically, so a vertical drag is untouched, and anything inside
                // a page that wants a horizontal drag (the folders breadcrumb) takes it
                // before the pager sees it
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize().padding(pad),
                    userScrollEnabled = !editorOpen && !newFolderOpen,
                    // The page next door is composed before the finger moves, not on
                    // the first frame of the drag. Without this the first touch paid
                    // for building a whole page and the swipe started heavy.
                    beyondBoundsPageCount = 1
                ) { page ->
                    if (page == 0) {
                        HomeV2(
                            notes = notes,
                            state = grid,
                            total = total,
                            folders = folders,
                            counts = counts,
                            query = query,
                            onQuery = { query = it },
                            sort = sort,
                            onSort = { sort = it; ui.edit().putInt("sort", it).apply() },
                            chosen = chosen,
                            onChosen = { chosen = it },
                            loadingMore = loadingMore,
                            dark = dark,
                            fg = fg,
                            muted = muted,
                            onLoadMore = { loadMore() },
                            onNewFolder = { newFolderOpen = true },
                            onOpen = { openNote(it) }
                        )
                    } else if (page == 1) {
                        FoldersV2(
                            store = store,
                            folders = folders,
                            counts = counts,
                            refreshKey = dataKey,
                            dark = dark,
                            fg = fg,
                            muted = muted,
                            onOpenFolder = { f -> query = f.name; goTo(0) },
                            onNewFolder = { newFolderOpen = true },
                            onOpenNote = { openNote(it) }
                        )
                    } else if (page == 2) {
                        GraphTab(
                            store = store,
                            folders = folders,
                            refreshKey = dataKey,
                            dark = dark,
                            bg = bg,
                            fg = fg,
                            muted = muted,
                            // true only while the graph is the page on screen: its sway
                            // stops the moment another tab, the editor or a dialog covers it
                            active = tab == 2 && !editorOpen && !newFolderOpen,
                            onOpenNote = { id -> openNoteById(id) }
                        )
                    } else {
                        MorePage(
                            noteCount = allNotes,
                            folderCount = folders.size,
                            dark = dark,
                            themeId = themeId,
                            onTheme = { id -> themeChoice = id; InkTheme.save(context, id) },
                            fg = fg,
                            muted = muted,
                            cardBg = cardBg,
                            cardBrd = cardBrd
                        ) { _, restoredFolders ->
                            folders.clear()
                            folders.addAll(restoredFolders)
                            Warm.folders = restoredFolders.toList()
                            // a restore can change every note: draw the next open from
                            // what the reload below reads, not from what was on screen
                            keepPage(null)
                            reload += 1
                            dataKey += 1
                        }
                    }
                }
            }

            BottomChrome(tab, { i -> goTo(i) }, dark) { editing = null; editorOpen = true }

            } else if (slow) {
                // only a load that is genuinely taking a while shows this
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = ink.accent)
            }

            if (editorOpen) {
                NoteEditorV2(
                    start = editing,
                    folders = folders,
                    dark = dark,
                    bg = bg,
                    fg = fg,
                    muted = muted,
                    onCancel = { editorOpen = false },
                    onDelete = { note ->
                        notes.removeAll { it.note.id == note.id }
                        total = (total - 1).coerceAtLeast(0)
                        store.deleteNote(note.id)
                        dataKey += 1
                        editorOpen = false
                    },
                    onSave = { note ->
                        val i = notes.indexOfFirst { it.note.id == note.id }
                        if (i >= 0) notes[i] = cards(listOf(note)).first() else reload += 1
                        store.upsert(note)
                        dataKey += 1
                        editorOpen = false
                    }
                )
            }

            if (newFolderOpen) {
                NewFolderDialog(
                    dark = dark,
                    muted = muted,
                    onDismiss = { newFolderOpen = false },
                    onCreate = { name, color, emoji ->
                        folders.add(
                            Folder(
                                id = System.currentTimeMillis(),
                                name = name,
                                color = color,
                                emoji = emoji
                            )
                        )
                        store.saveFolders(folders)
                        Warm.folders = folders.toList()
                        newFolderOpen = false
                    }
                )
            }
        }
    }
    }
}
