package inkless.pilot
// GRAPH V3: the graph screen Sabir picked, wired to the app's notes.
//
// The layout, the 700-item limit, the "+ N notes" group nodes and the drill-in stack,
// the Folders/Notes/Both and Dots/Map switches, My colours/Obsidian, Fit, the gentle
// sway and the label threshold are the reference design's, unchanged. What is new here:
//
//  - it reads the app's notes and folders instead of a hardcoded sample list,
//  - the page's colours are passed in, so it draws on the light theme too,
//  - a tap on a note opens that note in the app's editor by id,
//  - the sway only runs while the graph tab is the one on screen (see `active`),
//  - the label measurer keeps a bigger cache, because the design measures a label per
//    visible node per frame and the default cache holds eight,
//  - every folder in the app gets its own ring, even one with no notes at all, and the
//    notes that belong to no folder get a ring of their own under "No folder",
//  - the notes are ordered newest first, so the first page holds the newest notes and
//    folders and the older ones fold into the "+ N notes" nodes; a drilled-in group is
//    ordered and folded by exactly the same rule.

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip

// one dot: the note's id and title, the name of the folder it sits in, and the note's
// own colour when it has one. The app keeps a folder as an id and a colour as an
// index; GraphTab below turns both into these.
data class GraphNoteView(
    val id: Long,
    val title: String,
    val folder: String,
    // the folder's own id, so two folders that happen to share a name stay two rings and
    // a note with no folder is never mixed into one. 0 means no folder.
    val folderId: Long = 0L,
    // when the note was made (the app's note id is the millis it was created) and when it
    // was last saved. The graph orders by created, newest first.
    val created: Long = 0L,
    val updated: Long = 0L,
    // true when this note is an end of at least one note to note link. The graph draws
    // every such note whatever the budget, so both ends of a line are always on screen.
    val linked: Boolean = false,
    val color: Color? = null
)

private const val NO_FOLDER = "No folder"

// the design's own limit: at most this many items on screen, the rest folded into
// groups of equal size
private const val LIMIT = 700
private const val MAX_GROUPS = 100
// how many linked notes may be drawn on top of the budget. Links are made by hand, so
// this is a guard against a collection where every note is linked, not a limit he will
// ever reach; past it the picture says what it is drawing.
private const val PROMOTE_MAX = 700


// the three switches are remembered in the app's own UI preferences, the same file the
// sort order is kept in
private const val UI_PREFS = "inkless_ui"
// where the Folders page keeps which folder sits inside which, one entry per subfolder
private const val TREE_PREFS = "inkless_tree"
private const val KEY_SHOW = "graph_show"
private const val KEY_MAP = "graph_map"
private const val KEY_SAVED = "graph_saved"
// the one colour the quiet look paints every dot in, kept as an ARGB int, 0 for the default
private const val KEY_MONO = "graph_mono"

private class Item(
    val label: String,
    val note: GraphNoteView? = null,
    val group: Pair<Int, Int>? = null
)

// One ring: a folder's square and the notes that sit around it. Every folder in the app
// gets one, even a folder with no notes, and the notes that belong to no folder get one
// of their own. `key` is the folder's id, which is the millis it was made, or one of the
// two markers below.
private class Cluster(val key: Long, val name: String, val items: List<Item>)

// the ring of notes that belong to no folder, and the ring of "+ N notes" groups. Two
// keys no folder can have, because a folder's id is the millis it was made.
private const val UNFILED = Long.MIN_VALUE
private const val GROUPS = Long.MIN_VALUE + 1

private class Node(
    var x: Float,
    var y: Float,
    val label: String,
    val color: Color,
    val isFolder: Boolean,
    val item: Item? = null
)

// `links` are the folder spokes, `noteLinks` the note to note lines
private class Graph(
    val nodes: List<Node>,
    val links: List<Pair<Node, Node>>,
    val noteLinks: List<Pair<Node, Node>> = emptyList()
)

/**
 * A one-finger drag pans the picture only when the picture is bigger than the page in
 * the direction the finger is going. At fit zoom it is not: everything is on screen,
 * there is nothing to drag to, and the drag belongs to the pager behind the page.
 * Slack is the dot radius and the sway, so a picture that exactly fits does not flip
 * between the two while it sways.
 */
private fun pansBy(graph: Graph, zoom: Float, view: IntSize, drag: Offset, slack: Float): Boolean {
    if (view.width <= 0 || view.height <= 0 || graph.nodes.isEmpty()) return false
    var minX = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxY = -Float.MAX_VALUE
    for (n in graph.nodes) {
        if (n.x < minX) minX = n.x
        if (n.x > maxX) maxX = n.x
        if (n.y < minY) minY = n.y
        if (n.y > maxY) maxY = n.y
    }
    val wide = (maxX - minX) * zoom > view.width + slack
    val high = (maxY - minY) * zoom > view.height + slack
    return if (abs(drag.x) >= abs(drag.y)) wide else high
}

/**
 * At most 700 items: some notes, and the rest in equal groups.
 *
 * The notes arrive newest first, so the ones that stay on screen are the newest of this
 * page and the older ones fold into "+ N notes" nodes. Every folder in the app gets a
 * ring even when it holds no note of this page, the notes that belong to no folder get a
 * ring of their own, and the groups come last. Drilling into a group runs this again on
 * that slice, so a group follows the same rule.
 */
