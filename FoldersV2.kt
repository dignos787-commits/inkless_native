package inkless.pilot
// FOLDERS V3: the tree reads counts and previews from the database

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// how many notes of one folder the folder page holds at a time
private const val FOLDER_PAGE = 60

// one folder line is this tall: smaller than the 48dp the page used to use, so a
// screen holds more folders at once; the tile, the name and the count shrink with it
private val ROW_H = 36.dp

private var current by mutableStateOf(0L)
private val opened = mutableStateMapOf<Long, Boolean>()

// Which folders were left open is kept with the rest of the UI state, in the same small
// file the home page uses. Only the closed ones are written: a folder is open by
// default, so a fresh install and a folder that was never touched cost nothing.
private const val VIEW_PREFS = "inkless_ui"
private const val CLOSED = "folders_closed"
private var openedLoaded = false

private fun viewPrefs(context: Context) =
    context.getSharedPreferences(VIEW_PREFS, Context.MODE_PRIVATE)

private fun loadOpened(context: Context) {
    if (openedLoaded) return
    openedLoaded = true
    val ids = try {
        viewPrefs(context).getStringSet(CLOSED, null)
    } catch (e: Exception) {
        null
    } ?: return
    for (raw in ids) {
        val id = raw.toLongOrNull() ?: continue
        if (opened[id] == null) opened[id] = false
    }
}

private fun saveOpened(context: Context) {
    val closed = HashSet<String>(4)
    for ((id, open) in opened) if (!open) closed.add(id.toString())
    viewPrefs(context).edit().putStringSet(CLOSED, closed).apply()
}

private class Tree(
    val folders: List<Folder>,
    val counts: Map<Long, Int>,
    val preview: Map<Long, List<Note>>,
    val parents: Map<Long, Long>,
    val dark: Boolean,
    val fg: Color,
    val muted: Color,
    val onNote: (Note) -> Unit,
    val onToggle: () -> Unit
) {
    val card = if (dark) Color(0xFF1C1D22) else Color.White
    val accent = if (dark) Color(0xFF4DA3FF) else Color(0xFF0066CC)
    val line = if (dark) Color(0xFF5A5F6B) else Color(0xFFB9BCC4)
    fun parentOf(id: Long): Long = parents[id]?.takeIf { p -> folders.any { it.id == p } } ?: 0L
    fun kids(id: Long) = folders.filter { parentOf(it.id) == id }
    fun files(id: Long) = preview[id] ?: emptyList()
    fun inside(id: Long): Int = counts[id] ?: 0
    fun count(id: Long): Int = inside(id) + kids(id).sumOf { count(it.id) }
}

@Composable
private fun Tile(f: Folder, size: Int) {
    val c = FolderLight[f.color % FolderLight.size]
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 4 + 2).dp))
            .background(Brush.verticalGradient(listOf(lighten(c, 0.28f), c))),
        contentAlignment = Alignment.Center
    ) { Text(f.emoji, fontSize = (size * 0.52f).sp) }
}

@Composable
private fun Chevron(tint: Color, modifier: Modifier = Modifier, left: Boolean = false) {
    Canvas(modifier.size(12.dp)) {
        val w = size.width
        val a = if (left) 0.7f else 0.3f
        val b = if (left) 0.3f else 0.7f
        drawLine(tint, Offset(w * a, w * 0.15f), Offset(w * b, w * 0.5f), w * 0.16f, StrokeCap.Round)
        drawLine(tint, Offset(w * b, w * 0.5f), Offset(w * a, w * 0.85f), w * 0.16f, StrokeCap.Round)
    }
}

@Composable
private fun FolderRow(t: Tree, f: Folder) {
    val hasInside = t.kids(f.id).isNotEmpty() || t.inside(f.id) > 0
    val open = opened[f.id] ?: true
    val turn by animateFloatAsState(if (open) 90f else 0f, tween(220))
    Row(Modifier.fillMaxWidth().height(ROW_H), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).fillMaxHeight().clickable { current = f.id },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Tile(f, 26)
            Spacer(Modifier.width(8.dp))
            Text(
                f.name, color = t.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            Text("${t.count(f.id)}", color = t.muted, fontSize = 12.sp)
        }
        Box(
            Modifier.size(32.dp).clip(CircleShape)
                .semantics { contentDescription = "Open or close ${f.name}" }
                .clickable(enabled = hasInside) { opened[f.id] = !open; t.onToggle() },
            contentAlignment = Alignment.Center
        ) { if (hasInside) Chevron(t.muted, Modifier.rotate(turn)) }
    }
}

