package inkless.pilot
// HOME V4: one page at a time

import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private var navHidden by mutableStateOf(false)
private var introDone = false
private val SORTS = listOf("Last edited", "Date created", "Title A to Z", "Colour")
// the height of the "Folders" heading above the tiles: the row window is worked out
// from where the block sits in the list, so this has to be a known height
private val TITLE_H = 40.dp
private val VIEWS = listOf("Grid view", "Title view", "Preview view")

private const val I_SEARCH = "M10.500 4a6.500 6.500 0 1 1 0 13a6.500 6.500 0 0 1 0-13zM15.500 15.500L20 20"
private const val I_SORT = "M8 19V5M4.500 8.500L8 5l3.500 3.500M16 5v14M12.500 15.500L16 19l3.500-3.500"
private const val I_PLUS = "M12 5v14M5 12h14"
private val I_VIEWS = listOf(
    "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z",
    "M9 6h11M9 12h11M9 18h11M4 6h0.010M4 12h0.010M4 18h0.010",
    "M4 4h16v6H4zM4 14h16v6H4z"
)

@Composable
private fun Line(d: String, tint: Color, size: Int = 20, width: Float = 2f) {
    val path = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(Modifier.size(size.dp)) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            drawPath(path, tint, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@OptIn(ExperimentalTextApi::class)
@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, fg: Color, muted: Color, surface: Color) {
    val accent = LocalInk.current.accent
    val intro = remember { Animatable(if (introDone) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!introDone) delay(350) // let the app finish opening first
        intro.animateTo(1f, tween(1300, easing = LinearEasing))
        introDone = true
    }
    val hint = "Search Inkless"
    val measurer = rememberTextMeasurer()
    val layout = remember(muted) {
        measurer.measure(AnnotatedString(hint), TextStyle(color = muted, fontSize = 16.sp))
    }
    // where each character sits, worked out once: asking for it on every frame of
    // the intro was doing this lookup again for every letter
    val boxes = remember(layout) { List(hint.length) { layout.getBoundingBox(it) } }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(surface)
            .drawWithContent {
                drawContent()
                val p = intro.value
                if (p > 0.4f && p < 1f) {
                    val w = 80.dp.toPx()
                    val x = -w + (size.width + w) * (p - 0.4f) / 0.6f
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, accent.copy(alpha = 0.22f), Color.Transparent),
                            startX = x, endX = x + w
                        )
                    )
                }
            }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Line(I_SEARCH, muted, 19, 2.2f)
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = TextStyle(color = fg, fontSize = 16.sp),
            cursorBrush = SolidColor(accent),
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                if (query.isEmpty()) {
                    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                        val top = (size.height - layout.size.height) / 2f
                        val p = intro.value
                        if (p >= 1f) {
                            drawText(layout, topLeft = Offset(0f, top))
                        } else {
                            for (i in hint.indices) {
                                val t = ((p - i * 0.035f) / 0.3f).coerceIn(0f, 1f)
                                if (t > 0f) {
                                    val e = FastOutSlowInEasing.transform(t)
                                    val box = boxes[i]
                                    clipRect(left = box.left, right = box.right) {
                                        drawText(layout, topLeft = Offset(0f, top + (1f - e) * 10.dp.toPx()), alpha = e)
                                    }
                                }
                            }
                        }
                    }
                }
                field()
            }
        )
    }
}

@Composable
private fun FolderHeading(fg: Color, onNewFolder: () -> Unit) {
    Row(Modifier.height(TITLE_H), verticalAlignment = Alignment.CenterVertically) {
        Text("Folders", color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(40.dp).clip(CircleShape).semantics { contentDescription = "New folder" }
                .clickable { onNewFolder() },
            contentAlignment = Alignment.Center
        ) { PlusIcon(fg, 15.dp) }
    }
}

@Composable
private fun FolderRow(
    row: List<Folder>,
    counts: Map<Long, Int>,
    chosen: Long,
    dark: Boolean,
    fg: Color,
    muted: Color,
    side: Dp,
    onPick: (Long) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (f in row) {
            Box(Modifier.weight(1f).graphicsLayer { alpha = if (chosen == 0L || chosen == f.id) 1f else 0.4f }) {
                FolderTile(f, counts[f.id] ?: 0, dark, fg, muted, side) {
                    onPick(if (chosen == f.id) 0L else f.id)
                }
            }
        }
        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun ShowMoreButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onClick() }.padding(8.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = LocalInk.current.accent, fontSize = 13.sp) }
}