private fun clustersFor(
    notes: List<GraphNoteView>,
    from: Int,
    to: Int,
    folders: List<Folder>
): List<Cluster> {
    // a folder's id is the millis it was made, so the biggest id is the newest folder
    val heads = LinkedHashMap<Long, String>(folders.size * 2)
    for (f in folders.sortedByDescending { it.id }) {
        val name = f.name.ifBlank { NO_FOLDER }
        if (!heads.containsKey(f.id)) heads[f.id] = name
    }
    val found = HashMap<Long, MutableList<Item>>()
    val n = to - from
    val groups = if (n <= LIMIT) 0 else min(MAX_GROUPS, ceil((n - LIMIT + MAX_GROUPS) / LIMIT.toDouble()).toInt())
    val shown = if (groups == 0) n else LIMIT - groups
    for (i in from until from + shown) {
        val note = notes[i]
        // a note whose folder is no longer in the list is unfiled, the same as one that
        // never had a folder
        val key = if (note.folderId == 0L || !heads.containsKey(note.folderId)) UNFILED else note.folderId
        found.getOrPut(key) { ArrayList() }.add(Item(note.title, note))
    }
    // A note that has a link is drawn even when it is old enough to have folded into a
    // "+ N notes" node: the two ends of a link have to be on screen together or the line
    // between them joins nothing. A promoted note goes into its own folder's ring, the
    // same ring it would sit in anyway, and it keeps its place in its group's count.
    if (groups > 0) {
        var extra = 0
        var i = from + shown
        while (i < to && extra < PROMOTE_MAX) {
            val note = notes[i]
            if (note.linked) {
                val key = if (note.folderId == 0L || !heads.containsKey(note.folderId)) UNFILED else note.folderId
                found.getOrPut(key) { ArrayList() }.add(Item(note.title, note))
                extra++
            }
            i++
        }
    }
    if (groups > 0) {
        val rest = n - shown
        val list = found.getOrPut(GROUPS) { ArrayList() }
        for (j in 0 until groups) {
            val a = from + shown + (rest.toLong() * j / groups).toInt()
            val b = from + shown + (rest.toLong() * (j + 1) / groups).toInt()
            list.add(Item("+ ${b - a} notes", group = a to b))
        }
    }
    val out = ArrayList<Cluster>(heads.size + 2)
    for ((key, name) in heads) out.add(Cluster(key, name, found[key] ?: emptyList()))
    found[UNFILED]?.let { out.add(Cluster(UNFILED, NO_FOLDER, it)) }
    found[GROUPS]?.let { out.add(Cluster(GROUPS, "More notes", it)) }
    return out
}

private fun folderColorOf(folder: String, known: Map<String, Color>): Color {
    known[folder]?.let { return it }
    val n = FolderLight.size
    return FolderLight[((folder.hashCode() % n) + n) % n]
}

/**
 * Settles the picture the way a force layout does: every point pushes the points around
 * it away, every line pulls its two ends to its own length, and the whole thing is let
 * go for a few hundred rounds. Related things end up near each other, so the lines stay
 * short and nothing crosses the page, which is what makes a graph read as calm instead
 * of a web. It runs on the finished positions, so the picture never jumps about from
 * nothing: it starts from the spiral and relaxes from there.
 *
 * The cost is bounded: the push is only between points close enough to matter, found
 * through a grid, so a round is linear in the number of points rather than quadratic.
 */
