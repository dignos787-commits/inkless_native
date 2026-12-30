package inkless.pilot
// GRAPH V3: every note and every folder on one page.
//
// The old page stopped at four hundred notes, because a spring layout over a hundred
// thousand dots would run for minutes and a dot per note would have been unreadable
// anyway. That cap is gone. What replaces it is three cheap things:
//
//   1. The layout is a cluster, not a simulation. Every folder is a disc, every note
//      sits at its own place in its folder's disc (a sunflower, not a grid), the discs
//      are spread on a spiral, and a stable jitter from the note's id keeps the edges
//      from looking drawn. It costs one pass over the notes, it is the same picture
//      every time, and it runs once, off the main thread, then never again.
//   2. Dots are batched. Every note becomes one point in a buffer, sorted by colour and
//      size into a handful of buckets, and each bucket is a single draw call. A frame
//      over a hundred thousand notes allocates nothing: the buffers are held across
//      frames and refilled in place.
//   3. The far view is thinned, not capped. When the whole vault is on the page the
//      dots would touch, so only an even sample of them is drawn - about fourteen
//      thousand at fit zoom - and every doubling of the zoom brings four times as
//      many back, until at a comfortable zoom every note is drawn. A vault of a few
//      thousand notes is never thinned at all.
//   4. Names arrive with zoom. Far out, a dot is a dot and no string is touched. As
//      the dots grow, folder names fade in first (they are the landmarks), then note
//      titles. Nothing is measured, nothing is laid out, and nothing off screen is
//      looked at.
//
// Everything else is as it was: pinch, drag, double-tap to fit, tap a note to open it,
// tap a folder to open that folder inside the page, tap empty space or the back
// gesture to come back, and the Show and Style settings remembered between runs.

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Map style lays notes out in columns, one column per level of the tree, each as wide
// as its longest name. A hundred thousand notes would be a hundred thousand columns
// wide, so Map keeps a budget and the page says so in words. Dots, which is the view
// that looks like the reference picture, draws everything.
private const val MAP_NOTE_CAP = 1200

// How many link lines are drawn. Past this the picture is a grey haze, so every n-th
// link is kept and the rest dropped; the shape of the web is unaffected.
private const val EDGE_DRAW_MAX = 45000

// Spokes from a folder to its notes in Both: every spoke of a five-thousand-note
// folder would be a solid fan, so a sample of them carries the same meaning.
private const val SPOKE_PER_FOLDER = 60
// Both draws the note-to-note links as well, so the picture keeps the web that the
// reference has; Notes draws more of them because it has nothing else to draw.
private const val BOTH_LINK_MAX = 30000
private const val FOCUS_SPOKES = 240

// Below this many dots the old spring settle still runs: it is the shape he approved
// for the graphs he has been testing, and it is only a few million distance checks.
private const val FORCE_MAX_NODES = 600

// Dots are dust when the whole vault is on the page and grow with the zoom. A hundred
// thousand dots share a phone screen at fit zoom, which leaves about two pixels between
// neighbours: a 1.7 px dot filled those two pixels and the vault came out as one white
// smear. One pixel leaves the gap that makes the picture a web of dots instead.
private const val MIN_DOT_PX = 0.95f
// and the other end: a deep zoom must not turn the page into a field of balloons
private const val MAX_DOT_PX = 24f
// how fast a dot grows with the zoom: its graph radius times the zoom times this
private const val DOT_SCALE = 1f
// a folder square is the landmark of its cluster, so it keeps a floor of its own and
// never thins away to nothing beside the dust it sits in
private const val FOLDER_MIN_PX = 3.2f

// Link lines. At the far view forty thousand one-pixel lines painted over each other
// were the other half of the smear, so they are held back to a faint web at fit zoom
// and come up to full strength only as the dots separate. LINE_ALPHA at 0f draws no
// lines at all.
private const val LINE_ALPHA = 0.14f
private const val LINE_FLOOR = 0.35f
private const val LINE_K_FULL = 0.60f
private const val LINE_W_PX = 0.7f

// Names. Folders are the landmarks, so they arrive first; a note's name appears only
// once its dot is big enough to own a name, and fades in over a short range of zoom.
private const val LABEL_K_FOLDER = 0.40f
private const val LABEL_K_NOTE = 0.80f
private const val LABEL_K_FULL = 1.20f
private const val LABEL_MAX = 420
private const val LABEL_SIZE = 11.5f

// graph units: how much room one note is given inside its folder's disc
private const val CLUSTER_SPACING = 13.5f
// how far apart the folder discs sit, as a multiple of their mean radius. Below one the
// discs merge into one field with no landmarks in it; this leaves a gap between them, so
// the far view reads as knots of notes with air around them instead of a uniform smear.
private const val CLUSTER_STEP = 1.0f
private const val GOLDEN = 2.3999632f

private const val MODE_FOLDERS = 0
private const val MODE_NOTES = 1
private const val MODE_BOTH = 2
private const val STYLE_DOTS = 0
private const val STYLE_MAP = 1

// a dot's colour is sorted into one of these slots before it is drawn, so that every
// dot of one colour is one draw call instead of one draw call each
private const val SLOT_COUNT = 15
private const val SLOT_FOLDER = 7
private const val SLOT_GREY = 6
private const val SIZE_CLASSES = 3
private val SIZE_R = floatArrayOf(4.6f, 6.0f, 7.6f)

private val GRAPH_BLUE = Color(0xFF0A84FF)

private fun sizeClass(r: Float): Int = if (r <= 5.1f) 0 else if (r <= 6.6f) 1 else 2

private fun noteSlot(color: Int): Int = if (color in 1..6) color - 1 else SLOT_GREY

private fun folderSlot(color: Int): Int {
    val n = FolderLight.size
    return SLOT_FOLDER + (((color % n) + n) % n)
}

private fun slotColor(slot: Int, dark: Boolean): Color = when {
    slot < 6 -> if (dark) PaletteLight[slot] else PaletteDark[slot]
    slot == SLOT_GREY -> if (dark) Color(0xFF8A96A6) else Color(0xFF7C8898)
    else -> FolderLight[(slot - SLOT_FOLDER) % FolderLight.size]
}

// a note's own colour, the same six hues the cards use
private fun noteDot(color: Int, dark: Boolean): Color =
    if (color in 1..6) {
        if (dark) PaletteLight[color - 1] else PaletteDark[color - 1]
    } else if (dark) Color(0xFF8A96A6) else Color(0xFF7C8898)

// folders keep the app's folder colours in both themes: they are the brighter set and
// they read as the bigger, squarer marks the reference picture has
private fun folderDot(color: Int): Color = FolderLight[((color % FolderLight.size) + FolderLight.size) % FolderLight.size]

// one dot on the canvas
private class GNode(
    val key: Long,
    val folder: Boolean,
    var x: Float = 0f,
    var y: Float = 0f,
    var r: Float = 5f,
    var color: Color = Color.Gray,
    var label: String = "",
    var degree: Int = 0
) {
    var parent: Int = -1
    // map style only
    var depth: Int = 0
    var slot: Float = 0f
    var branch: Color? = null
    var avail: Float = 0f
    var kids: MutableList<GNode> = ArrayList(0)
    // which cluster this dot belongs to: the index of its folder's dot, or -1 for a
    // note whose folder is not drawn. Filled in by buildScene, read by the layout.
    var cluster: Int = -1
    // the colour slot the batched draw loop sorts this dot into
    var ink: Int = 0
    // the width this dot's name is assumed to take, worked out once when the dot is
    // made, so the draw loop never measures a string
    var labelW: Float = 0f
}

