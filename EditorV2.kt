package inkless.pilot
// EDITOR V2

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TODO = "○ "
private const val DONE = "◉ "
private const val BULLET = "• "
private val PREFIX = Regex("^(○ |◉ |• |\\d+\\. )")

private fun lineStart(t: String, pos: Int) = t.lastIndexOf('\n', pos - 1) + 1
private fun prefixAt(t: String, start: Int) = PREFIX.find(t.substring(start).substringBefore('\n'))?.value ?: ""
private fun nextNumber(p: String) = (p.removeSuffix(". ").toIntOrNull() ?: 0) + 1

// add, change or remove the list mark of the current line
private fun setList(v: TextFieldValue, kind: String): TextFieldValue {
    val t = v.text
    val s = lineStart(t, v.selection.start)
    val old = prefixAt(t, s)
    val same = when (kind) {
        TODO -> old == TODO || old == DONE
        BULLET -> old == BULLET
        else -> old.endsWith(". ")
    }
    val new = when {
        same -> ""
        kind == "1. " && s > 0 -> "${nextNumber(prefixAt(t, lineStart(t, s - 1)))}. "
        else -> kind
    }
    val cursor = (v.selection.start - old.length + new.length).coerceAtLeast(s + new.length)
    val text = t.substring(0, s) + new + t.substring(s + old.length)
    return TextFieldValue(text, TextRange(cursor.coerceAtMost(text.length)))
}

// Enter continues the list; tapping a circle ticks it
private fun smart(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    val t = new.text
    val c = new.selection.start
    if (!new.selection.collapsed) return new
    if (t == old.text) {
        if (c == old.selection.start) return new
        val s = lineStart(t, c)
        val p = prefixAt(t, s)
        if ((p == TODO || p == DONE) && c - s <= 1) {
            val mark = if (p == TODO) DONE else TODO
            return TextFieldValue(t.substring(0, s) + mark + t.substring(s + 2), TextRange(s + 2))
        }
        return new
    }
    if (t.length != old.text.length + 1 || c == 0 || t[c - 1] != '\n') return new
    val s = lineStart(t, c - 1)
    val p = prefixAt(t, s)
    if (p.isEmpty()) return new
    if (c - 1 - s == p.length) { // empty item: end the list
        return TextFieldValue(t.substring(0, s) + t.substring(c), TextRange(s))
    }
    val next = when {
        p == DONE -> TODO
        p.endsWith(". ") -> "${nextNumber(p)}. "
        else -> p
    }
    return TextFieldValue(t.substring(0, c) + next + t.substring(c), TextRange(c + next.length))
}

private fun listStyle(muted: Color, blue: Color) = VisualTransformation { text ->
    val styled = buildAnnotatedString {
        append(text.text)
        var s = 0
        for (line in text.text.split('\n')) {
            if (line.startsWith(TODO) || line.startsWith(DONE)) {
                addStyle(SpanStyle(color = blue, fontSize = 20.sp), s, s + 1)
            }
            if (line.startsWith(DONE)) {
                addStyle(SpanStyle(color = muted, textDecoration = TextDecoration.LineThrough), s + 2, s + line.length)
            }
            s += line.length + 1
        }
    }
    TransformedText(styled, OffsetMapping.Identity)
}

private const val I_BACK = "M15 5l-7 7 7 7"
private const val I_UNDO = "M9 6L4 11l5 5M4 11h10a6 6 0 0 1 6 6v1"
private const val I_REDO = "M15 6l5 5-5 5M20 11H10a6 6 0 0 0-6 6v1"
private const val I_PIN = "M8 3h8M9 3.500L8.500 10C6.800 11 6 12.500 6 14h12c0-1.500-0.800-3-2.500-4L15 3.500M12 14v7"
private const val I_MORE = "M12 5h0.010M12 12h0.010M12 19h0.010"
private const val I_CHECK = "M8 3h8a5 5 0 0 1 5 5v8a5 5 0 0 1-5 5H8a5 5 0 0 1-5-5V8a5 5 0 0 1 5-5zM8 12l3 3 5-6"
private const val I_BULLET = "M10 6h10M10 12h10M10 18h10M4.500 6h0.010M4.500 12h0.010M4.500 18h0.010"
private const val I_NUMBER = "M11 6h9M11 12h9M11 18h9M4 4.500l1.500-1v6M3.500 15h3v2.500h-3V20h3"
private const val I_DROP = "M12 2.500S5 10 5 14.500a7 7 0 0 0 14 0C19 10 12 2.500 12 2.500z"
private const val I_FOLDER = "M2.500 7a3 3 0 0 1 3-3h3.300c0.800 0 1.500 0.300 2 0.900L12 6.200h6.500a3 3 0 0 1 3 3V17a3 3 0 0 1-3 3h-13a3 3 0 0 1-3-3z"
private const val I_LINK = "M10.5 13.5l3-3M8 11l-1.6 1.6a3.1 3.1 0 1 0 4.4 4.4L12.4 15.4M16 13l1.6-1.6a3.1 3.1 0 1 0-4.4-4.4L11.6 8.6"
private const val I_SHARE = "M6 12l12-7M6 12l12 7M6 12h0.010M18 5h0.010M18 19h0.010"