private fun settle(nodes: List<Node>, links: List<Pair<Node, Node>>, noteLinks: List<Pair<Node, Node>>) {
    val n = nodes.size
    if (n < 4) return
    val index = HashMap<Node, Int>(n * 2)
    for (i in 0 until n) index[nodes[i]] = i
    // a folder's own square, a note, and a "+ N notes" group are all different sizes, and
    // two points that belong to different folders are pushed further apart than two in
    // the same one, so a folder reads as one island and not as a smear into its neighbour
    val radius = FloatArray(n)
    val group = IntArray(n)
    val groups = HashMap<String, Int>(64)
    for (i in 0 until n) {
        val node = nodes[i]
        radius[i] = if (node.isFolder) 8f else if (node.item?.group != null) 6.5f else 4.5f
        val key = if (node.isFolder) node.label else node.item?.note?.folder ?: node.label
        val known = groups[key]
        group[i] = known ?: groups.size.also { groups[key] = it }
    }
    val cap = links.size + noteLinks.size
    val ea = IntArray(cap)
    val eb = IntArray(cap)
    val er = FloatArray(cap)
    val ek = FloatArray(cap)
    var m = 0
    fun join(a: Node, b: Node) {
        if (m >= cap) return
        val ia = index[a] ?: return
        val ib = index[b] ?: return
        if (ia == ib) return
        // a spoke holds a note to its folder tightly, a folder holds its subfolder at a
        // distance, and a note link pulls two notes together without fusing them
        if (a.isFolder && b.isFolder) { er[m] = 150f; ek[m] = 0.03f }
        else if (a.isFolder != b.isFolder) { er[m] = 32f; ek[m] = 0.12f }
        else { er[m] = 72f; ek[m] = 0.07f }
        ea[m] = ia; eb[m] = ib; m++
    }
    for ((a, b) in links) join(a, b)
    for ((a, b) in noteLinks) join(a, b)
    val dx = FloatArray(n)
    val dy = FloatArray(n)
    val next = IntArray(n)
    var heads = IntArray(0)
    val cell = 48f
    val rounds = 300
    for (round in 0 until rounds) {
        java.util.Arrays.fill(dx, 0f)
        java.util.Arrays.fill(dy, 0f)
        for (e in 0 until m) {
            val i = ea[e]
            val j = eb[e]
            var vx = nodes[j].x - nodes[i].x
            var vy = nodes[j].y - nodes[i].y
            var d = kotlin.math.sqrt(vx * vx + vy * vy)
            if (d < 0.01f) { vx = 0.01f; vy = 0f; d = 0.01f }
            val f = (d - er[e]) * ek[e] * 0.5f
            val ux = vx / d
            val uy = vy / d
            dx[i] += ux * f; dy[i] += uy * f
            dx[j] -= ux * f; dy[j] -= uy * f
        }
        // push apart, but only between points that share a cell or sit in the cell next
        // to it: two points far enough apart not to touch never need to be measured
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (i in 0 until n) {
            val p = nodes[i]
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        val cols = (((maxX - minX) / cell).toInt() + 3).coerceIn(1, 400)
        val rows = (((maxY - minY) / cell).toInt() + 3).coerceIn(1, 400)
        if (heads.size != cols * rows) heads = IntArray(cols * rows)
        java.util.Arrays.fill(heads, -1)
        for (i in 0 until n) {
            val cx = ((nodes[i].x - minX) / cell).toInt().coerceIn(0, cols - 1)
            val cy = ((nodes[i].y - minY) / cell).toInt().coerceIn(0, rows - 1)
            val c = cy * cols + cx
            next[i] = heads[c]
            heads[c] = i
        }
        for (i in 0 until n) {
            val node = nodes[i]
            val cx = ((node.x - minX) / cell).toInt().coerceIn(0, cols - 1)
            val cy = ((node.y - minY) / cell).toInt().coerceIn(0, rows - 1)
            for (gx in cx - 1..cx + 1) {
                if (gx < 0 || gx >= cols) continue
                for (gy in cy - 1..cy + 1) {
                    if (gy < 0 || gy >= rows) continue
                    var j = heads[gy * cols + gx]
                    while (j >= 0) {
                        if (j > i) {
                            val other = nodes[j]
                            var vx = other.x - node.x
                            var vy = other.y - node.y
                            var d = kotlin.math.sqrt(vx * vx + vy * vy)
                            val reach = radius[i] + radius[j] + if (group[i] == group[j]) 24f else 48f
                            if (d < reach) {
                                if (d < 0.01f) { vx = 0.01f; vy = 0f; d = 0.01f }
                                val f = (reach - d) * 0.62f
                                val ux = vx / d
                                val uy = vy / d
                                dx[i] -= ux * f; dy[i] -= uy * f
                                dx[j] += ux * f; dy[j] += uy * f
                            }
                        }
                        j = next[j]
                    }
                }
            }
        }
        // a step that shrinks as it settles, so the last rounds tidy rather than shove
        val step = max(2f, 9f * (1f - round.toFloat() / rounds))
        for (i in 0 until n) {
            val len = kotlin.math.sqrt(dx[i] * dx[i] + dy[i] * dy[i])
            if (len < 0.0001f) continue
            val s = min(len, step) / len
            nodes[i].x += dx[i] * s
            nodes[i].y += dy[i] * s
        }
    }
    var mx = 0f
    var my = 0f
    for (node in nodes) { mx += node.x; my += node.y }
    mx /= n
    my /= n
    for (node in nodes) { node.x -= mx; node.y -= my }
}

private fun buildGraph(
    clusters: List<Cluster>, map: Boolean, show: String, saved: Boolean,
    folderColors: Map<String, Color>, tall: Float,
    headGrey: Color, noteGrey: Color,
    noteLinksIn: List<Pair<Long, Long>>,
    parents: Map<Long, Long>
): Graph {
    val nodes = ArrayList<Node>()
    val links = ArrayList<Pair<Node, Node>>()
    val placed = ArrayList<Triple<Float, Float, Float>>()
    // a note's id to the dot drawn for it, so a link can find both of its ends
    val byId = HashMap<Long, Node>()
    // each folder's own square, so a subfolder can be joined to the folder it sits in
    val headOf = HashMap<Long, Node>()
    var mapY = 0f
    for (cluster in clusters) {
        val folder = cluster.name
        val list = cluster.items
        val base = folderColorOf(folder, folderColors)
        val folderColor = if (saved) base else headGrey
        fun noteColor(i: Item) = if (saved) i.note?.color ?: base else noteGrey
        val rows = if (show == "Folders") list.filter { it.group != null } else list
        var x = 0f
        var y = 0f
        val height = max(1, rows.size) * 22f
        if (map) {
            y = mapY + height / 2
        } else {
            val radius = 17f * sqrt(rows.size.toFloat()) + 30f
            var t = 0f
            while (placed.any { hypot(it.first - x, it.second - y) < it.third + radius }) {
                t += 0.25f
                x = 7f * t * cos(t)
                y = 7f * t * sin(t) * tall
            }
            placed.add(Triple(x, y, radius))
        }
        val head = if (show != "Notes") Node(x, y, folder, folderColor, true).also { nodes.add(it) } else null
        if (head != null) headOf[cluster.key] = head
        val made = ArrayList<Node>()
        rows.forEachIndexed { i, item ->
            val d = 17f * sqrt(i + 1.5f)
            val q = i * 2.39996f
            val node = if (map) Node(190f, mapY + i * 22f + 11f, item.label, noteColor(item), false, item)
            else Node(x + d * cos(q), y + d * sin(q), item.label, noteColor(item), false, item)
            nodes.add(node)
            made.add(node)
            item.note?.let { byId[it.id] = node }
            if (head != null) links.add(head to node)
            else if (!map && i > 0) links.add(made[(i - 1) / 4] to node)
        }
        if (map) mapY += height + 26f
    }
    // a folder is joined to the folder it sits inside, and to that one only: two folders
    // that have nothing to do with each other are never drawn joined. A note is joined to
    // the note it is linked to, which is the note-to-note pass below.
    for ((child, parent) in parents) {
        val a = headOf[child] ?: continue
        val b = headOf[parent] ?: continue
        links.add(a to b)
    }
    val noteLinks = ArrayList<Pair<Node, Node>>()
    for ((a, b) in noteLinksIn) {
        val na = byId[a] ?: continue
        val nb = byId[b] ?: continue
        noteLinks.add(na to nb)
    }
    // the Map style is a tidy list, not a picture, so it is left as it is
    if (!map) settle(nodes, links, noteLinks)
    return Graph(nodes, links, noteLinks)
}

// One built layout, kept between compositions: coming back to the tab draws the picture
// it left instead of laying it out again. One slot is enough, because only one graph is
// ever on screen, and every input it was built from is compared before it is reused.
private class Built(
    val notes: List<GraphNoteView>,
    val from: Int,
    val to: Int,
    val folders: List<Folder>,
    val map: Boolean,
    val show: String,
    val saved: Boolean,
    val folderColors: Map<String, Color>,
    val tall: Float,
    val headGrey: Color,
    val noteGrey: Color,
    val linkPairs: List<Pair<Long, Long>>,
    val parents: Map<Long, Long>,
    val graph: Graph
)

private object LayoutCache {
    @Volatile var last: Built? = null
}

private fun builtGraph(
    notes: List<GraphNoteView>,
    from: Int,
    to: Int,
    folders: List<Folder>,
    map: Boolean,
    show: String,
    saved: Boolean,
    folderColors: Map<String, Color>,
    tall: Float,
    headGrey: Color,
    noteGrey: Color,
    linkPairs: List<Pair<Long, Long>>,
    parents: Map<Long, Long>
): Graph {
    val c = LayoutCache.last
    if (c != null && c.notes === notes && c.from == from && c.to == to && c.folders === folders &&
        c.map == map && c.show == show && c.saved == saved && c.folderColors === folderColors &&
        c.tall == tall && c.headGrey == headGrey && c.noteGrey == noteGrey &&
        c.linkPairs === linkPairs && c.parents === parents
    ) return c.graph
    val g = buildGraph(
        clustersFor(notes, from, to, folders), map, show, saved, folderColors, tall,
        headGrey, noteGrey, linkPairs, parents
    )
    LayoutCache.last = Built(
        notes, from, to, folders, map, show, saved, folderColors, tall, headGrey, noteGrey,
        linkPairs, parents, g
    )
    return g
}

// a pill button, the way the preview draws its header
@Composable
private fun Pill(
    label: String,
    on: Boolean,
    bg: Color,
    fg: Color,
    edge: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (on) LocalInk.current.accent.copy(alpha = 0.30f) else bg)
            .border(1.dp, if (on) LocalInk.current.accent else edge, shape)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(label, color = fg, fontSize = 14.sp, maxLines = 1)
    }
}

