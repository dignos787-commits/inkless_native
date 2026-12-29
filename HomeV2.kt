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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private var navHidden by mutableStateOf(false)
private var introDone = false
private val Blue = Color(0xFF0A84FF)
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
                            listOf(Color.Transparent, Blue.copy(alpha = 0.22f), Color.Transparent),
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
            cursorBrush = SolidColor(Blue),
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
private fun Folders(
    folders: List<Folder>,
    counts: Map<Long, Int>,
    chosen: Long,
    dark: Boolean,
    fg: Color,
    muted: Color,
    width: Dp,
    grid: LazyGridState,
    onPick: (Long) -> Unit,
    onNewFolder: () -> Unit
) {
    // saved, so scrolling this block out of view and back does not fold it up again
    var open by rememberSaveable { mutableStateOf(false) }
    val more = folders.size > 8
    // the width comes from the page, so every height below is known before this block
    // is measured: no subcomposition inside the list item, no second measure pass
    val side = ((width - 30.dp) / 4).coerceAtLeast(1.dp)
    val rowH = side + 44.dp
    val rows = folders.chunked(4)
    val full = rowH * rows.size + 10.dp * (rows.size - 1).coerceAtLeast(0)
    val height by animateDpAsState(
        if (open) full else rowH * 2.45f + 10.dp,
        spring(dampingRatio = 0.85f, stiffness = 260f)
    )

    // one row of tiles is the tile, its two text lines, and the gap under it. Measured
    // rather than assumed: the two lines carry the theme's line height, so this is the
    // distance the rows are really placed at.
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val base = LocalTextStyle.current
    val nameStyle = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold))
    val countStyle = base.merge(TextStyle(fontSize = 10.5.sp))
    val sidePx = with(density) { side.roundToPx() }
    val gapPx = with(density) { 7.dp.roundToPx() }
    val pitch = remember(sidePx, gapPx, nameStyle, countStyle) {
        with(density) { FolderArt.tileHeight(measurer, nameStyle, countStyle, sidePx, gapPx).toDp() + 10.dp }
    }

    // which rows are worth composing: the ones the screen can show. Collapsed that is
    // the two and a bit rows the block is tall; expanded, the part of the block inside
    // the list's viewport. Composing all of them was the stall: with forty folders the
    // row was building forty tiles, eighty text lines and forty node trees every time
    // it came back on screen, for the eight tiles actually in view.
    val pitchPx = with(density) { pitch.toPx() }
    val titlePx = with(density) { TITLE_H.toPx() }
    val window by remember(grid, open, rows.size, pitchPx, titlePx) {
        derivedStateOf {
            val last = rows.size - 1
            if (last < 0) {
                IntRange.EMPTY
            } else if (!open) {
                0..minOf(2, last)
            } else {
                val info = grid.layoutInfo
                val top = info.visibleItemsInfo.firstOrNull { it.key == "folders" }?.offset?.y ?: 0
                val from = (-top - titlePx) / pitchPx
                val to = (-top - titlePx + info.viewportSize.height) / pitchPx
                // one row of slack at each end: the pitch is measured from a sample
                // name, and a name in a taller script can make a row a few pixels
                // taller, which would otherwise leave a thin gap at the top edge
                val first = (floor(from).toInt() - 1).coerceIn(0, last)
                val end = (ceil(to).toInt() + 1).coerceIn(first, last)
                first..end
            }
        }
    }
    val topPad = if (window.isEmpty()) 0.dp else pitch * window.first

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.height(TITLE_H), verticalAlignment = Alignment.CenterVertically) {
            Text("Folders", color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(40.dp).clip(CircleShape).semantics { contentDescription = "New folder" }
                    .clickable { onNewFolder() },
                contentAlignment = Alignment.Center
            ) { PlusIcon(fg, 15.dp) }
        }
        Box(
            if (!more) Modifier.fillMaxWidth() else Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RectangleShape)
                .graphicsLayer { alpha = 0.99f }
                .drawWithContent {
                    drawContent()
                    if (!open) drawRect(
                        Brush.verticalGradient(
                            listOf(Color.Black, Color.Transparent),
                            startY = size.height - 64.dp.toPx(), endY = size.height
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            Column(
                Modifier
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .padding(top = topPad),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (i in window) {
                    val row = rows[i]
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
            }
        }
        if (more) {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { open = !open }.padding(8.dp),
                contentAlignment = Alignment.Center
            ) { Text(if (open) "Show less" else "Show more", color = Blue, fontSize = 13.sp) }
        }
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
        ) { Line(icon, Blue, 19) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEachIndexed { i, name ->
                DropdownMenuItem(
                    text = { Text(name) },
                    trailingIcon = { if (i == selected) Text("✓", color = Blue) },
                    onClick = { onPick(i); open = false }
                )
            }
        }
    }
}

@Composable
private fun NoteTile(c: Card, view: Int, dark: Boolean, fg: Color, onOpen: () -> Unit) {
    val bg = if (c.note.color in 1..6) {
        if (dark) PaletteDark[c.note.color - 1] else PaletteLight[c.note.color - 1]
    } else if (dark) Color(0xFF1C1D22) else Color.White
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
    val surface = if (dark) Color(0xFF1C1D22) else Color.White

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
                item(key = "folders", contentType = "folders", span = { GridItemSpan(maxLineSpan) }) {
                    Folders(folders, counts, chosen, dark, fg, muted, folderWidth, grid, { onChosen(it) }, onNewFolder)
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
                            CircularProgressIndicator(Modifier.size(22.dp), color = Blue, strokeWidth = 2.dp)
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
                    .background(Color(0xFF2F7CF0))
                    .semantics { contentDescription = "New note" }
                    .clickable { onAdd() },
                contentAlignment = Alignment.Center
            ) { Line(I_PLUS, Color.White, 26) }
        }
    }
}