@Composable
private fun Btn(
    label: String,
    d: String,
    tint: Color,
    back: Color = Color.Transparent,
    fill: Boolean = false,
    width: Float = 2.4f,
    onClick: () -> Unit
) {
    val path = remember(d) { PathParser().parsePathString(d).toPath() }
    Box(
        Modifier.size(48.dp).clip(CircleShape).background(back)
            .semantics { contentDescription = label }
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(23.dp)) {
            scale(size.width / 24f, pivot = Offset.Zero) {
                if (fill) drawPath(path, tint)
                else drawPath(path, tint, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
internal fun NoteEditorV2(
    start: Note?,
    folders: List<Folder>,
    dark: Boolean,
    bg: Color,
    fg: Color,
    muted: Color,
    onCancel: () -> Unit,
    onDelete: (Note) -> Unit,
    onSave: (Note) -> Unit
) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val id = remember { start?.id ?: System.currentTimeMillis() }
    var title by remember { mutableStateOf(start?.title ?: "") }
    var body by remember { mutableStateOf(TextFieldValue(start?.body ?: "")) }
    var color by remember { mutableStateOf(start?.color ?: 0) }
    var pinned by remember { mutableStateOf(start?.pinned ?: false) }
    var folderId by remember { mutableStateOf(start?.folderId ?: 0L) }
    var menu by remember { mutableStateOf(false) }
    var folderMenu by remember { mutableStateOf(false) }
    var palette by remember { mutableStateOf(false) }
    // the notes this one is linked to, and their titles, read when the editor opens
    var linked by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var linkedTitles by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var linksOpen by remember { mutableStateOf(false) }
    val linksScope = rememberCoroutineScope()
    val undo = remember { mutableStateListOf<TextFieldValue>() }
    val redo = remember { mutableStateListOf<TextFieldValue>() }
    var lastMark by remember { mutableStateOf(0L) }

    fun change(v: TextFieldValue, force: Boolean = false) {
        if (v.text != body.text) {
            val now = System.currentTimeMillis()
            if (force || undo.isEmpty() || now - lastMark > 700) {
                undo.add(body)
                if (undo.size > 100) undo.removeAt(0)
            }
            lastMark = now
            redo.clear()
        }
        body = v
    }

    fun note() = Note(id, title.trim(), body.text, color, System.currentTimeMillis(), pinned, folderId)
    fun blank() = title.isBlank() && body.text.isBlank()
    fun changed() = title.trim() != (start?.title ?: "") || body.text != (start?.body ?: "") ||
        color != (start?.color ?: 0) || pinned != (start?.pinned ?: false) ||
        folderId != (start?.folderId ?: 0L)
    fun dropFromDisk() = store.deleteNote(id)

    fun close() {
        if (blank()) {
            if (start == null) dropFromDisk()
            onCancel()
        } else if (changed()) onSave(note()) else onCancel()
    }
    BackHandler { close() }

    // auto save while typing
    LaunchedEffect(title, body.text, color, pinned, folderId) {
        delay(700)
        if (!blank() && changed()) store.upsert(note())
    }

    // reads the note's links and the titles of the notes at their other end. Titles only:
    // a picker never needs a body, and a body of a large note is not free.
    fun loadLinks() {
        linksScope.launch {
            val pair = withContext(Dispatchers.IO) {
                store.awaitWrites()
                val ids = store.linksFor(id)
                ids to store.titles(ids)
            }
            linked = pair.first
            linkedTitles = pair.second
        }
    }
    LaunchedEffect(id) { loadLinks() }

    // a link works both ways, and it is stored once, so the other note needs no write of
    // its own. The note is saved first, so a link is never made to a note that is not
    // on disk yet.
    fun addLinkTo(other: Long) {
        if (other == id || linked.contains(other)) return
        linked = linked + other
        linksScope.launch {
            withContext(Dispatchers.IO) {
                if (!blank()) store.upsert(note())
                store.addLink(id, other)
            }
            loadLinks()
            LinkRev.bump()
        }
    }

    fun dropLinkTo(other: Long) {
        linked = linked - other
        linksScope.launch {
            withContext(Dispatchers.IO) { store.removeLink(id, other) }
            loadLinks()
            LinkRev.bump()
        }
    }

    val ink = LocalInk.current
    val blue = ink.accent
    val surface = ink.surface
    val chosen = ink.surfaceAlt
    val tint = if (color in 1..6) {
        ink.palette[color - 1].copy(alpha = if (ink.dark) 0.6f else 0.7f)
    } else Color.Transparent
    val pill = RoundedCornerShape(31.dp)
    val at = lineStart(body.text, body.selection.start)
    val mark = prefixAt(body.text, at)

    Box(
        Modifier.fillMaxSize().background(bg)
            .background(Brush.verticalGradient(listOf(tint, Color.Transparent), endY = 1000f))
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Btn("Back", I_BACK, fg, surface) { close() }
                Spacer(Modifier.weight(1f))
                Btn("Undo", I_UNDO, if (undo.isEmpty()) muted else fg) {
                    if (undo.isNotEmpty()) { redo.add(body); body = undo.removeAt(undo.lastIndex); lastMark = 0 }
                }
                Btn("Redo", I_REDO, if (redo.isEmpty()) muted else fg) {
                    if (redo.isNotEmpty()) { undo.add(body); body = redo.removeAt(redo.lastIndex); lastMark = 0 }
                }
                Btn("Pin", I_PIN, if (pinned) blue else fg) { pinned = !pinned }
                Box {
                    Btn("More", I_MORE, fg, width = 4f) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Delete note", color = LocalInk.current.danger) },
                            onClick = {
                                menu = false
                                if (start != null) onDelete(start) else { dropFromDisk(); onCancel() }
                            }
                        )
                    }
                }
            }

            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 20.dp)) {
                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    textStyle = TextStyle(color = fg, fontSize = 28.sp, fontWeight = FontWeight.Bold),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    cursorBrush = SolidColor(blue),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { field ->
                        if (title.isEmpty()) Text("Title", color = muted, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        field()
                    }
                )
                val folder = folders.firstOrNull { it.id == folderId }
                val linkNote = when (linked.size) {
                    0 -> ""
                    1 -> "  \u00b7  1 link"
                    else -> "  \u00b7  ${linked.size} links"
                }
                Text(
                    "${folder?.name ?: "No folder"}  ·  ${body.text.split(Regex("\\s+")).count { w -> w.any { it.isLetterOrDigit() } }} words" + linkNote,
                    color = muted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
                BasicTextField(
                    value = body,
                    onValueChange = { change(smart(body, it)) },
                    textStyle = TextStyle(color = fg, fontSize = 17.sp, lineHeight = 28.sp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    visualTransformation = listStyle(muted, blue),
                    cursorBrush = SolidColor(blue),
                    modifier = Modifier.fillMaxSize(),
                    decorationBox = { field ->
                        if (body.text.isEmpty()) Text("Start writing...", color = muted, fontSize = 17.sp)
                        field()
                    }
                )
            }

            if (palette) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp).background(surface, pill).padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    for (i in 0..6) Dot(i, color, muted, dark) { color = i }
                }
            }

            Row(
                Modifier.fillMaxWidth().background(surface, pill).padding(horizontal = 4.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                val isTodo = mark == TODO || mark == DONE
                Btn("Checklist", I_CHECK, if (isTodo) blue else fg, if (isTodo) chosen else Color.Transparent) {
                    change(setList(body, TODO), true)
                }
                Btn("Bullet list", I_BULLET, if (mark == BULLET) blue else fg, if (mark == BULLET) chosen else Color.Transparent) {
                    change(setList(body, BULLET), true)
                }
                val isNum = mark.endsWith(". ")
                Btn("Number list", I_NUMBER, if (isNum) blue else fg, if (isNum) chosen else Color.Transparent, width = 2f) {
                    change(setList(body, "1. "), true)
                }
                Btn("Note colour", I_DROP, if (palette) blue else fg, fill = true) { palette = !palette }
                Box {
                    Btn("Move to folder", I_FOLDER, fg, fill = true) { folderMenu = true }
                    DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                        DropdownMenuItem(text = { Text("No folder") }, onClick = { folderId = 0L; folderMenu = false })
                        for (f in folders) {
                            DropdownMenuItem(
                                text = { Text(f.emoji + "  " + f.name) },
                                onClick = { folderId = f.id; folderMenu = false }
                            )
                        }
                    }
                }
                Btn("Link note", I_LINK, if (linked.isEmpty()) fg else blue, if (linked.isEmpty()) Color.Transparent else chosen) {
                    linksOpen = true
                }
                Btn("Share", I_SHARE, fg, width = 2.6f) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, (title + "\n\n" + body.text).trim())
                    context.startActivity(Intent.createChooser(send, "Share note"))
                }
            }
        }

        // the picker covers the note, so a tap on it can never land on the note behind
        if (linksOpen) {
            BackHandler { linksOpen = false }
            LinkSheet(
                me = id,
                linked = linked,
                titles = linkedTitles,
                onAdd = { other -> addLinkTo(other) },
                onRemove = { other -> dropLinkTo(other) },
                onClose = { linksOpen = false }
            )
        }
    }
}