// the colours the quiet look can be painted in: one colour for every dot, the way the
// reference app draws its graph, and he picks which one
private val MonoChoices = listOf(
    Color(0xFFE6E7EA), Color(0xFFB9BEC6), Color(0xFF7FB2E5), Color(0xFF6FD3A8),
    Color(0xFF63C7D6), Color(0xFF9C8FE8), Color(0xFFE0A45E), Color(0xFFE07A7A),
    Color(0xFFD98FC0), Color(0xFFD6C765)
)

// one labelled row of the options panel
@Composable
private fun PanelRow(
    title: String,
    values: List<String>,
    current: String,
    bg: Color,
    fg: Color,
    edge: Color,
    onPick: (String) -> Unit
) {
    Text(title, color = fg.copy(alpha = 0.75f), fontSize = 12.sp)
    Row(
        Modifier.padding(top = 4.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        values.forEach { v -> Pill(v, v == current, bg, fg, edge) { onPick(v) } }
    }
}

private fun countText(n: Int): String {
    val s = n.toString()
    val out = StringBuilder()
    for ((i, ch) in s.withIndex()) {
        if (i > 0 && (s.length - i) % 3 == 0) out.append(',')
        out.append(ch)
    }
    return out.toString()
}

@Composable
fun GraphScreen(
    notes: List<GraphNoteView>,
    onOpenNote: (Long) -> Unit,
    background: Color,
    text: Color,
    muted: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
    folderColors: Map<String, Color> = emptyMap(),
    // every folder in the app, so a folder with no notes still gets its square
    folders: List<Folder> = emptyList(),
    // note to note links, as pairs of note ids
    links: List<Pair<Long, Long>> = emptyList()
) {
    // Show, Style and Colour are read back from the app's UI preferences, so the graph
    // opens the way he last left it
    val ctx = LocalContext.current
    val prefs = remember(ctx) {
        ctx.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
    }
    var show by remember { mutableStateOf(prefs.getString(KEY_SHOW, "Both") ?: "Both") }
    var map by remember { mutableStateOf(prefs.getBoolean(KEY_MAP, false)) }
    var saved by remember { mutableStateOf(prefs.getBoolean(KEY_SAVED, true)) }
    var monoArgb by remember { mutableStateOf(prefs.getInt(KEY_MONO, 0)) }
    fun setShow(v: String) { show = v; prefs.edit().putString(KEY_SHOW, v).apply() }
    fun setMap(v: Boolean) { map = v; prefs.edit().putBoolean(KEY_MAP, v).apply() }
    fun setSaved(v: Boolean) { saved = v; prefs.edit().putBoolean(KEY_SAVED, v).apply() }
    fun setMono(v: Int) { monoArgb = v; prefs.edit().putInt(KEY_MONO, v).apply() }
    var panel by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var time by remember { mutableStateOf(0f) }
    var fitCount by remember { mutableStateOf(0) }
    // not keyed on the notes list: if that identity ever changed the drill-in stack
    // would be thrown away the moment it was pushed, and a tapped group would look
    // like it did nothing
    val stack = remember { mutableStateListOf<Pair<Int, Int>>() }
    val pushed = stack.lastOrNull()
    val range = if (pushed != null && pushed.second <= notes.size) pushed else (0 to notes.size)
    val tall = if (size.width > 0) (size.height.toFloat() / size.width).coerceIn(1f, 2f) else 1.6f
    // the quiet look uses the colour he picked, and falls back to the theme's own grey
    val headGrey = if (monoArgb != 0) Color(monoArgb) else text.copy(alpha = 0.85f)
    val noteGrey = if (monoArgb != 0) Color(monoArgb) else muted
    // which folder sits inside which, read the same way the Folders page reads it
    val parents = remember(folders, folders.size) {
        val out = HashMap<Long, Long>(folders.size * 2)
        val tree = ctx.getSharedPreferences(TREE_PREFS, Context.MODE_PRIVATE)
        for ((k, v) in tree.all) {
            val id = k.toLongOrNull() ?: continue
            if (v is Long && v != 0L && v != id) out[id] = v
        }
        out
    }
    val graph = remember(notes, range, folders, map, show, saved, folderColors, tall, headGrey, noteGrey, links, parents) {
        builtGraph(
            notes, range.first, range.second, folders, map, show, saved, folderColors, tall,
            headGrey, noteGrey, links, parents
        )
    }
    // the gesture handler below is started once and never restarted, so it reads the
    // picture through this holder instead of the value captured on the first frame
    val liveGraph = rememberUpdatedState(graph)
    val measurer = rememberTextMeasurer(cacheSize = 512)

    // the pills and the panel are the theme's own surfaces, so they sit on the page in
    // all three looks instead of in the two this page was built for
    val ink = LocalInk.current
    val pillBg = ink.graphPill
    val pillEdge = ink.graphEdge
    val panelBg = ink.graphPanel

    fun fit() {
        if (size == IntSize.Zero || graph.nodes.isEmpty()) return
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        if (map) {
            zoom = min(1.2f, (w - 24f) / 340f)
            offset = Offset(w / 2f - 110f * zoom, 80f)
        } else {
            val l = graph.nodes.minOf { it.x }
            val r = graph.nodes.maxOf { it.x }
            val t = graph.nodes.minOf { it.y }
            val b = graph.nodes.maxOf { it.y }
            zoom = min(1.5f, min((w - 30f) / (r - l + 30f), (h - 140f) / (b - t + 30f)))
            offset = Offset(w / 2f - (l + r) / 2f * zoom, h / 2f - (t + b) / 2f * zoom)
        }
    }

    fun zoomAbout(factor: Float) {
        if (size == IntSize.Zero) return
        val next = (zoom * factor).coerceIn(0.05f, 20f)
        val centre = Offset(size.width / 2f, size.height / 2f)
        offset = centre - (centre - offset) * (next / zoom)
        zoom = next
    }

    LaunchedEffect(size, range, map, show, notes, fitCount) { fit() }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) withFrameNanos { time = (it % 1_000_000_000_000L) / 1e9f }
    }
    BackHandler(enabled = stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }

    val shownItems = graph.nodes.count { it.item != null }
    val totalNotes = range.second - range.first
    val linkCount = graph.noteLinks.size
    val info = "${countText(shownItems)} items on screen \u00b7 ${countText(totalNotes)} notes here" +
        if (linkCount > 0) " \u00b7 ${countText(linkCount)} links" else ""

    Box(modifier.fillMaxSize().background(background)) {
        Canvas(
            Modifier.fillMaxSize().clipToBounds()
                .onSizeChanged { size = it }
                // One handler for tap, pinch and drag, so nothing has to guess what a
                // second detector would consume.
                //
                // A tap opens what is under the finger. A pinch is always the graph's.
                // A one-finger drag is the graph's only while the picture is bigger than
                // the page in the direction the finger is going: at fit zoom the whole
                // picture is on screen, there is nothing to drag to, so the drag is left
                // unconsumed and the pager next door turns it into a tab change.
                .pointerInput(Unit) {
                    fun tapAt(at: Offset) {
                        // the pill row lives in the top strip; a press there is the pill's
                        if (at.y < 64.dp.toPx()) return
                        // an open panel closes on the next press anywhere, and that press
                        // is spent closing it rather than opening something underneath
                        if (panel) { panel = false; return }
                        val g = liveGraph.value
                        val hit = g.nodes
                            .filter { it.item != null }
                            .minByOrNull { (Offset(it.x, it.y) * zoom + offset - at).getDistance() }
                            ?: return
                        val base = if (hit.isFolder) 8f else if (hit.item?.group != null) 6.5f else 4.5f
                        val reach = max(18.dp.toPx(), max(1.5f, base * zoom))
                        if ((Offset(hit.x, hit.y) * zoom + offset - at).getDistance() < reach) {
                            val group = hit.item?.group
                            if (group != null) stack.add(group) else hit.item?.note?.let { onOpenNote(it.id) }
                        }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // a pill drawn over the picture took this press, so it is not a tap
                        // on the picture
                        var tap = true
                        var pinching = false
                        var dragged = false
                        var mine = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed == 0) {
                                val up = event.changes.firstOrNull { it.id == down.id }
                                if (tap && !pinching && !dragged && up != null) tapAt(up.position)
                                break
                            }
                            if (pressed > 1) {
                                // two fingers: zoom and pan, and nothing else may have it
                                pinching = true
                                tap = false
                                val next = (zoom * event.calculateZoom()).coerceIn(0.05f, 20f)
                                val centre = event.calculateCentroid(useCurrent = true)
                                if (centre != Offset.Unspecified) {
                                    offset = centre - (centre - offset) * (next / zoom) + event.calculatePan()
                                    zoom = next
                                }
                                for (c in event.changes) if (c.positionChanged()) c.consume()
                            } else {
                                val change = event.changes.firstOrNull { it.pressed } ?: break
                                if (pinching) {
                                    // a finger left the pinch: the last one keeps panning
                                    if (change.positionChanged()) {
                                        offset += change.positionChange()
                                        change.consume()
                                    }
                                } else if (!dragged) {
                                    // nothing is consumed until the finger has travelled
                                    // past the touch slop, and then only if the picture can
                                    // move that way
                                    val far = change.position - down.position
                                    if (far.getDistance() > viewConfiguration.touchSlop) {
                                        dragged = true
                                        tap = false
                                        mine = pansBy(liveGraph.value, zoom, size, far, 8.dp.toPx())
                                    }
                                } else if (mine && change.positionChanged()) {
                                    offset += change.positionChange()
                                    change.consume()
                                }
                                // not ours: nothing is consumed, so the pager sees the same
                                // drag and slides the tabs
                            }
                        }
                    }
                }
        ) {
            fun at(n: Node): Offset {
                val sway = if (map) Offset.Zero
                else Offset(sin(time * 0.667f + n.x) * 3f, cos(time * 0.556f + n.y) * 3f)
                return (Offset(n.x, n.y) + sway) * zoom + offset
            }
            // lines carry weight: a hair at fit zoom, clearly thicker as you come in, and
            // never so thick that they eat the dots they join
            val wNote = (0.6f * zoom).coerceIn(0.55f, 2.4f).dp.toPx()
            val wSpoke = (0.8f * zoom).coerceIn(0.7f, 3f).dp.toPx()
            // note to note: thinner and bluer than a folder's spokes, so the two kinds of
            // line read apart at a glance in all three themes
            for ((a, b) in graph.noteLinks) {
                val p = at(a)
                val q = at(b)
                if (max(p.y, q.y) < 0 || min(p.y, q.y) > this.size.height) continue
                drawLine(ink.accent.copy(alpha = 0.5f), p, q, wNote)
            }
            // a folder's spokes are what a zoomed-in picture is for. At fit zoom they
            // turn into a starburst over everything, so they fade out and the page keeps
            // only the dots and the links between them
            val spokeFade = if (map) 1f else ((zoom - 0.5f) / 0.45f).coerceIn(0f, 1f)
            if (spokeFade > 0.02f) for ((from, to) in graph.links) {
                val a = at(from)
                val b = at(to)
                if (max(a.y, b.y) < 0 || min(a.y, b.y) > this.size.height) continue
                val line = to.color.copy(alpha = 0.33f * spokeFade)
                if (map) {
                    val mid = (a.x + b.x) / 2
                    val path = Path().apply { moveTo(a.x, a.y); cubicTo(mid, a.y, mid, b.y, b.x, b.y) }
                    drawPath(path, line, style = Stroke(wSpoke))
                } else drawLine(line, a, b, wSpoke)
            }
            // shapes first, then names, and a name that would land on one already drawn
            // is left out: zoomed in, every dot owns the same few pixels and unbroken
            // labels over each other read as noise. Folder names get first claim.
            for (n in graph.nodes) {
                val p = at(n)
                if (p.x < -200f || p.x > this.size.width + 50f || p.y < -30f || p.y > this.size.height + 30f) continue
                val base = if (map) (if (n.isFolder) 5f else if (n.item?.group != null) 6f else 4f)
                else (if (n.isFolder) 8f else if (n.item?.group != null) 6.5f else 4.5f)
                val r = max(1.5f, base * zoom)
                // a folder's square with soft corners: still a folder at a glance, and
                // no longer the one hard shape on a page of round dots
                if (n.isFolder) drawRoundRect(
                    n.color, p - Offset(r, r), Size(r * 2f, r * 2f),
                    cornerRadius = CornerRadius(r * 0.6f)
                ) else drawCircle(n.color, r, p)
            }
            val boxes = ArrayList<Rect>(256)
            fun place(n: Node) {
                val p = at(n)
                if (p.x < -200f || p.x > this.size.width + 50f || p.y < -30f || p.y > this.size.height + 30f) return
                val base = if (map) (if (n.isFolder) 5f else 4f) else (if (n.isFolder) 8f else 4.5f)
                val r = max(1.5f, base * zoom)
                val label = measurer.measure(
                    n.label.take(30),
                    TextStyle(color = text, fontSize = 12.sp),
                    maxLines = 1
                )
                val tl = if (map && n.isFolder)
                    Offset(p.x - label.size.width / 2f, p.y - r - label.size.height - 9f)
                else p + Offset(r + 5f, -label.size.height / 2f)
                val rect = Rect(tl, Size(label.size.width.toFloat(), label.size.height.toFloat()))
                if (boxes.size < 400 && boxes.none { it.overlaps(rect) }) {
                    boxes.add(rect)
                    drawText(label, topLeft = tl)
                }
            }
            if (!map || zoom > 0.6f) for (n in graph.nodes) if (n.isFolder) place(n)
            val noteLabels = if (map) zoom > 0.6f else zoom > 1.4f
            if (noteLabels) for (n in graph.nodes) if (!n.isFolder) place(n)
        }

        Row(
            Modifier.align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (stack.isNotEmpty()) Pill("Back", false, pillBg, text, pillEdge) { stack.removeAt(stack.lastIndex) }
            Pill("Fit", false, pillBg, text, pillEdge) { fitCount++ }
            Pill("\u2212", false, pillBg, text, pillEdge) { zoomAbout(1f / 1.5f) }
            Pill("+", false, pillBg, text, pillEdge) { zoomAbout(1.5f) }
            Spacer(Modifier.weight(1f))
            Pill("Options", panel, pillBg, text, pillEdge) { panel = !panel }
        }

        if (panel) {
            Column(
                Modifier.align(Alignment.TopEnd)
                    .padding(top = 56.dp, end = 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(panelBg)
                    .padding(12.dp)
            ) {
                PanelRow("Show", listOf("Folders", "Notes", "Both"), show, pillBg, text, pillEdge) { setShow(it) }
                PanelRow("Style", listOf("Dots", "Map"), if (map) "Map" else "Dots", pillBg, text, pillEdge) {
                    setMap(it == "Map")
                }
                PanelRow(
                    "Colour", listOf("Default", "Gray"),
                    if (saved) "Default" else "Gray", pillBg, text, pillEdge
                ) { setSaved(it == "Default") }
                if (!saved) {
                    // the quiet look in whatever colour he wants, so the graph can be
                    // painted like the reference app or in a colour of his own
                    Text("Dot colour", color = text.copy(alpha = 0.75f), fontSize = 12.sp)
                    Row(
                        Modifier
                            .padding(top = 6.dp, bottom = 10.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        val now = if (monoArgb != 0) Color(monoArgb) else muted
                        for (c in MonoChoices) {
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        if (c == now) 2.dp else 1.dp,
                                        if (c == now) text else pillEdge,
                                        CircleShape
                                    )
                                    .clickable { setMono(c.toArgb()) }
                            )
                        }
                    }
                }
                Text("\u25a0 folder   \u25cf note", color = muted, fontSize = 12.sp)
            }
        }

        Text(
            info,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            color = text,
            fontSize = 14.sp
        )
    }
}

