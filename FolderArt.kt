package inkless.pilot
// FOLDER ART: each folder tile is drawn once into a small bitmap and kept, so the
// folders row can come back on screen by copying pictures instead of drawing a dozen
// tiles again: no emoji text layout, no clip layers and no blur effect per tile.
// The drawing below is the same drawing the tile used to do live, at the same size.

import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

internal object FolderArt {

    // a tile is about 340x340 on a 4x screen, so this holds ten or so tiles: the row
    // that is on screen stays, and the oldest is dropped instead of growing for ever
    private const val MAX_BYTES = 4 * 1024 * 1024
    private var bytes = 0

    private val cache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
            if (size <= 4 || bytes <= MAX_BYTES) return false
            eldest?.value?.let { bytes -= it.width * it.height * 4 }
            return true
        }
    }

    /**
     * The finished tile for one folder at one size, from memory when it was drawn
     * before. Called from composition, so a folder that comes back on screen costs a
     * map lookup instead of a redraw.
     */
    fun tile(
        measurer: TextMeasurer,
        emojiStyle: TextStyle,
        emojiColor: Color,
        emoji: String,
        colorIndex: Int,
        sidePx: Int,
        density: Density,
        direction: LayoutDirection
    ): ImageBitmap {
        val side = sidePx.coerceAtLeast(1)
        val key = colorIndex.toString() + '|' + emoji + '|' + side + '|' +
            (density.fontScale * 100f).roundToInt() + '|' + emojiColor.value
        cache[key]?.let { return it }
        val art = render(measurer, emojiStyle, emojiColor, emoji, colorIndex, side, density, direction)
        cache[key] = art
        bytes += art.width * art.height * 4
        return art
    }

    private fun render(
        measurer: TextMeasurer,
        emojiStyle: TextStyle,
        emojiColor: Color,
        emoji: String,
        colorIndex: Int,
        side: Int,
        density: Density,
        direction: LayoutDirection
    ): ImageBitmap {
        val count = FolderLight.size
        val back = FolderLight[((colorIndex % count) + count) % count]
        val layout = measurer.measure(
            text = AnnotatedString(emoji),
            style = emojiStyle,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = Int.MAX_VALUE,
            constraints = Constraints(maxWidth = side)
        )
        // the placement iconOffset() used to make: centred across, a tenth of the tile
        // above the middle
        val x = ((side - layout.size.width) / 2).toFloat()
        val y = ((side - layout.size.height) / 2 - (side * 0.10f).roundToInt()).toFloat()

        // the pocket shows the same emoji blurred (3.dp before). It is blurred once
        // here, into a small bitmap the size of the emoji plus its soft edge, and the
        // result is reused with every tile that has this emoji at this size.
        val sigma = with(density) { 3.dp.toPx() }
        val pad = ceil(sigma * 2f).toInt() + 1
        val blurred = blurEmoji(layout, emojiColor, pad, sigma, density, direction)

        val w = side.toFloat()
        val art = ImageBitmap(side, side)
        CanvasDrawScope().draw(density, direction, Canvas(art), Size(w, w)) {
            clipPath(roundedSquare(w, 24.dp.toPx())) {
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(lighten(back, 0.28f), back)),
                    cornerRadius = CornerRadius(w * 0.26f)
                )
                clipPath(abovePocketPath(w, w)) {
                    drawText(layout, color = emojiColor, topLeft = Offset(x, y))
                }
                drawPath(
                    pocketPath(w, w),
                    Brush.verticalGradient(listOf(lighten(back, 0.42f), lighten(back, 0.22f)))
                )
                clipPath(pocketPath(w, w)) {
                    drawImage(
                        image = blurred,
                        dstOffset = IntOffset((x - pad).roundToInt(), (y - pad).roundToInt()),
                        alpha = 0.55f
                    )
                }
            }
        }
        return art
    }

    private fun roundedSquare(side: Float, radius: Float) = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(0f, 0f, side, side, CornerRadius(radius, radius))
        )
    }

    /** The emoji on its own, soft edged, in a bitmap just big enough to hold the blur. */
    private fun blurEmoji(
        layout: TextLayoutResult,
        emojiColor: Color,
        pad: Int,
        sigma: Float,
        density: Density,
        direction: LayoutDirection
    ): ImageBitmap {
        val w = layout.size.width + pad * 2
        val h = layout.size.height + pad * 2
        if (w <= 0 || h <= 0) return ImageBitmap(1, 1)
        val raw = ImageBitmap(w, h)
        CanvasDrawScope().draw(density, direction, Canvas(raw), Size(w.toFloat(), h.toFloat())) {
            drawText(layout, color = emojiColor, topLeft = Offset(pad.toFloat(), pad.toFloat()))
        }
        val radius = sigma.roundToInt().coerceAtLeast(1)
        return blur(raw, radius)
    }

    private fun blur(src: ImageBitmap, radius: Int): ImageBitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.asAndroidBitmap().getPixels(px, 0, w, 0, 0, w, h)
        val out = blurPixels(px, w, h, radius)
        val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        dst.setPixels(out, 0, w, 0, 0, w, h)
        return dst.asImageBitmap()
    }

    // three box passes each way, on premultiplied colour, which is what a gaussian
    // blur of the same radius looks like. Worked out once per emoji and size.
    private fun blurPixels(px: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val n = w * h
        var a = IntArray(n * 4)
        for (i in 0 until n) {
            val p = px[i]
            val al = (p ushr 24) and 0xFF
            a[i * 4] = ((p shr 16) and 0xFF) * al / 255
            a[i * 4 + 1] = ((p shr 8) and 0xFF) * al / 255
            a[i * 4 + 2] = (p and 0xFF) * al / 255
            a[i * 4 + 3] = al
        }
        var b = IntArray(n * 4)
        repeat(3) {
            pass(a, b, w, h, radius, true)
            pass(b, a, w, h, radius, false)
        }
        val out = IntArray(n)
        for (i in 0 until n) {
            val al = a[i * 4 + 3]
            if (al <= 0) continue
            val r = (a[i * 4] * 255 / al).coerceIn(0, 255)
            val g = (a[i * 4 + 1] * 255 / al).coerceIn(0, 255)
            val bl = (a[i * 4 + 2] * 255 / al).coerceIn(0, 255)
            out[i] = (al shl 24) or (r shl 16) or (g shl 8) or bl
        }
        return out
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int, across: Boolean) {
        val outer = if (across) h else w
        val inner = if (across) w else h
        val r = radius.coerceIn(1, (inner - 1).coerceAtLeast(1))
        val span = r * 2 + 1
        for (o in 0 until outer) {
            var s0 = 0
            var s1 = 0
            var s2 = 0
            var s3 = 0
            for (k in 0..r) {
                val i = index(if (across) k else o, if (across) o else k, w) * 4
                s0 += src[i]; s1 += src[i + 1]; s2 += src[i + 2]; s3 += src[i + 3]
            }
            for (i in 0 until inner) {
                val d = index(if (across) i else o, if (across) o else i, w) * 4
                dst[d] = s0 / span
                dst[d + 1] = s1 / span
                dst[d + 2] = s2 / span
                dst[d + 3] = s3 / span
                val add = i + r + 1
                if (add < inner) {
                    val ai = index(if (across) add else o, if (across) o else add, w) * 4
                    s0 += src[ai]; s1 += src[ai + 1]; s2 += src[ai + 2]; s3 += src[ai + 3]
                }
                val drop = i - r
                if (drop >= 0) {
                    val di = index(if (across) drop else o, if (across) o else drop, w) * 4
                    s0 -= src[di]; s1 -= src[di + 1]; s2 -= src[di + 2]; s3 -= src[di + 3]
                }
            }
        }
    }

    private fun index(x: Int, y: Int, w: Int) = y * w + x
}