// what is drawn: dots, the lines between them, and what the page says when it is not
// drawing all of them
private class Scene(
    val nodes: List<GNode>,
    val ea: IntArray,
    val eb: IntArray,
    val empty: String,
    val caption: String,
    // how many of the dots are notes: worked out once, when the picture is built, so
    // the header never counts a hundred thousand dots on a gesture frame
    val noteCount: Int
) {
    val edgeCount: Int get() = ea.size
    // the lines in graph space, built once after the layout: a frame draws them with a
    // single call and builds no array of its own
    var epts: FloatArray = FloatArray(0)
    // the size of the picture in graph units, worked out once: the drawing uses it
    // to decide how much of the vault to draw at the current zoom
    var spanX: Float = -1f
    var spanY: Float = -1f
}

// everything the page reads once: every note (without its body), the folders, the links
private class GData(
    val notes: List<GraphNote>,
    val folders: List<Folder>,
    val links: Map<Long, List<Long>>,
    val totalNotes: Int
)

// note-to-note links live in the same small preferences file the backup writes
private fun readLinks(context: Context): Map<Long, List<Long>> {
    val raw = try {
        context.getSharedPreferences("inkless_links", Context.MODE_PRIVATE).getString("links_v1", null)
    } catch (e: Exception) {
        null
    } ?: return emptyMap()
    val out = HashMap<Long, List<Long>>()
    try {
        val o = JSONObject(raw)
        for (k in o.keys()) {
            val from = k.toLongOrNull() ?: continue
            val arr = o.optJSONArray(k) ?: continue
            val to = ArrayList<Long>(arr.length())
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "").toLongOrNull() ?: continue
                if (id != from) to.add(id)
            }
            if (to.isNotEmpty()) out[from] = to
        }
    } catch (e: Exception) {
        return emptyMap()
    }
    return out
}

// which folder sits inside which, kept by the folders page
private fun readParents(context: Context): Map<Long, Long> {
    val out = HashMap<Long, Long>()
    try {
        for ((k, v) in context.getSharedPreferences("inkless_tree", Context.MODE_PRIVATE).all) {
            val id = k.toLongOrNull() ?: continue
            if (v is Long) out[id] = v
        }
    } catch (e: Exception) {
        return emptyMap()
    }
    return out
}

// note id -> its index in the picture, in two flat arrays. A HashMap<Long, Int> of a
// hundred thousand entries boxes a hundred thousand longs and takes a visible bite of
// the heap for nothing.
private class LongIndex(capacityHint: Int) {
    private val mask: Int
    private val keys: LongArray
    private val vals: IntArray

    init {
        var cap = 8
        while (cap < capacityHint * 2) cap = cap shl 1
        mask = cap - 1
        keys = LongArray(cap) { -1L }
        vals = IntArray(cap) { -1 }
    }

    private fun first(k: Long): Int {
        var h = k * 0x9E3779B1L
        h = h xor (h ushr 32)
        return (h.toInt() and mask)
    }

    fun put(k: Long, v: Int) {
        var i = first(k)
        while (keys[i] != -1L && keys[i] != k) i = (i + 1) and mask
        keys[i] = k
        vals[i] = v
    }

    fun get(k: Long, fallback: Int): Int {
        var i = first(k)
        while (keys[i] != -1L) {
            if (keys[i] == k) return vals[i]
            i = (i + 1) and mask
        }
        return fallback
    }
}

// One read for the whole page, and only the five columns the picture uses. The graph
// never shows a note's text, so no body is read: a hundred thousand bodies would be
// tens of megabytes to draw dots.
private fun loadGraph(store: Store, context: Context, folders: List<Folder>): GData {
    val links = readLinks(context)
    val notes = try {
        store.graphNotes()
    } catch (e: Exception) {
        emptyList()
    }
    return GData(notes, folders, links, notes.size)
}

// the dots for the current Show setting, with the lines between them
private fun buildScene(data: GData, mode: Int, parents: Map<Long, Long>, dark: Boolean, limit: Int): Scene {
    val nodes = ArrayList<GNode>(min(limit, data.notes.size) + data.folders.size)
    val byNote = LongIndex(data.notes.size)
    val byFolder = HashMap<Long, Int>()
    val ea = ArrayList<Int>()
    val eb = ArrayList<Int>()

    val showFolders = mode == MODE_FOLDERS || mode == MODE_BOTH
    val showNotes = mode == MODE_NOTES || mode == MODE_BOTH

    // Which disc a note belongs to. With folders drawn, the folder's own dot. In Notes,
    // where there are no folder dots, a number of its own per folder, so the notes of
    // one folder still gather together instead of filling one shapeless cloud.
    val synthetic = HashMap<Long, Int>()
    var nextSynthetic = -2
    fun clusterFor(folderId: Long): Int {
        if (folderId == 0L) return -1
        val drawn = byFolder[folderId]
        if (drawn != null) return drawn
        val known = synthetic[folderId]
        if (known != null) return known
        val id = nextSynthetic
        nextSynthetic -= 1
        synthetic[folderId] = id
        return id
    }

    if (showFolders) {
        for (f in data.folders) {
            val i = nodes.size
            val g = GNode(f.id, true, r = 9f, color = folderDot(f.color), label = f.name.ifBlank { "Folder" })
            g.ink = folderSlot(f.color)
            // a folder's cluster is itself: its notes are placed around it
            g.cluster = i
            byFolder[f.id] = i
            nodes.add(g)
        }
    }

    // true only when the budget cut the list short, not when Both left out a note
    // whose folder is not drawn: that is the setting working, not a limit
    var capped = false

    if (showNotes) {
        // the budget only bites in Map style; Dots passes Int.MAX_VALUE
        val picked: List<GraphNote> = if (data.notes.size <= limit) data.notes else {
            val out = ArrayList<GraphNote>(limit)
            for (n in data.notes) {
                if (out.size >= limit) break
                if (data.links.containsKey(n.id)) out.add(n)
            }
            for (n in data.notes) {
                if (out.size >= limit) break
                if (!data.links.containsKey(n.id)) out.add(n)
            }
            out
        }
        capped = picked.size < data.notes.size
        for (n in picked) {
            // in Both, a note whose folder is not drawn would hang alone: leave it out
            if (mode == MODE_BOTH && (n.folderId == 0L || !byFolder.containsKey(n.folderId))) continue
            val i = nodes.size
            val g = GNode(
                n.id, false,
                r = if (n.pinned) 6.2f else 5f,
                color = noteDot(n.color, dark),
                label = shortLabel(n.title)
            )
            g.ink = noteSlot(n.color)
            g.cluster = clusterFor(n.folderId)
            byNote.put(n.id, i)
            nodes.add(g)
        }
    }

    // note to note links: the notes view is the links view, as it was before, and Both
    // keeps them too so the picture stays a web with folder squares in it
    if (mode == MODE_NOTES || mode == MODE_BOTH) {
        // counted first, so the lines that are drawn are spread over the whole vault
        // instead of all coming from the first folders
        val budget = if (mode == MODE_NOTES) EDGE_DRAW_MAX else BOTH_LINK_MAX
        var pairs = 0
        for ((from, tos) in data.links) {
            if (byNote.get(from, -1) < 0) continue
            for (to in tos) if (byNote.get(to, -1) >= 0) pairs++
        }
        val stride = max(1, pairs / budget)
        var seen = 0
        for ((from, tos) in data.links) {
            val a = byNote.get(from, -1)
            if (a < 0) continue
            for (to in tos) {
                val b = byNote.get(to, -1)
                if (b < 0 || a == b) continue
                seen++
                if (seen % stride != 0) continue
                ea.add(a)
                eb.add(b)
                nodes[a].degree += 1
                nodes[b].degree += 1
            }
        }
    }

    // Both: every note hangs off its folder, sampled so a big folder is not a fan
    if (mode == MODE_BOTH) {
        val total = HashMap<Int, Int>()
        for (i in 0 until nodes.size) {
            val g = nodes[i]
            if (g.folder || g.cluster < 0) continue
            total[g.cluster] = (total[g.cluster] ?: 0) + 1
        }
        val seen = HashMap<Int, Int>()
        for (i in 0 until nodes.size) {
            val g = nodes[i]
            if (g.folder || g.cluster < 0) continue
            val c = total[g.cluster] ?: 0
            val stride = max(1, c / SPOKE_PER_FOLDER)
            val k = seen[g.cluster] ?: 0
            seen[g.cluster] = k + 1
            if (k % stride != 0) continue
            ea.add(i)
            eb.add(g.cluster)
            g.degree += 1
            nodes[g.cluster].degree += 1
        }
    }

    // Folders: the tree, so the squares are not a loose field
    if (mode == MODE_FOLDERS) {
        for (f in data.folders) {
            val a = byFolder[f.id] ?: continue
            val p = parents[f.id]?.let { byFolder[it] } ?: continue
            if (p == a) continue
            ea.add(a)
            eb.add(p)
            nodes[a].degree += 1
            nodes[p].degree += 1
        }
    }

    // a busier dot reads as a bigger one, the way the reference picture looks
    for (g in nodes) {
        if (g.folder) g.r = 8f + min(g.degree, 6) * 0.55f
        else g.r = (if (g.r > 5.5f) 5.6f else 4.4f) + min(g.degree, 8) * 0.42f
        // 0.52 of the text size is a fair average letter width for this font, and an
        // estimate is all the label pass needs: it never measures a string
        g.labelW = g.label.length * LABEL_SIZE * 0.52f
    }

    val drawn = nodes.count { !it.folder }
    val caption =
        if (capped) "Map style: $drawn of ${data.totalNotes} notes \u00b7 Dots draws them all" else ""
    val empty = when (mode) {
        MODE_FOLDERS -> "No folders yet"
        MODE_NOTES -> "No notes yet"
        else -> "No notes or folders yet"
    }
    return Scene(nodes, ea.toIntArray(), eb.toIntArray(), empty, caption, drawn)
}