// the folded folders block: the heading, the two and a bit rows it is tall, the fade
// over the last one, and Show more. Only the rows it can show are built: with forty
// folders this used to build all ten rows every time it came back on screen.
@Composable
private fun FoldersBlock(
    folders: List<Folder>,
    counts: Map<Long, Int>,
    chosen: Long,
    dark: Boolean,
    fg: Color,
    muted: Color,
    width: Dp,
    onPick: (Long) -> Unit,
    onNewFolder: () -> Unit,
    onShowMore: () -> Unit
) {
    val more = folders.size > 8
    val side = ((width - 30.dp) / 4).coerceAtLeast(1.dp)
    val rowH = side + 44.dp
    val rows = folders.chunked(4).take(3)
    Column(Modifier.fillMaxWidth()) {
        FolderHeading(fg, onNewFolder)
        Box(
            if (!more) Modifier.fillMaxWidth() else Modifier
                .fillMaxWidth()
                .height(rowH * 2.45f + 10.dp)
                .clip(RectangleShape)
                .graphicsLayer { alpha = 0.99f }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.Black, Color.Transparent),
                            startY = size.height - 64.dp.toPx(), endY = size.height
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            Column(
                Modifier.wrapContentHeight(Alignment.Top, unbounded = true),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (row in rows) FolderRow(row, counts, chosen, dark, fg, muted, side, onPick)
            }
        }
        if (more) ShowMoreButton("Show more", onShowMore)
    }
}

@Composable
private fun IconMenu(label: String, icon: String, items: List<String>, selected: Int, surface: Color, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(surface)
                .semantics { contentDescription = label }
                .clickable { open = true },
            contentAlignment = Alignment.Center
        ) { Line(icon, LocalInk.current.accent, 19) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEachIndexed { i, name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    trailingIcon = { if (i == selected) Text("✓", color = LocalInk.current.accent) },
                    onClick = { onPick(i); open = false }
                )
            }
        }
    }
}