// The app keeps a folder as an id and both note and folder colours as indexes; the
// screen wants a folder name per note and a colour per folder name. Done once per
// load, not per frame.
private fun graphViews(
    rows: List<GraphNote>,
    folders: List<Folder>,
    dark: Boolean,
    linkedIds: Set<Long>
): Pair<List<GraphNoteView>, Map<String, Color>> {
    val names = HashMap<Long, String>(folders.size * 2)
    val colors = HashMap<String, Color>(folders.size * 2)
    for (f in folders) {
        val name = f.name.ifBlank { NO_FOLDER }
        names[f.id] = name
        // the folder colours the folders page and the home folders row use
        val n = FolderLight.size
        colors[name] = FolderLight[((f.color % n) + n) % n]
    }
    // notes in no folder are their own cluster, in the neutral grey the app uses for a
    // note that has no colour of its own
    colors.putIfAbsent(NO_FOLDER, if (dark) Color(0xFF8A96A6) else Color(0xFF7C8898))
    val out = ArrayList<GraphNoteView>(rows.size)
    for (n in rows) {
        out.add(
            GraphNoteView(
                id = n.id,
                title = n.title.ifBlank { "Untitled" },
                folder = names[n.folderId] ?: NO_FOLDER,
                folderId = n.folderId,
                created = n.id,
                updated = n.updated,
                linked = linkedIds.contains(n.id),
                // the same six hues the cards use, taken from the set that reads as a
                // small dot on this background: the light set on the dark theme, the
                // dark set on the light theme
                color = if (n.color in 1..6) {
                    if (dark) PaletteLight[n.color - 1] else PaletteDark[n.color - 1]
                } else null
            )
        )
    }
    // newest first, by the millis the note was made: the same order the home list's
    // "Date created" uses, so the newest notes and folders are the ones on the first page
    // of the graph and the older ones fall into the "+ N notes" nodes
    out.sortWith(compareByDescending<GraphNoteView> { it.created }.thenByDescending { it.updated })
    return out to colors
}