// One folder, seen on its own: the folder in the middle and its notes around it. The
// same dot sizes, colours and rules as the full picture, so opening a folder feels like
// leaning in rather than switching to another screen.
private fun buildFocusScene(folder: Folder, notes: List<GraphNote>, total: Int, dark: Boolean): Scene {
    val nodes = ArrayList<GNode>(notes.size + 1)
    val ea = ArrayList<Int>()
    val eb = ArrayList<Int>()
    val hub = GNode(folder.id, true, r = 10f, color = folderDot(folder.color), label = folder.name.ifBlank { "Folder" })
    hub.ink = folderSlot(folder.color)
    hub.cluster = 0
    nodes.add(hub)
    val stride = max(1, notes.size / FOCUS_SPOKES)
    for ((k, n) in notes.withIndex()) {
        val g = GNode(
            n.id, false,
            r = if (n.pinned) 6.2f else 5f,
            color = noteDot(n.color, dark),
            label = shortLabel(n.title)
        )
        g.ink = noteSlot(n.color)
        g.cluster = 0
        nodes.add(g)
        val i = nodes.size - 1
        if (k % stride == 0) {
            ea.add(i)
            eb.add(0)
            g.degree += 1
            hub.degree += 1
        }
    }

    for (g in nodes) {
        if (g.folder) g.r = 9f + min(g.degree, 6) * 0.55f
        else g.r = (if (g.r > 5.5f) 5.6f else 4.4f) + min(g.degree, 8) * 0.42f
        g.labelW = g.label.length * LABEL_SIZE * 0.52f
    }

    val drawn = nodes.size - 1
    val caption = when {
        drawn == 0 -> "No notes in this folder"
        total > drawn -> "Showing $drawn of $total notes"
        else -> "$total notes in this folder"
    }
    return Scene(nodes, ea.toIntArray(), eb.toIntArray(), "", caption, drawn)
}

// a name on a dot: one line, short enough to sit under a dot without crossing its
// neighbour. The body is not read for the graph, so an untitled note says Untitled.
private fun shortLabel(title: String): String {
    val t = title.trim().ifBlank { return "Untitled" }
    val line = t.lineSequence().firstOrNull { it.isNotBlank() } ?: return "Untitled"
    return if (line.length > 26) line.substring(0, 26).trimEnd() + "\u2026" else line
}

// ---------------------------------------------------------------- layout (off thread)

// A stable number in [0,1) from a note's id: the jitter that keeps a cluster from
// looking like a drawing of circles. The same note always lands in the same place.
private fun hash01(id: Long): Float {
    var h = id * 0x9E3779B1L
    h = h xor (h ushr 29)
    h *= 0xBF58476DL
    h = h xor (h ushr 32)
    return (h and 0xFFFFFFL).toFloat() / 16777215f
}

// Dots, small graphs: the same spring-and-repulsion settle the web version used,
// seeded so the same notes always land in the same places, and run a fixed number of
// times so its cost is known before it starts. Only used under FORCE_MAX_NODES; past
// that the cluster layout below takes over, because a settle over a hundred thousand
// dots is minutes of work, not frames.
private fun layoutDots(scene: Scene, stretch: Float = 1f) {
    val nodes = scene.nodes
    val n = nodes.size
    if (n == 0) return
    val rnd = Random(7)
    for (p in nodes) {
        val a = rnd.nextFloat() * 6.2832f
        val rad = 40f + rnd.nextFloat() * 120f
        p.x = cos(a) * rad
        p.y = sin(a) * rad
    }
    val vx = FloatArray(n)
    val vy = FloatArray(n)
    val passes = if (n <= 250) 130 else 80
    val reach = 240f
    for (pass in 0 until passes) {
        for (i in 0 until n) {
            vx[i] *= 0.82f
            vy[i] *= 0.82f
        }
        for (i in 0 until n) {
            val a = nodes[i]
            for (j in i + 1 until n) {
                val b = nodes[j]
                val dx = b.x - a.x
                val dy = b.y - a.y
                var d = hypot(dx, dy)
                if (d < 0.01f) d = 0.01f
                if (d < reach) {
                    val f = (reach - d) / d * 0.042f
                    vx[i] -= dx * f
                    vy[i] -= dy * f
                    vx[j] += dx * f
                    vy[j] += dy * f
                }
            }
        }
        for (e in 0 until scene.edgeCount) {
            val ia = scene.ea[e]
            val ib = scene.eb[e]
            val a = nodes[ia]
            val b = nodes[ib]
            val dx = b.x - a.x
            val dy = b.y - a.y
            var d = hypot(dx, dy)
            if (d < 0.01f) d = 0.01f
            val f = (d - 78f) / d * 0.06f
            vx[ia] += dx * f
            vy[ia] += dy * f
            vx[ib] -= dx * f
            vy[ib] -= dy * f
        }
        for (i in 0 until n) {
            vx[i] -= nodes[i].x * 0.0018f
            vy[i] -= nodes[i].y * 0.0018f
            nodes[i].x += vx[i]
            nodes[i].y += vy[i]
        }
    }
    normalise(scene, 680f, stretch)
}