@Composable
private fun NoteTile(c: Card, view: Int, dark: Boolean, fg: Color, onOpen: () -> Unit) {
    val ink = LocalInk.current
    val bg = if (c.note.color in 1..6) ink.palette[c.note.color - 1] else ink.card
    val box = if (view == 0) Modifier.aspectRatio(1f) else Modifier
    Column(
        Modifier.fillMaxWidth().then(box).clip(RoundedCornerShape(22.dp)).background(bg)
            .clickable { onOpen() }
            .padding(if (view == 0) 12.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            c.title, color = fg, fontWeight = FontWeight.SemiBold,
            fontSize = if (view == 0) 13.sp else 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (view != 1 && c.preview.isNotBlank()) {
            Text(
                c.preview, color = fg.copy(alpha = 0.8f), fontSize = if (view == 0) 11.sp else 13.sp,
                lineHeight = if (view == 0) 15.sp else 19.sp,
                maxLines = if (view == 0) 4 else 3, overflow = TextOverflow.Ellipsis
            )
        }
        if (view != 0) Text(c.date, color = fg.copy(alpha = 0.6f), fontSize = 11.sp)
    }
}

@Composable
internal fun HomeV2(
    notes: List<Card>,
    state: LazyGridState,
    total: Int,
    folders: List<Folder>,
    counts: Map<Long, Int>,
    query: String,
    onQuery: (String) -> Unit,
    sort: Int,
    onSort: (Int) -> Unit,
    chosen: Long,
    onChosen: (Long) -> Unit,
    loadingMore: Boolean,
    dark: Boolean,
    fg: Color,
    muted: Color,
    onLoadMore: () -> Unit,
    onNewFolder: () -> Unit,
    onOpen: (Note) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("inkless_ui", Context.MODE_PRIVATE) }
    var view by remember { mutableStateOf(prefs.getInt("view", 0)) }
    val surface = LocalInk.current.surface
    // the folders block: folded it is one item, open it is one item per row. Whether it
    // was left open is remembered, so the home page comes back the way it was left
    var foldersOpen by remember { mutableStateOf(prefs.getBoolean("folders_open", false)) }
    fun setFoldersOpen(open: Boolean) {
        foldersOpen = open
        prefs.edit().putBoolean("folders_open", open).apply()
    }
    val folderRows = folders.chunked(4)

    val scroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y < -6f) navHidden = true
                if (consumed.y > 6f) navHidden = false
                return Offset.Zero
            }
        }
    }

    // the next page is asked for only when the end of the loaded notes comes into view
    val grid = state
    val atEnd by remember {
        derivedStateOf {
            val info = grid.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(atEnd, notes.size, total) {
        if (atEnd) onLoadMore()
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            "Home", color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 14.dp)
        )
        SearchBar(query, onQuery, fg, muted, surface)
        // the width is measured here once, not inside the list: the folder block needs it
        // to work out its own height before it is composed
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val folderWidth = (maxWidth - 32.dp).coerceAtLeast(0.dp)
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Fixed(if (view == 0) 3 else 1),
                modifier = Modifier.fillMaxSize().nestedScroll(scroll),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 130.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Folded, the folders are one item: the heading, two and a bit rows,
                // the fade and Show more, which is what the collapsed screen shows.
                // Open, every row is its own item, so the list recycles them exactly
                // like note cards instead of keeping one ten-row-tall block that has
                // to be measured and drawn whole on every frame of a swipe.
                val folderSide = ((folderWidth - 30.dp) / 4).coerceAtLeast(1.dp)
                if (!foldersOpen) {
                    item(key = "folders", contentType = "folders", span = { GridItemSpan(maxLineSpan) }) {
                        FoldersBlock(
                            folders, counts, chosen, dark, fg, muted, folderWidth,
                            { onChosen(it) }, onNewFolder
                        ) { setFoldersOpen(true) }
                    }
                } else {
                    item(key = "folders0", contentType = "folderRow", span = { GridItemSpan(maxLineSpan) }) {
                        // the heading and the first row share one item so the gap
                        // between them stays the nothing it is today
                        Column(Modifier.fillMaxWidth()) {
                            FolderHeading(fg, onNewFolder)
                            folderRows.firstOrNull()?.let {
                                FolderRow(it, counts, chosen, dark, fg, muted, folderSide) { f -> onChosen(f) }
                            }
                        }
                    }
                    itemsIndexed(
                        items = folderRows.drop(1),
                        key = { i, _ -> "frow${i + 1}" },
                        contentType = { _, _ -> "folderRow" },
                        span = { _, _ -> GridItemSpan(maxLineSpan) }
                    ) { _, row ->
                        // the list puts 8dp between items and the rows sat 10dp
                        // apart, so 2dp here makes the same 10dp again
                        Box(Modifier.padding(top = 2.dp)) {
                            FolderRow(row, counts, chosen, dark, fg, muted, folderSide) { f -> onChosen(f) }
                        }
                    }
                    item(key = "foldersLess", contentType = "folderRow", span = { GridItemSpan(maxLineSpan) }) {
                        ShowMoreButton("Show less") { setFoldersOpen(false) }
                    }
                }
                item(key = "notesbar", contentType = "notesbar", span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Notes", color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconMenu("Sort notes", I_SORT, SORTS, sort, surface) { onSort(it) }
                        IconMenu("Change view", I_VIEWS[view], VIEWS, view, surface) {
                            view = it; prefs.edit().putInt("view", it).apply()
                        }
                    }
                }
                if (notes.isEmpty()) {
                    item(key = "empty", contentType = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        Text("No notes here. Tap + to write one.", color = muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 24.dp))
                    }
                }
                items(notes, key = { it.note.id }, contentType = { "note" }) { c -> NoteTile(c, view, dark, fg) { onOpen(c.note) } }
                if (loadingMore) {
                    item(key = "loading", contentType = "loading", span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = LocalInk.current.accent, strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BottomChrome(tab: Int, onTab: (Int) -> Unit, dark: Boolean, onAdd: () -> Unit) {
    LaunchedEffect(tab) { navHidden = false }
    // the value is read only while placing and drawing, so nothing recomposes each frame
    val p = animateFloatAsState(
        if (navHidden && tab == 0) 1f else 0f,
        spring(dampingRatio = 0.85f, stiffness = 320f)
    )

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.graphicsLayer {
                val v = p.value.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(0.9f, 0.34f)
                scaleX = 1f - v
                scaleY = 1f - v
                alpha = 1f - v
            }
        ) { LiquidNavBar(tab, onTab, dark) }

        if (tab == 0) {
            val shape = RoundedCornerShape(19.dp)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 29.dp)
                    .offset { IntOffset(0, -(79.dp.toPx() * (1f - p.value)).roundToInt()) }
                    .size(58.dp)
                    .shadow(4.dp, shape)
                    .clip(shape)
                    .background(LocalInk.current.fab)
                    .semantics { contentDescription = "New note" }
                    .clickable { onAdd() },
                contentAlignment = Alignment.Center
            ) { Line(I_PLUS, LocalInk.current.ring, 26) }
        }
    }
}
