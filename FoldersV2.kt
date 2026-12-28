package inkless.pilot
// FOLDERS V2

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

private var current by mutableStateOf(0L)
private val opened = mutableStateMapOf<Long, Boolean>()

private class Tree(
    val folders: List<Folder>,
    val byFolder: Map<Long, List<Note>>,
    val parents: Map<Long, Long>,
    val dark: Boolean,
    val fg: Color,
    val muted: Color,
    val onNote: (Note) -> Unit
) {
    val card = if (dark) Color(0xFF1C1D22) else Color.White
    val accent = if (dark) Color(0xFF4DA3FF) else Color(0xFF0066CC)
    val line = if (dark) Color(0xFF5A5F6B) else Color(0xFFB9BCC4)
    fun parentOf(id: Long): Long = parents[id]?.takeIf { p -> folders.any { it.id == p } } ?: 0L
    fun kids(id: Long) = folders.filter { parentOf(it.id) == id }
    fun files(id: Long) = byFolder[id] ?: emptyList()
    fun count(id: Long): Int = files(id).size + kids(id).sumOf { count(it.id) }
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
    Canvas(modifier.size(14.dp)) {
        val w = size.width
        val a = if (left) 0.7f else 0.3f
        val b = if (left) 0.3f else 0.7f
        drawLine(tint, Offset(w * a, w * 0.15f), Offset(w * b, w * 0.5f), w * 0.16f, StrokeCap.Round)
        drawLine(tint, Offset(w * b, w * 0.5f), Offset(w * a, w * 0.85f), w * 0.16f, StrokeCap.Round)
    }
}

@Composable
private fun FolderRow(t: Tree, f: Folder) {
    val hasInside = t.kids(f.id).isNotEmpty() || t.files(f.id).isNotEmpty()
    val open = opened[f.id] ?: true
    val turn by animateFloatAsState(if (open) 90f else 0f, tween(220))
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).fillMaxHeight().clickable { current = f.id },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Tile(f, 32)
            Spacer(Modifier.width(10.dp))
            Text(
                f.name, color = t.fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            Text("${t.count(f.id)}", color = t.muted, fontSize = 14.sp)
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .semantics { contentDescription = "Open or close ${f.name}" }
                .clickable(enabled = hasInside) { opened[f.id] = !open },
            contentAlignment = Alignment.Center
        ) { if (hasInside) Chevron(t.muted, Modifier.rotate(turn)) }
    }
}

@Composable
private fun NoteRow(t: Tree, n: Note) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).clickable { t.onNote(n) }.padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(18.dp, 22.dp)) {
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
        Spacer(Modifier.width(10.dp))
        Text(
            n.title.ifBlank { n.body.lineSequence().firstOrNull()?.ifBlank { null } ?: "Untitled" },
            color = t.fg.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

// the connector line in front of each item
@Composable
private fun Branch(t: Tree, last: Boolean, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().drawBehind {
            val x = 10.dp.toPx()
            val y = 24.dp.toPx()
            val w = 1.5.dp.toPx()
            drawLine(t.line, Offset(x, 0f), Offset(x, if (last) y else size.height), w)
            drawLine(t.line, Offset(x, y), Offset(x + 14.dp.toPx(), y), w)
        }.padding(start = 28.dp)
    ) { content() }
}

@Composable
private fun Children(t: Tree, id: Long, showFiles: Boolean = true) {
    val kids = t.kids(id)
    val all = if (showFiles) t.files(id) else emptyList()
    val files = all.take(3)
    Column {
        kids.forEachIndexed { i, f ->
            key(f.id) {
                Branch(t, i == kids.lastIndex && all.isEmpty()) { Node(t, f) }
            }
        }
        files.forEachIndexed { i, n ->
            key(n.id) { Branch(t, i == files.lastIndex && all.size <= 3) { NoteRow(t, n) } }
        }
        if (all.size > 3) {
            Branch(t, true) {
                Box(Modifier.fillMaxWidth().height(48.dp).clickable { current = id }, contentAlignment = Alignment.CenterStart) {
                    Text("+${all.size - 3} more", color = t.accent, fontSize = 14.sp)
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
        Modifier.size(42.dp).clip(CircleShape).background(t.card)
            .semantics { contentDescription = "New folder" }
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { PlusIcon(t.accent, 16.dp) }
}

@Composable
internal fun FoldersV2(
    folders: List<Folder>,
    notes: List<Note>,
    dark: Boolean,
    fg: Color,
    muted: Color,
    onOpenFolder: (Folder) -> Unit,
    onNewFolder: () -> Unit,
    onOpenNote: (Note) -> Unit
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
    val byFolder by remember(notes) { derivedStateOf { notes.groupBy { it.folderId } } }
    val t = Tree(folders, byFolder, parents, dark, fg, muted, onOpenNote)
    val here = folders.firstOrNull { it.id == current }

    BackHandler(enabled = here != null) { current = t.parentOf(current) }

    val slide = remember(current) { Animatable(1f) }
    LaunchedEffect(current) { slide.animateTo(0f, tween(260)) }

    LazyColumn(
        Modifier.fillMaxSize().graphicsLayer {
            translationX = slide.value * 40.dp.toPx()
            alpha = 1f - slide.value
        },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (here == null) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Folders", color = fg, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        val inside = folders.sumOf { t.files(it.id).size }
                        Text("${folders.size} folders · $inside notes", color = muted, fontSize = 13.sp)
                    }
                    AddButton(t) { adding = true }
                }
            }
            items(t.kids(0L), key = { it.id }) { f ->
                Box(
                    Modifier.fillMaxWidth().background(t.card, RoundedCornerShape(22.dp))
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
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
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable { current = up?.id ?: 0L }
                        .padding(vertical = 10.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Chevron(t.accent, left = true)
                    Spacer(Modifier.width(6.dp))
                    Text(up?.name ?: "Folders", color = t.accent, fontSize = 17.sp)
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Tile(here, 52)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(here.name, color = fg, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text("${t.count(here.id)} notes", color = muted, fontSize = 13.sp)
                    }
                    AddButton(t) { adding = true }
                }
            }
            if (t.kids(here.id).isNotEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().background(t.card, RoundedCornerShape(22.dp))
                            .padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                    ) { Children(t, here.id, showFiles = false) }
                }
            }
            if (t.kids(here.id).isEmpty() && t.files(here.id).isEmpty()) {
                item { Text("This folder is empty.", color = muted, fontSize = 14.sp) }
            }
            // only the notes on screen are drawn
            items(t.files(here.id), key = { "n${it.id}" }) { n ->
                Box(
                    Modifier.fillMaxWidth().background(t.card, RoundedCornerShape(14.dp))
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
                Store(context).saveFolders(list)
                val inside = here?.id
                if (inside != null) {
                    parents[id] = inside
                    prefs.edit().putLong(id.toString(), inside).apply()
                    opened[inside] = true
                }
                adding = false
            }
        )
    }
}