// one pass over the dots, and the whole picture is placed: no pair of dots is ever
// compared with another, so this costs the same for ten notes as for a hundred
// thousand, give or take the trigonometry.
private fun layoutClustered(scene: Scene, w: Float = 0f, h: Float = 0f, stretch: Float = 1f) {
    val nodes = scene.nodes
    val n = nodes.size
    if (n == 0) return

    // a cluster per folder that is drawn, plus one for notes whose folder is not
    val slotOf = HashMap<Int, Int>()
    val keys = ArrayList<Int>()
    val clusterOf = IntArray(n)
    for (i in 0 until n) {
        val key = nodes[i].cluster
        val known = slotOf[key]
        val s: Int
        if (known == null) {
            s = keys.size
            keys.add(key)
            slotOf[key] = s
        } else {
            s = known
        }
        clusterOf[i] = s
    }
    val count = IntArray(keys.size)
    for (i in 0 until n) if (!nodes[i].folder) count[clusterOf[i]] += 1

    // how wide each disc has to be to hold its own notes
    val radius = FloatArray(keys.size)
    var sum = 0f
    for (c in 0 until keys.size) {
        radius[c] = CLUSTER_SPACING * sqrt(count[c].toFloat())
        sum += radius[c]
    }
    val mean = if (keys.size > 0) sum / keys.size else 0f
    val step = CLUSTER_STEP * max(mean, 1f)

    // the discs on a spiral, biggest nearest the middle: the dense core and the
    // thinning edge are what makes the far view read as a vault rather than a grid
    val order = (0 until keys.size).sortedByDescending { count[it] }
    val cx = FloatArray(keys.size)
    val cy = FloatArray(keys.size)
    for (o in order.indices) {
        val c = order[o]
        val ring = sqrt(o.toFloat()) * step
        val a = o * GOLDEN
        cx[c] = cos(a) * ring
        cy[c] = sin(a) * ring
    }

    // the notes: each one at its own angle and its own distance inside its disc, which
    // fills the disc evenly and leaves no rows and no columns anywhere
    val at = IntArray(keys.size)
    for (i in 0 until n) {
        val g = nodes[i]
        val c = clusterOf[i]
        if (g.folder) {
            g.x = cx[c]
            g.y = cy[c]
            continue
        }
        val total = max(1, count[c])
        val k = at[c]
        at[c] = k + 1
        val f = sqrt((k + 0.5f) / total.toFloat())
        val a = k * GOLDEN + c * 1.7f
        val jit = 0.78f + 0.44f * hash01(g.key)
        val rr = radius[c] * f * jit
        g.x = cx[c] + cos(a) * rr
        g.y = cy[c] + sin(a) * rr
    }

    // a two-note page and a hundred-thousand-note page both fill the screen when they
    // open, so the far view of a big vault is dense and the small one is not a speck.
    // The room per note grows with the square root of the count, and then the cloud is
    // stretched to the shape of the page (see fillStretch): together those two are what
    // leave a gap between neighbours instead of a solid field of dots.
    val target = max(680f, 40f * sqrt(n.toFloat()))
    val fill = if (w > 1f && h > 1f) fillStretch(scene, w, h) else 1f
    normalise(scene, target, stretch * fill)
}

// The cloud is fitted to the page, so the page's own shape decides how much room each
// note gets: a tall phone page holds the same dots spread over nearly twice the area a
// square one would, and every extra pixel between two dots is a pixel of air. Off the
// page, where there is no page shape to answer to, this is not used.
private fun fillStretch(scene: Scene, w: Float, h: Float): Float {
    val nodes = scene.nodes
    if (nodes.isEmpty()) return 1f
    var x0 = Float.MAX_VALUE
    var x1 = -Float.MAX_VALUE
    var y0 = Float.MAX_VALUE
    var y1 = -Float.MAX_VALUE
    for (p in nodes) {
        x0 = min(x0, p.x)
        x1 = max(x1, p.x)
        y0 = min(y0, p.y)
        y1 = max(y1, p.y)
    }
    val rawW = max(x1 - x0, 1f)
    val rawH = max(y1 - y0, 1f)
    val want = (h - 190f) / max(1f, w - 90f)
    return (want * rawW / rawH).coerceIn(1f, 2f)
}

// one fixed size for every graph, so a two-note page and a four-hundred-note page both
// fill the screen instead of one of them being a speck
private fun normalise(scene: Scene, target: Float, stretch: Float) {
    val nodes = scene.nodes
    if (nodes.isEmpty()) return
    var x0 = Float.MAX_VALUE
    var x1 = -Float.MAX_VALUE
    var y0 = Float.MAX_VALUE
    var y1 = -Float.MAX_VALUE
    for (p in nodes) {
        x0 = min(x0, p.x)
        x1 = max(x1, p.x)
        y0 = min(y0, p.y)
        y1 = max(y1, p.y)
    }
    val w = max(x1 - x0, 1f)
    val h = max(y1 - y0, 1f)
    val sc = target / max(w, h)
    val mx = (x0 + x1) / 2f
    val my = (y0 + y1) / 2f
    for (p in nodes) {
        p.x = (p.x - mx) * sc
        p.y = (p.y - my) * sc * stretch
    }
}

// An opened folder uses the whole page: the notes spread into the height as well as
// the width, so it does not sit as a small disc in the middle of a tall screen.
private fun focusStretch(w: Float, h: Float): Float =
    (((h - 190f) / max(1f, w - 90f)) * 0.8f).coerceIn(1f, 1.6f)

// Map: folders out to the right with their notes under them, the mind-map the app had.
// Columns are as wide as their longest label, and the rows are packed to the height of
// the page, so nothing overlaps at any zoom. Only used with MAP_NOTE_CAP dots.
private fun layoutMap(scene: Scene, mode: Int, width: Float, height: Float) {
    val nodes = scene.nodes
    val n = nodes.size
    if (n == 0) return
    val kids = Array(n) { ArrayList<Int>(2) }
    val parentOf = IntArray(n) { -1 }
    val roots = ArrayList<Int>()

    if (mode == MODE_NOTES) {
        val adj = Array(n) { ArrayList<Int>(2) }
        for (e in 0 until scene.edgeCount) {
            adj[scene.ea[e]].add(scene.eb[e])
            adj[scene.eb[e]].add(scene.ea[e])
        }
        val order = (0 until n).sortedByDescending { adj[it].size }
        val seen = BooleanArray(n)
        for (start in order) {
            if (seen[start]) continue
            seen[start] = true
            roots.add(start)
            val q = ArrayDeque<Int>()
            q.add(start)
            while (q.isNotEmpty()) {
                val cur = q.removeFirst()
                for (c in adj[cur]) {
                    if (seen[c]) continue
                    seen[c] = true
                    kids[cur].add(c)
                    parentOf[c] = cur
                    nodes[c].parent = cur
                    q.add(c)
                }
            }
        }
    } else {
        for (e in 0 until scene.edgeCount) {
            val a = scene.ea[e]
            val b = scene.eb[e]
            if (a == b || parentOf[a] != -1) continue
            kids[b].add(a)
            parentOf[a] = b
            nodes[a].parent = b
        }
        for (i in 0 until n) if (parentOf[i] == -1) roots.add(i)
    }

    // every branch keeps one colour, so a cluster reads as one thing
    val branch = arrayOfNulls<Color>(n)
    var bi = 0
    for (r in roots) {
        val c = FolderLight[bi % FolderLight.size]
        bi++
        val stack = ArrayDeque<Int>()
        stack.add(r)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            branch[cur] = c
            for (k in kids[cur]) stack.add(k)
        }
    }
    for (i in 0 until n) nodes[i].branch = branch[i]

    var slot = 0f
    var maxDepth = 0
    fun assign(i: Int, depth: Int) {
        nodes[i].depth = depth
        if (depth > maxDepth) maxDepth = depth
        val ch = kids[i]
        if (ch.isEmpty()) {
            nodes[i].slot = slot
            slot += 1f
        } else {
            for (c in ch) assign(c, depth + 1)
            var lo = Float.MAX_VALUE
            var hi = -Float.MAX_VALUE
            for (c in ch) {
                lo = min(lo, nodes[c].slot)
                hi = max(hi, nodes[c].slot)
            }
            nodes[i].slot = (lo + hi) / 2f
        }
    }
    for (r in roots) {
        assign(r, 0)
        slot += 0.5f
    }

    val depthW = FloatArray(maxDepth + 1)
    for (p in nodes) {
        val w = p.label.length * 6.4f
        if (w > depthW[p.depth]) depthW[p.depth] = w
    }
    val xs = FloatArray(maxDepth + 1)
    for (d in 1..maxDepth) xs[d] = xs[d - 1] + max(depthW[d - 1], 40f) + 46f
    fun availOf(d: Int) = max(depthW[d], 40f) + 46f

    val rows = max(slot, 1f)
    val worldW = xs[maxDepth] + availOf(maxDepth)
    val kEst = min(2f, (width - 40f) / max(80f, worldW))
    val rowH = max(22f, min(88f, (height - 130f) / max(1f, kEst * (rows - 0.3f))))

    fun place(i: Int) {
        val ch = kids[i]
        if (ch.isEmpty()) {
            nodes[i].y = nodes[i].slot * rowH
        } else {
            for (c in ch) place(c)
            var lo = Float.MAX_VALUE
            var hi = -Float.MAX_VALUE
            for (c in ch) {
                lo = min(lo, nodes[c].y)
                hi = max(hi, nodes[c].y)
            }
            nodes[i].y = (lo + hi) / 2f
        }
        nodes[i].x = xs[nodes[i].depth]
        nodes[i].avail = availOf(nodes[i].depth)
    }
    for (r in roots) place(r)

    var y0 = Float.MAX_VALUE
    var y1 = -Float.MAX_VALUE
    for (p in nodes) {
        y0 = min(y0, p.y)
        y1 = max(y1, p.y)
    }
    val mid = (y0 + y1) / 2f
    for (p in nodes) p.y -= mid
}