// ============================ link picker ============================
// Every note, by title, with a search box: a whole collection is far too many to scroll,
// so the box starts on everything and narrows as he types. The notes already linked are
// listed above the search, each with its Remove, so a link can be taken back the same
// place it was made. All of it is drawn from the theme, so it reads in all three looks.

@Composable
private fun LinkRow(title: String, remove: Boolean, onClick: () -> Unit) {
    val ink = LocalInk.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ink.surface)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            color = ink.fg,
            fontSize = 15.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(10.dp))
        Text(if (remove) "Remove" else "Link", color = ink.accent, fontSize = 13.sp)
    }
}

@Composable
private fun LinkSheet(
    me: Long,
    linked: Set<Long>,
    titles: Map<Long, String>,
    onAdd: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onClose: () -> Unit
) {
    val ink = LocalInk.current
    val context = LocalContext.current
    val store = remember { Store(context) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }

    // a title search runs while he types, a little after the last letter, and off the
    // main thread: the search itself is one indexed read of titles, never of bodies
    LaunchedEffect(query, linked) {
        if (query.isNotEmpty()) delay(140)
        val found = withContext(Dispatchers.IO) { store.searchTitles(query, 60) }
        results = found.filter { it.first != me && !linked.contains(it.first) }
        searched = true
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(ink.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Btn("Back", I_BACK, ink.fg, ink.surface) { onClose() }
            Spacer(Modifier.width(6.dp))
            Text("Link notes", color = ink.fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(ink.surface)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = ink.fg, fontSize = 15.sp),
                cursorBrush = SolidColor(ink.accent),
                modifier = Modifier.weight(1f),
                decorationBox = { field ->
                    if (query.isEmpty()) Text("Search note titles", color = ink.muted, fontSize = 15.sp)
                    field()
                }
            )
        }
        Spacer(Modifier.height(14.dp))
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            if (linked.isNotEmpty()) {
                Text("Linked to this note", color = ink.muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                for (other in linked) {
                    LinkRow(titles[other] ?: "Note", true) { onRemove(other) }
                }
                Spacer(Modifier.height(14.dp))
            }
            Text(
                if (query.isBlank()) "All notes" else "Matches",
                color = ink.muted,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(6.dp))
            if (results.isEmpty() && searched) {
                Text(
                    if (query.isBlank()) "No other note to link to yet" else "No note with that title",
                    color = ink.muted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 10.dp)
                )
            }
            for ((other, name) in results) {
                LinkRow(name.ifBlank { "Untitled" }, false) { onAdd(other) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "A link works both ways: the other note shows this one too, and both are drawn in the graph.",
            color = ink.muted,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }
}