// Everything the graph draws, read and mapped once and kept for the life of the process.
// Only the mapped views are kept: the rows they were made from are dropped, so a
// hundred thousand notes are held once, not twice.
internal class GraphData(
    val views: List<GraphNoteView>,
    val folderColors: Map<String, Color>,
    // the note to note links, both ends of each known to exist
    val links: List<Pair<Long, Long>> = emptyList()
)

// A link is added or removed in the editor without changing a single field of the note,
// so nothing the graph watches would move and it would keep drawing the lines it read
// last time. The editor bumps this after every change; the graph watches it.
internal object LinkRev {
    var rev by mutableStateOf(0)
    fun bump() { rev += 1 }
}

// what a built graph depends on, so a second visit does not start the same read
private class GraphKey(val key: Int, val folders: Int, val dark: Boolean, val rev: Int) {
    override fun equals(other: Any?): Boolean =
        other is GraphKey && other.key == key && other.folders == folders &&
            other.dark == dark && other.rev == rev

    override fun hashCode(): Int =
        ((key * 31 + folders) * 31 + (if (dark) 1 else 0)) * 31 + rev
}

internal object GraphWarm {
    var data by mutableStateOf<GraphData?>(null)
    var key by mutableStateOf(Int.MIN_VALUE)
    var folders by mutableStateOf(Int.MIN_VALUE)
    var dark by mutableStateOf<Boolean?>(null)
    var rev by mutableStateOf(Int.MIN_VALUE)