// after the layout, once: the lines and the folder squares in graph space, so that a
// frame draws them with a call each and builds nothing
private fun buildEdges(scene: Scene) {
    val e = scene.edgeCount
    val pts = FloatArray(e * 4)
    var o = 0
    for (i in 0 until e) {
        val a = scene.nodes[scene.ea[i]]
        val b = scene.nodes[scene.eb[i]]
        pts[o++] = a.x
        pts[o++] = a.y
        pts[o++] = b.x
        pts[o++] = b.y
    }
    scene.epts = pts
}

// ------------------------------------------------------------------ what you see

// pan and zoom: only these three numbers change while a finger moves, so the drawing
// is never rebuilt
private class GView(val k: Float = 1f, val dx: Float = 0f, val dy: Float = 0f)

// a hundred thousand dots need to be able to shrink to a tenth of their size and grow
// to four times it: that range is what makes one page hold both the whole vault and a
// readable handful of notes
private const val MIN_K = 0.02f
private const val MAX_K = 4f

private fun fitView(scene: Scene?, style: Int, w: Float, h: Float, lift: Float = 0f): GView {
    if (scene == null || scene.nodes.isEmpty() || w <= 0f || h <= 0f) return GView()
    var x0 = Float.MAX_VALUE
    var x1 = -Float.MAX_VALUE
    var y0 = Float.MAX_VALUE
    var y1 = -Float.MAX_VALUE
    for (p in scene.nodes) {
        x0 = min(x0, p.x)
        x1 = max(x1, p.x + if (style == STYLE_MAP) max(p.avail, 40f) else 0f)
        y0 = min(y0, p.y)
        y1 = max(y1, p.y)
    }
    val gw = max(x1 - x0, 40f)
    val gh = max(y1 - y0, 40f)
    val cap = if (style == STYLE_MAP) 2f else 1.6f
    val k = min(min((w - 90f) / gw, (h - 190f) / gh), cap).coerceIn(MIN_K, cap)
    // lift moves the picture up, for the footer line that sits under an opened folder
    return GView(k, -((x0 + x1) / 2f) * k, -((y0 + y1) / 2f) * k - lift)
}

// the dot under the finger; one pass over the dots, which is a millisecond even at a
// hundred thousand of them, and it only happens when a finger lifts
private fun pick(scene: Scene?, view: GView, at: Offset, w: Float, h: Float): GNode? {
    if (scene == null) return null
    val wx = (at.x - w / 2f - view.dx) / view.k
    val wy = (at.y - h / 2f - view.dy) / view.k
    var best: GNode? = null
    var bestD = Float.MAX_VALUE
    for (p in scene.nodes) {
        val d = hypot(p.x - wx, p.y - wy)
        val rad = max(p.r * 1.4f, 11f / view.k)
        if (d < rad && d < bestD) {
            bestD = d
            best = p
        }
    }
    return best
}

// a colour at part strength, for the picture that fades out under a focused folder
private fun fade(c: Color, alpha: Float): Color =
    if (alpha >= 0.999f) c else c.copy(alpha = c.alpha * alpha)

// Everything a frame reuses. The point buffer is grown to the number of dots that are
// on screen once and then refilled in place, so drawing a hundred thousand dots
// allocates nothing at all.
private class GPaint {
    var pts = FloatArray(0)
    val count = IntArray(SLOT_COUNT * SIZE_CLASSES)
    val start = IntArray(SLOT_COUNT * SIZE_CLASSES + 1)
    val fill = IntArray(SLOT_COUNT * SIZE_CLASSES)

    // stroke with a round cap turns a zero-length point into a dot: one of these paints
    // draws every note of one colour and size in a single call
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = LABEL_SIZE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = LABEL_SIZE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    // the boxes of the names already drawn this frame, so a crowded page does not print
    // one name over another. Four floats each, kept between frames.
    val boxL = FloatArray(LABEL_MAX)
    val boxT = FloatArray(LABEL_MAX)
    val boxR = FloatArray(LABEL_MAX)
    val boxB = FloatArray(LABEL_MAX)
}

// How much of the vault is drawn at the current zoom. At fit zoom the whole vault is
// thinned to about this many dots, so the picture reads as a field of separate points
// instead of a smear; every time the zoom doubles, four times as many are drawn, and at
// a comfortable zoom every note is on the page. A vault of a few thousand notes is never
// thinned at all.
private const val LOD_FAR_DOTS = 14000f
private const val LOD_MAX_STRIDE = 32

// the stride over the note list for this zoom: 1 when every dot can be drawn, larger
// when the picture would be too dense to read. It walks the list by index, so the sample
// is even and the same picture every frame - nothing shuffles when a finger moves.
private fun lodStride(scene: Scene, k: Float, w: Float, h: Float): Int {
    val n = scene.noteCount
    if (n <= LOD_FAR_DOTS.toInt()) return 1
    val spanXg = scene.spanX
    val spanYg = scene.spanY
    if (spanXg <= 0f || spanYg <= 0f) return 1
    // the zoom at which the whole picture fits the page
    val kFit = min((w - 90f) / spanXg, (h - 190f) / spanYg).coerceIn(0.0001f, 1.6f)
    val f = (k / kFit).coerceAtLeast(1f)
    val target = LOD_FAR_DOTS * f * f
    if (target >= n.toFloat()) return 1
    val s = ceil(n / target).toInt()
    return s.coerceIn(1, LOD_MAX_STRIDE)
}

// whether this note is one of the drawn ones at this stride. A plain "every nth" walk
// would carve visible arms out of a sunflower layout, so the choice is scrambled by a
// cheap hash of the index: even cover, no pattern, and the same every frame.
private fun lodKeep(i: Int, stride: Int): Boolean =
    stride <= 1 || ((i.toLong() * 2654435761L) ushr 9) % stride.toLong() == 0L