@Composable
private fun NoteRow(t: Tree, n: Note) {
    Row(
        Modifier.fillMaxWidth().height(ROW_H).clickable { t.onNote(n) }.padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(16.dp, 20.dp)) {
            val w = size.width
            val h = size.height
            val page = Path().apply {
                moveTo(w * 0.1f, h * 0.05f)
                lineTo(w * 0.62f, h * 0.05f)
                lineTo(w * 0.92f, h * 0.3f)
                lineTo(w * 0.92f, h * 0.95f)
                lineTo(w * 0.1f, h * 0.95f)
                close()
            }
            drawPath(page, t.accent, style = Stroke(w * 0.1f, join = StrokeJoin.Round))
            drawLine(t.accent, Offset(w * 0.3f, h * 0.52f), Offset(w * 0.72f, h * 0.52f), w * 0.09f, StrokeCap.Round)
            drawLine(t.accent, Offset(w * 0.3f, h * 0.72f), Offset(w * 0.62f, h * 0.72f), w * 0.09f, StrokeCap.Round)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            n.title.ifBlank { n.body.lineSequence().firstOrNull()?.ifBlank { null } ?: "Untitled" },
            color = t.fg.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

// the connector line in front of each item
@Composable
private fun Branch(t: Tree, last: Boolean, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().drawBehind {
            val x = 10.dp.toPx()
            val y = 18.dp.toPx()
            val w = 1.5.dp.toPx()
            drawLine(t.line, Offset(x, 0f), Offset(x, if (last) y else size.height), w)
            drawLine(t.line, Offset(x, y), Offset(x + 14.dp.toPx(), y), w)
        }.padding(start = 24.dp)
    ) { content() }
}

@Composable
private fun Children(t: Tree, id: Long, showFiles: Boolean = true) {
    val kids = t.kids(id)
    val all = if (showFiles) t.files(id) else emptyList()
    val inside = if (showFiles) t.inside(id) else 0
    val files = all.take(3)
    Column {
        kids.forEachIndexed { i, f ->
            key(f.id) {
                Branch(t, i == kids.lastIndex && inside == 0) { Node(t, f) }
            }
        }
        files.forEachIndexed { i, n ->
            key(n.id) { Branch(t, i == files.lastIndex && inside <= 3) { NoteRow(t, n) } }
        }
        if (inside > 3) {
            Branch(t, true) {
                Box(Modifier.fillMaxWidth().height(ROW_H).clickable { current = id }, contentAlignment = Alignment.CenterStart) {
                    Text("+${inside - 3} more", color = t.accent, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun Node(t: Tree, f: Folder) {
    Column {
        FolderRow(t, f)
        AnimatedVisibility(opened[f.id] ?: true, enter = expandVertically(), exit = shrinkVertically()) {
            Box(Modifier.padding(start = 6.dp)) { Children(t, f.id) }
        }
    }
}

@Composable
private fun AddButton(t: Tree, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(t.card)
            .semantics { contentDescription = "New folder" }
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { PlusIcon(t.accent, 14.dp) }
}

@Composable
internal fun FoldersV2(
    store: Store,
    folders: List<Folder>,
    counts: Map<Long, Int>,
    refreshKey: Int,
    dark: Boolean,
    fg: Color,
    muted: Color,
    onOpenFolder: (Folder) -> Unit,
    onNewFolder: () -> Unit,
    onOpenNote: (Note) -> Unit,
    play: Boolean
) {
    val context = LocalContext.current
    // which folder is inside which; saved separately so old data is not changed
    val prefs = remember { context.getSharedPreferences("inkless_tree", Context.MODE_PRIVATE) }
    val parents = remember {
        mutableStateMapOf<Long, Long>().also { map ->
            for ((k, v) in prefs.all) {
                val id = k.toLongOrNull()
                if (id != null && v is Long) map[id] = v
            }
        }
    }
    var adding by remember { mutableStateOf(false) }
    // the tree's open and closed folders are read before the first row is drawn, so the
    // page never flashes every folder open and then folds them
    remember { loadOpened(context) }

    // three notes per folder for the tree, never the whole table
    var preview by remember { mutableStateOf<Map<Long, List<Note>>>(emptyMap()) }
    LaunchedEffect(refreshKey, folders.size) {
        preview = withContext(Dispatchers.IO) { store.previews(3) }
    }

    val t = Tree(folders, counts, preview, parents, dark, fg, muted, onOpenNote) {
        saveOpened(context)
    }
    val here = folders.firstOrNull { it.id == current }

    // the notes of the folder that is open, one page at a time
    var items by remember { mutableStateOf<List<Note>>(emptyList()) }
    var more by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(current, refreshKey) {
        if (current == 0L) {
            items = emptyList()
            more = false
        } else {
            val first = withContext(Dispatchers.IO) { store.page("", current, SORT_UPDATED, 0, FOLDER_PAGE) }
            items = first
            more = first.size >= FOLDER_PAGE
        }
    }

    BackHandler(enabled = here != null) { current = t.parentOf(current) }

    // the same cascade the home page uses, started when this page settles into view
    val enter = rememberEntrance(play)

    val slide = remember(current) { Animatable(1f) }
    LaunchedEffect(current) { slide.animateTo(0f, tween(260)) }

    val listState = rememberLazyListState()
    val atEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(atEnd, items.size, more, current) {
        if (atEnd && more && !loading && current != 0L) {
            loading = true
            val next = withContext(Dispatchers.IO) {
                store.page("", current, SORT_UPDATED, items.size, FOLDER_PAGE)
            }
            if (current != 0L) {
                items = items + next
                more = next.size >= FOLDER_PAGE
            }
            loading = false
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().graphicsLayer {
            translationX = slide.value * 40.dp.toPx()
        },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (here == null) {
            item {
                Row(Modifier.enter(enter, 0), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        // the same title style the home page uses, so both pages
                        // open with the same heading
                        Text("Folders", color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        val inside = folders.sumOf { counts[it.id] ?: 0 }
                        Text("${folders.size} folders · $inside notes", color = muted, fontSize = 12.sp)
                    }
                    AddButton(t) { adding = true }
                }
            }
            itemsIndexed(t.kids(0L), key = { _, f -> f.id }) { i, f ->
                Box(
                    // three buckets, not one step per folder: the first three cards
                    // start together, then the next three, then everything else
                    Modifier.fillMaxWidth().enter(enter, 1 + i.coerceAtMost(2))
                        .background(t.card, RoundedCornerShape(18.dp))
                        .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                ) { Node(t, f) }
            }
            if (folders.isEmpty()) {
                item { Text("No folders yet. Tap + to add one.", color = muted, fontSize = 14.sp) }
            }
        } else {
            val path = generateSequence(here) { f -> folders.firstOrNull { it.id == t.parentOf(f.id) } }
                .toList().asReversed()
            val up = path.getOrNull(path.size - 2)
            item {
                Row(
                    Modifier.enter(enter, 0)
                        .clip(RoundedCornerShape(12.dp)).clickable { current = up?.id ?: 0L }
                        .padding(vertical = 10.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Chevron(t.accent, left = true)
                    Spacer(Modifier.width(6.dp))
                    Text(up?.name ?: "Folders", color = t.accent, fontSize = 17.sp)
                }
            }
            item {
                Row(Modifier.enter(enter, 1).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Text("Folders", color = muted, fontSize = 13.sp, modifier = Modifier.clickable { current = 0L }.padding(6.dp))
                    for (f in path) {
                        Text("›", color = muted, fontSize = 13.sp)
                        Text(
                            f.name, color = if (f.id == here.id) t.accent else muted, fontSize = 13.sp,
                            modifier = Modifier.clickable { current = f.id }.padding(6.dp)
                        )
                    }
                }
            }
            item {
                Row(Modifier.enter(enter, 2), verticalAlignment = Alignment.CenterVertically) {
                    Tile(here, 44)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(here.name, color = fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("${t.count(here.id)} notes", color = muted, fontSize = 12.sp)
                    }
                    AddButton(t) { adding = true }
                }
            }
            if (t.kids(here.id).isNotEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().background(t.card, RoundedCornerShape(18.dp))
                            .padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
                    ) { Children(t, here.id, showFiles = false) }
                }
            }
            if (t.kids(here.id).isEmpty() && t.inside(here.id) == 0) {
                item { Text("This folder is empty.", color = muted, fontSize = 14.sp) }
            }
            // only the notes on screen are drawn, one page at a time
            itemsIndexed(items, key = { _, n -> "n${n.id}" }) { i, n ->
                Box(
                    Modifier.fillMaxWidth().enter(enter, 3)
                        .background(t.card, RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp)
                ) { NoteRow(t, n) }
            }
        }
    }

    if (adding) {
        NewFolderDialog(
            dark = dark,
            muted = muted,
            onDismiss = { adding = false },
            onCreate = { name, color, emoji ->
                val id = System.currentTimeMillis()
                @Suppress("UNCHECKED_CAST")
                val list = folders as MutableList<Folder>
                list.add(Folder(id = id, name = name, color = color, emoji = emoji))
                store.saveFolders(list)
                val inside = here?.id
                if (inside != null) {
                    parents[id] = inside
                    prefs.edit().putLong(id.toString(), inside).apply()
                    opened[inside] = true
                    saveOpened(context)
                }
                adding = false
            }
        )
    }
}