    fun matches(key: Int, folders: Int, dark: Boolean, rev: Int): Boolean =
        data != null && this.key == key && this.folders == folders && this.dark == dark &&
            this.rev == rev

    // The build runs here, not in the tab's own composition: leaving the graph while the
    // first read is still going must not throw that work away and pay for it again on
    // the next visit. Main thread, so the state above is written where it is read.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    // the keys of the build in flight, so a second visit does not start the same read
    private var running: GraphKey? = null

    /** Reads and maps every note once, unless exactly this set is already in memory. */
    fun build(store: Store, refreshKey: Int, folders: List<Folder>, dark: Boolean, rev: Int) {
        val fk = foldersKey(folders)
        if (matches(refreshKey, fk, dark, rev)) return
        val want = GraphKey(refreshKey, fk, dark, rev)
        // the same read is already on its way
        if (job?.isActive == true && running == want) return
        // the notes, the folders or the theme changed again: the older read is of no use
        job?.cancel()
        running = want
        job = scope.launch {
            try {
                val built = withContext(Dispatchers.IO) { buildGraphData(store, folders, dark) }
                this@GraphWarm.key = refreshKey
                this@GraphWarm.folders = fk
                this@GraphWarm.dark = dark
                this@GraphWarm.rev = rev
                data = built
            } finally {
                if (running == want) running = null
            }
        }
    }
}