private fun DrawScope.drawDotsGraph(
    scene: Scene,
    view: GView,
    dark: Boolean,
    fg: Color,
    selected: GNode?,
    gp: GPaint,
    alpha: Float,
    quiet: Boolean = false
) {
    val w = size.width
    val h = size.height
    val k = view.k
    val cx = w / 2f + view.dx
    val cy = h / 2f + view.dy
    val canvas = drawContext.canvas.nativeCanvas
    val margin = 40f

    // the size of the picture, once, then the stride this zoom calls for
    if (scene.spanX < 0f) {
        var loX = Float.MAX_VALUE
        var hiX = -Float.MAX_VALUE
        var loY = Float.MAX_VALUE
        var hiY = -Float.MAX_VALUE
        for (p in scene.nodes) {
            if (p.x < loX) loX = p.x
            if (p.x > hiX) hiX = p.x
            if (p.y < loY) loY = p.y
            if (p.y > hiY) hiY = p.y
        }
        scene.spanX = max(hiX - loX, 40f)
        scene.spanY = max(hiY - loY, 40f)
    }
    val stride = lodStride(scene, k, w, h)
    val lineDim = if (stride <= 1) 1f else 1f / sqrt(stride.toFloat())

    // the lines: one call for the whole vault, in graph space, so the frame does not
    // build a second array for them. At fit zoom they are a faint web under the dust and
    // they come up to full strength as the dots separate; at LINE_ALPHA 0f none are drawn
    // at all, which is the cleanest far view of the lot.
    if (!quiet && LINE_ALPHA > 0f && scene.epts.isNotEmpty()) {
        val lineT = LINE_FLOOR + (1f - LINE_FLOOR) * (k / LINE_K_FULL).coerceIn(0f, 1f)
        val lineA = LINE_ALPHA * lineT * alpha * (if (dark) 1f else 0.8f) * lineDim
        gp.linePaint.color = fg.copy(alpha = lineA).toArgb()
        gp.linePaint.strokeWidth = LINE_W_PX / k
        withTransform({
            translate(cx, cy)
            scale(k, k, Offset.Zero)
        }) {
            canvas.drawLines(scene.epts, 0, scene.epts.size, gp.linePaint)
        }
    }

    // pass one: how many dots land in each colour and size bucket on this screen
    val cnt = gp.count
    cnt.fill(0)
    var visible = 0
    var ni = 0
    for (p in scene.nodes) {
        if (p.folder) continue
        val keep = lodKeep(ni, stride)
        ni++
        if (!keep) continue
        val sx = cx + p.x * k
        if (sx < -margin || sx > w + margin) continue
        val sy = cy + p.y * k
        if (sy < -margin || sy > h + margin) continue
        cnt[p.ink * SIZE_CLASSES + sizeClass(p.r)] += 1
        visible += 1
    }

    if (gp.pts.size < visible * 2) gp.pts = FloatArray(visible * 2)

    // where each bucket starts, then the same walk again to fill it: two passes over
    // the dots and not one object created
    var acc = 0
    for (b in 0 until SLOT_COUNT * SIZE_CLASSES) {
        gp.start[b] = acc
        acc += cnt[b]
    }
    gp.start[SLOT_COUNT * SIZE_CLASSES] = acc
    val fill = gp.fill
    fill.fill(0)
    val pts = gp.pts
    ni = 0
    for (p in scene.nodes) {
        if (p.folder) continue
        val keep = lodKeep(ni, stride)
        ni++
        if (!keep) continue
        val sx = cx + p.x * k
        if (sx < -margin || sx > w + margin) continue
        val sy = cy + p.y * k
        if (sy < -margin || sy > h + margin) continue
        val b = p.ink * SIZE_CLASSES + sizeClass(p.r)
        val o = (gp.start[b] + fill[b]) * 2
        fill[b] += 1
        pts[o] = sx
        pts[o + 1] = sy
    }

    // one draw call per colour and size, and never a dot smaller than MIN_DOT_PX
    for (b in 0 until SLOT_COUNT * SIZE_CLASSES) {
        val n = cnt[b]
        if (n == 0) continue
        val slot = b / SIZE_CLASSES
        val sc = b % SIZE_CLASSES
        gp.dotPaint.color = fade(slotColor(slot, dark), alpha).toArgb()
        gp.dotPaint.strokeWidth = (SIZE_R[sc] * 2f * k * DOT_SCALE).coerceIn(MIN_DOT_PX, MAX_DOT_PX)
        canvas.drawPoints(pts, gp.start[b] * 2, n * 2, gp.dotPaint)
    }

    // the folders over the dots: the landmarks of the picture, so they sit on top. They
    // scale with the zoom, but keep a floor of their own: at fit zoom a folder square at
    // the same weight as a dot would not read as a landmark at all.
    for (p in scene.nodes) {
        if (!p.folder) continue
        val sx = cx + p.x * k
        val sy = cy + p.y * k
        if (sx < -margin || sx > w + margin) continue
        if (sy < -margin || sy > h + margin) continue
        val side = max(p.r * 2f * k, FOLDER_MIN_PX)
        drawRoundRect(
            color = fade(p.color, alpha),
            topLeft = Offset(sx - side / 2f, sy - side / 2f),
            size = androidx.compose.ui.geometry.Size(side, side),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(side * 0.3f)
        )
    }

    if (selected != null) {
        val sx = cx + selected.x * k
        val sy = cy + selected.y * k
        val r = max(selected.r * k, MIN_DOT_PX)
        if (selected.folder) {
            drawRoundRect(
                color = fade(lighten(selected.color, 0.45f), alpha),
                topLeft = Offset(sx - r, sy - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.6f)
            )
        } else {
            drawCircle(fade(lighten(selected.color, 0.45f), alpha), radius = r, center = Offset(sx, sy))
        }
        drawCircle(
            (if (dark) Color.White else Color.Black).copy(alpha = (if (dark) 0.85f else 0.55f) * alpha),
            radius = r + 3.5f,
            center = Offset(sx, sy),
            style = Stroke(width = 1.6f)
        )
    }

    // names. Below the first threshold nothing is drawn and no string is touched; above
    // it they fade in as the dots grow, folders first because they are the landmarks.
    if (quiet || k < LABEL_K_FOLDER) return
    val noteT = ((k - LABEL_K_NOTE) / (LABEL_K_FULL - LABEL_K_NOTE)).coerceIn(0f, 1f)
    val folderT = ((k - LABEL_K_FOLDER) / (LABEL_K_FULL - LABEL_K_FOLDER)).coerceIn(0f, 1f)
    val ink = if (dark) Color(0xFFE2ECF8) else Color(0xFF18263A)
    gp.boldPaint.color = ink.copy(alpha = 0.98f * folderT * alpha).toArgb()
    gp.textPaint.color = ink.copy(alpha = 0.95f * noteT * alpha).toArgb()
    var boxes = 0
    var drawn = 0
    for (p in scene.nodes) {
        if (drawn >= LABEL_MAX) break
        val isFolder = p.folder
        if (isFolder) {
            if (folderT <= 0f) continue
        } else {
            if (noteT <= 0f) continue
        }
        if (p.label.isEmpty()) continue
        val sx = cx + p.x * k
        if (sx < -60f || sx > w + 60f) continue
        val sy = cy + p.y * k + max(p.r * k, MIN_DOT_PX) + (if (isFolder) 12f else 10f)
        if (sy < -20f || sy > h + 20f) continue
        val half = p.labelW / 2f
        val l = sx - half
        val r = sx + half
        if (r < 4f || l > w - 4f) continue
        var hit = false
        for (i in 0 until boxes) {
            if (l < gp.boxR[i] && r > gp.boxL[i] && sy - 11f < gp.boxB[i] && sy + 3f > gp.boxT[i]) {
                hit = true
                break
            }
        }
        if (hit) continue
        if (boxes < LABEL_MAX) {
            gp.boxL[boxes] = l
            gp.boxR[boxes] = r
            gp.boxT[boxes] = sy - 11f
            gp.boxB[boxes] = sy + 3f
            boxes++
        }
        canvas.drawText(p.label, sx, sy, if (isFolder) gp.boldPaint else gp.textPaint)
        drawn++
    }
}

private fun DrawScope.drawMapGraph(
    scene: Scene,
    view: GView,
    dark: Boolean,
    fg: Color,
    selected: GNode?,
    paint: Paint,
    alpha: Float,
    quiet: Boolean = false
) {
    val w = size.width
    val h = size.height
    val k = view.k
    val cx = w / 2f + view.dx
    val cy = h / 2f + view.dy

    // a branch keeps one colour and curves into the next column
    if (!quiet) {
        for (i in 0 until scene.edgeCount) {
            val p = scene.nodes[scene.ea[i]]
            val parent = scene.nodes[scene.eb[i]]
            val path = Path()
            val mx = (cx + parent.x * k + cx + p.x * k) / 2f
            path.moveTo(cx + parent.x * k, cy + parent.y * k)
            path.cubicTo(mx, cy + parent.y * k, mx, cy + p.y * k, cx + p.x * k, cy + p.y * k)
            drawPath(
                path,
                color = (p.branch ?: fg).copy(alpha = (if (dark) 0.55f else 0.45f) * alpha),
                style = Stroke(width = 1.3f)
            )
        }
    }

    for (p in scene.nodes) {
        val r = if (p.kids.isEmpty()) 3.4f else 4.6f
        val c = if (p == selected) lighten(p.branch ?: p.color, 0.4f) else (p.branch ?: p.color)
        val sx = cx + p.x * k
        val sy = cy + p.y * k
        if (p.folder) {
            val side = r * 2.15f
            drawRoundRect(
                color = fade(c, alpha),
                topLeft = Offset(sx - side / 2f, sy - side / 2f),
                size = androidx.compose.ui.geometry.Size(side, side),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(side * 0.3f)
            )
        } else {
            drawCircle(fade(c, alpha), radius = r, center = Offset(sx, sy))
        }
    }

    if (quiet) return

    // names, constant size on screen, cut to their own column
    paint.textSize = 12f
    val canvas = drawContext.canvas.nativeCanvas
    for (p in scene.nodes) {
        if (p.label.isEmpty()) continue
        val bold = p.folder || p.kids.isEmpty()
        paint.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        paint.color = fade(
            if (bold) (if (dark) Color(0xFFE8F0FA) else Color(0xFF16233A)) else (p.branch ?: fg),
            alpha
        ).toArgb()
        val sx = cx + p.x * k
        val sy = cy + p.y * k
        if (sx < -80f || sx > w + 80f || sy < -20f || sy > h + 20f) continue
        val room = max(40f, p.avail * k - 18f)
        var text = p.label
        while (text.length > 1 && paint.measureText(text + "\u2026") > room) text = text.substring(0, text.length - 1)
        if (text.length < p.label.length) text += "\u2026"
        canvas.drawText(text, sx + 9.5f, sy + 4f, paint)
    }
}

// ------------------------------------------------------------------- the page

private fun labelPaint(color: Color): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color.toArgb()
    textSize = 12f
    typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
}