// what the folders are, cheaply, so the cache above can tell when they changed
internal fun foldersKey(folders: List<Folder>): Int {
    var h = 7
    for (f in folders) {
        h = 31 * h + f.id.hashCode()
        h = 31 * h + f.name.hashCode()
        h = 31 * h + f.color
        h = 31 * h + f.emoji.hashCode()
    }
    return h
}

// every note, read and mapped. Seconds of work on a hundred thousand notes, so this
// always runs off the main thread, and only once the graph tab has been opened.
internal fun buildGraphData(store: Store, folders: List<Folder>, dark: Boolean): GraphData {
    store.awaitWrites()
    val rows = store.graphNotes()
    val pairs = store.allLinks()
    // a link to a note that is no longer here is nothing to draw, and a note is only
    // "linked" while the note at the other end still exists
    val known = HashSet<Long>(rows.size * 2)
    for (r in rows) known.add(r.id)
    val linked = HashSet<Long>()
    val kept = ArrayList<Pair<Long, Long>>(pairs.size)
    for ((a, b) in pairs) {
        if (!known.contains(a) || !known.contains(b)) continue
        linked.add(a)
        linked.add(b)
        kept.add(a to b)
    }
    val mapped = graphViews(rows, folders, dark, linked)
    return GraphData(mapped.first, mapped.second, kept)
}

// The data the page draws: what is already in memory, and a background read when that
// is out of date. Never blocks the frame, and the previous picture stays up while a
// rebuild runs.
//
// Nothing is read until the graph is the page on screen. The pager keeps the page next
// door composed, so being composed is not the same as having been opened: `shown` is
// what starts the first read of a session.
@Composable
private fun graphData(
    store: Store,
    refreshKey: Int,
    folders: List<Folder>,
    dark: Boolean,
    shown: Boolean
): GraphData? {
    val fk = foldersKey(folders)
    val rev = LinkRev.rev
    LaunchedEffect(refreshKey, fk, dark, shown, rev) {
        if (!shown) return@LaunchedEffect
        GraphWarm.build(store, refreshKey, folders.toList(), dark, rev)
    }
    // the picture that is in memory is always the one to draw: after a theme change its
    // dots are briefly the old shade, which beats a blank canvas until the rebuild lands
    return GraphWarm.data
}

/**
 * The Graph tab. The first visit in a session reads and maps every note in the
 * background and the canvas fills in when that lands; the result then stays in memory
 * for the life of the process, so coming back to the tab draws the picture straight
 * away until the refresh key, the folders or the theme change. No work at app start.
 */
@Composable
internal fun GraphTab(
    store: Store,
    folders: List<Folder>,
    refreshKey: Int,
    dark: Boolean,
    bg: Color,
    fg: Color,
    muted: Color,
    active: Boolean,
    onOpenNote: (Long) -> Unit
) {
    val data = graphData(store, refreshKey, folders, dark, shown = active)
    GraphScreen(
        notes = data?.views ?: emptyList(),
        onOpenNote = onOpenNote,
        background = bg,
        text = fg,
        muted = muted,
        active = active,
        folderColors = data?.folderColors ?: emptyMap(),
        folders = folders,
        links = data?.links ?: emptyList()
    )
}