@Composable
private fun Segment(labels: List<String>, selected: Int, fg: Color, accent: Color, surface: Color, onPick: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(surface).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        labels.forEachIndexed { i, name ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                    .background(if (on) accent.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onPick(i) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    name,
                    color = if (on) accent else fg.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

// how many of one folder's notes the folder view will hold. A folder with more than
// this says so in its footer rather than quietly stopping.
private const val FOCUS_CAP = 20000

@Composable
internal fun GraphV2(
    store: Store,
    folders: List<Folder>,
    refreshKey: Int,
    dark: Boolean,
    fg: Color,
    muted: Color,
    onOpenNote: (Note) -> Unit,
    // kept in the signature so MainActivity's call does not change: a folder tap now
    // opens that folder inside this page instead of leaving it
    onOpenFolder: (Folder) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("inkless_ui", Context.MODE_PRIVATE) }
    var mode by remember { mutableStateOf(prefs.getInt("graph_mode", MODE_BOTH).coerceIn(0, 2)) }
    var style by remember { mutableStateOf(prefs.getInt("graph_style", STYLE_DOTS).coerceIn(0, 1)) }
    var options by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(true) }

    var data by remember { mutableStateOf<GData?>(null) }
    var scene by remember { mutableStateOf<Scene?>(null) }
    var view by remember { mutableStateOf(GView()) }
    var selected by remember { mutableStateOf<GNode?>(null) }
    var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    // the one folder the page is looking into, and the picture built for it
    var focusId by remember { mutableStateOf(0L) }
    var focusName by remember { mutableStateOf("") }
    var focusScene by remember { mutableStateOf<Scene?>(null) }
    var savedView by remember { mutableStateOf<GView?>(null) }
    var focusHint by remember { mutableStateOf(false) }
    val focusCache = remember { HashMap<String, Scene>() }
    val focusFade = remember { Animatable(0f) }
    val gp = remember { GPaint() }

    val parents = remember(refreshKey) { readParents(context) }
    val surface = if (dark) Color(0xFF1C1D22) else Color.White
    val mapPaint = remember { labelPaint(Color.White) }

    // the notes, once per change to the database: five columns each, no bodies
    LaunchedEffect(refreshKey, folders.size) {
        val app = context.applicationContext
        data = withContext(Dispatchers.IO) { loadGraph(store, app, folders) }
    }

    // the picture: built when the data, the setting or the page size changes, on a
    // background thread, and then left alone. Moving the view never touches it.
    LaunchedEffect(data, mode, style, box, dark) {
        val d = data ?: return@LaunchedEffect
        if (box.width <= 0 || box.height <= 0) return@LaunchedEffect
        val w = box.width.toFloat()
        val h = box.height.toFloat()
        val limit = if (style == STYLE_MAP) MAP_NOTE_CAP else Int.MAX_VALUE
        val built = withContext(Dispatchers.Default) {
            val s = buildScene(d, mode, parents, dark, limit)
            if (style == STYLE_MAP) layoutMap(s, mode, w, h)
            else if (s.nodes.size <= FORCE_MAX_NODES) layoutDots(s)
            else layoutClustered(s, w, h)
            buildEdges(s)
            s
        }
        scene = built
        // a folder is open: the picture underneath is rebuilt, but the finger keeps the
        // view it had, so the focused folder does not jump under it
        if (focusId == 0L) {
            view = fitView(built, style, w, h)
            selected = null
        }
    }

    LaunchedEffect(Unit) {
        delay(4200)
        hint = false
    }

    // focus: that one folder's own notes, read and laid out off the main thread, then
    // kept. Going back into the same folder is a cache hit, so it is instant.
    LaunchedEffect(focusId, mode, style, box, dark, refreshKey) {
        val fid = focusId
        if (fid == 0L) {
            focusScene = null
            return@LaunchedEffect
        }
        if (box.width <= 0 || box.height <= 0) return@LaunchedEffect
        val w = box.width.toFloat()
        val h = box.height.toFloat()
        val key = "$fid|$mode|$style|$dark|$refreshKey|${box.width}x${box.height}"
        val lift = h * 0.09f
        val ready = focusCache[key]
        if (ready != null) {
            focusScene = ready
            view = fitView(ready, style, w, h, lift)
            return@LaunchedEffect
        }
        // the folder was deleted between the tap and the read: nothing to focus
        val folder = folders.firstOrNull { it.id == fid }
        if (folder == null) {
            focusId = 0L
            return@LaunchedEffect
        }
        // the folder's own notes and its real size, read off the main thread
        val read = withContext(Dispatchers.IO) {
            try {
                val rows = store.graphNotesInFolder(fid, FOCUS_CAP + 1)
                rows to store.count("", fid)
            } catch (e: Exception) {
                emptyList<GraphNote>() to 0
            }
        }
        val rows = read.first
        val notes = if (rows.size > FOCUS_CAP) rows.subList(0, FOCUS_CAP) else rows
        val total = max(read.second, notes.size)
        val built = withContext(Dispatchers.Default) {
            val s = buildFocusScene(folder, notes, total, dark)
            if (style == STYLE_MAP) layoutMap(s, MODE_BOTH, w, h)
            else layoutClustered(s, 0f, 0f, focusStretch(w, h))
            buildEdges(s)
            s
        }
        focusName = folder.name.ifBlank { "Folder" }
        if (focusCache.size > 8) focusCache.clear()
        focusCache[key] = built
        focusScene = built
        view = fitView(built, style, w, h, lift)
    }

    // the folder's picture arrives and the rest of the graph fades out from under it;
    // leaving is immediate, because the view it had was kept
    LaunchedEffect(focusId, focusScene) {
        if (focusId != 0L && focusScene != null) focusFade.animateTo(1f, tween(220))
        else focusFade.snapTo(0f)
    }
    val focusT = focusFade.value

    LaunchedEffect(focusId) {
        if (focusId == 0L) return@LaunchedEffect
        focusHint = true
        delay(2600)
        focusHint = false
    }

    fun enterFocus(node: GNode) {
        if (focusId == node.key) return
        savedView = view
        focusName = node.label
        focusScene = null
        selected = null
        options = false
        focusId = node.key
    }

    fun exitFocus() {
        if (focusId == 0L) return
        focusId = 0L
        focusScene = null
        selected = null
        view = savedView ?: fitView(scene, style, box.width.toFloat(), box.height.toFloat())
    }

    // the graph holds titles, not notes: the whole note is read when one is opened, so
    // the editor always gets the text and a save can never write an empty body
    fun openNoteById(id: Long) {
        scope.launch {
            val full = withContext(Dispatchers.IO) {
                try {
                    store.awaitWrites()
                    store.getNote(id)
                } catch (e: Exception) {
                    null
                }
            }
            if (full != null) onOpenNote(full)
        }
    }

    fun onTapGraph(at: Offset, w: Float, h: Float) {
        val act = if (focusId != 0L) focusScene else scene
        if (act == null) return
        val hit = pick(act, view, at, w, h)
        if (hit == null) {
            if (focusId != 0L) exitFocus()
            return
        }
        selected = hit
        if (hit.folder) {
            // a folder opens itself here instead of leaving the page
            if (focusId == 0L) enterFocus(hit)
        } else {
            openNoteById(hit.key)
        }
    }

    // the system back gesture leaves the folder before it leaves the page
    BackHandler(enabled = focusId != 0L) { exitFocus() }

    val lineColor = if (dark) Color(0xFFECEEF2) else Color(0xFF1A1C1F)
    // what the finger and the footer work on: the folder when one is open, else the page
    val active = if (focusId != 0L) focusScene else scene
    // worked out once per change, not once per frame: counting a hundred thousand dots
    // on every gesture frame would cost more than drawing them
    val headerLine = remember(active, mode, focusId, focusName, folders.size) {
        val drawn = active?.noteCount ?: 0
        when {
            focusId != 0L -> if (active == null) "Opening $focusName\u2026" else "$focusName \u00b7 $drawn notes"
            mode == MODE_FOLDERS -> "${folders.size} folders"
            mode == MODE_NOTES -> "$drawn notes linked"
            else -> "$drawn notes in ${folders.size} folders"
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Graph", color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text(headerLine, color = muted, fontSize = 12.sp)
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(surface)
                    .semantics { contentDescription = "Graph options" }
                    .clickable { options = !options },
                contentAlignment = Alignment.Center
            ) { OptionsIcon(if (options) GRAPH_BLUE else fg) }
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { box = it }
                    .pointerInput(active, style, focusId) {
                        detectTapGestures(
                            onDoubleTap = {
                                val act = if (focusId != 0L) focusScene else scene
                                val hh = box.height.toFloat()
                                val lift = if (focusId != 0L) hh * 0.09f else 0f
                                view = fitView(act, style, box.width.toFloat(), hh, lift)
                            },
                            onTap = { at ->
                                onTapGraph(at, box.width.toFloat(), box.height.toFloat())
                            }
                        )
                    }
                    .pointerInput(active) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val k2 = (view.k * zoom).coerceIn(MIN_K, MAX_K)
                            val cx = centroid.x - box.width / 2f
                            val cy = centroid.y - box.height / 2f
                            val wx = (cx - view.dx) / view.k
                            val wy = (cy - view.dy) / view.k
                            view = GView(k2, cx - wx * k2 + pan.x, cy - wy * k2 + pan.y)
                        }
                    }
            ) {
                val s = scene
                val fs = focusScene
                val f = focusT
                // a folder is open and its picture is ready: the rest of the graph fades
                // out from under it, and is then not drawn at all
                if (fs != null && f > 0.001f) {
                    if (s != null && s.nodes.isNotEmpty() && f < 0.999f) {
                        val gv = savedView ?: view
                        if (style == STYLE_MAP) {
                            drawMapGraph(s, gv, dark, lineColor, selected, mapPaint, 1f - f, f > 0.05f)
                        } else {
                            drawDotsGraph(s, gv, dark, lineColor, selected, gp, 1f - f, f > 0.05f)
                        }
                    }
                    if (style == STYLE_MAP) drawMapGraph(fs, view, dark, lineColor, selected, mapPaint, f)
                    else drawDotsGraph(fs, view, dark, lineColor, selected, gp, f)
                    return@Canvas
                }
                if (s == null || s.nodes.isEmpty()) {
                    gp.boldPaint.textSize = 13f
                    gp.boldPaint.color = (if (dark) Color(0xFF9AA3AD) else Color(0xFF5F6368)).toArgb()
                    val msg = s?.empty ?: "Reading your notes"
                    drawContext.canvas.nativeCanvas.drawText(msg, size.width / 2f, size.height / 2f, gp.boldPaint)
                    gp.boldPaint.textSize = LABEL_SIZE
                    return@Canvas
                }
                if (style == STYLE_MAP) drawMapGraph(s, view, dark, lineColor, selected, mapPaint, 1f)
                else drawDotsGraph(s, view, dark, lineColor, selected, gp, 1f)
            }

            // one small button's worth of settings, as before: what to show, and how
            androidx.compose.animation.AnimatedVisibility(
                visible = options,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 14.dp),
                enter = fadeIn(tween(140)),
                exit = fadeOut(tween(120))
            ) {
                Column(
                    Modifier.width(232.dp).shadow(10.dp, RoundedCornerShape(18.dp))
                        .clip(RoundedCornerShape(18.dp)).background(surface)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text("SHOW", color = muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Segment(listOf("Folders", "Notes", "Both"), mode, fg, GRAPH_BLUE, if (dark) Color(0xFF111216) else Color(0xFFF2F4F7)) {
                        mode = it
                        prefs.edit().putInt("graph_mode", it).apply()
                        options = false
                    }
                    Text("STYLE", color = muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Segment(listOf("Dots", "Map"), style, fg, GRAPH_BLUE, if (dark) Color(0xFF111216) else Color(0xFFF2F4F7)) {
                        style = it
                        prefs.edit().putInt("graph_style", it).apply()
                        options = false
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.5.dp)).background(muted))
                        Text("folder", color = muted, fontSize = 10.sp)
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.size(9.dp).clip(CircleShape).background(muted))
                        Text("note", color = muted, fontSize = 10.sp)
                    }
                }
            }

            val hintShown =
                if (focusId != 0L) focusHint else hint && (scene?.nodes?.isNotEmpty() == true)

            androidx.compose.animation.AnimatedVisibility(
                visible = hintShown,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 104.dp),
                enter = fadeIn(tween(300)),
                exit = fadeOut(tween(500))
            ) {
                Text(
                    if (focusId != 0L) "Tap empty space to go back"
                    else "Pinch to zoom \u00b7 drag to move \u00b7 tap a folder for its notes",
                    color = muted, fontSize = 11.sp,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp))
                        .background(surface.copy(alpha = 0.9f))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            // the count sits clear of the hint when the hint is on screen, so the two
            // never print over each other on a narrow phone
            val cap = active?.caption ?: ""
            if (cap.isNotEmpty()) {
                Text(
                    cap, color = muted, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(start = 18.dp, bottom = if (hintShown) 150.dp else 108.dp)
                )
            }
        }
    }
}

@Composable
private fun OptionsIcon(tint: Color) {
    val path = remember {
        PathParser().parsePathString(
            "M4.6 8.4h8.2M17.2 8.4h2.2M4.6 15.6h2.2M11.2 15.6h8.2"
        ).toPath()
    }
    Canvas(Modifier.size(20.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            drawPath(path, tint, style = Stroke(1.9f))
            drawCircle(tint, 2.2f, Offset(15f, 8.4f))
            drawCircle(tint, 2.2f, Offset(9f, 15.6f))
        }
    }
}
