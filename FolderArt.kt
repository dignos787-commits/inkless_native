package inkless.pilot
// FOLDER ART: each folder tile is drawn once into a small bitmap and kept, so the
// folders row can come back on screen by copying pictures instead of drawing a dozen
// tiles again: no emoji text layout and no clip layers per tile.
// The drawing below is the same drawing the tile used to do live, at the same size.
// The one difference: the emoji that shows through the pocket is a flat translucent
// copy instead of a blurred one. The blur cost a pixel pass per tile for a hint that
// is read as "there is something in the pocket", not as a picture.

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal object FolderArt {

    // how strongly the emoji shows through the pocket. The blurred copy used to be laid
    // on at this same strength; a flat copy at the same number reads a little darker,
    // so this is the one value to move if the pocket looks too strong.
    private const val POCKET_ALPHA = 0.55f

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

        val w = side.toFloat()
        val art = ImageBitmap(side, side)
        CanvasDrawScope().draw(density, direction, Canvas(art), Size(w, w)) {
            clipPath(roundedSquare(w, 24.dp.toPx())) {
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(lighten(back, 0.28f), back)),
                    cornerRadius = CornerRadius(w * 0.26f)
                )
                // the top half of the emoji, standing above the pocket
                clipPath(abovePocketPath(w, w)) {
                    drawText(layout, color = emojiColor, topLeft = Offset(x, y))
                }
                drawPath(
                    pocketPath(w, w),
                    Brush.verticalGradient(listOf(lighten(back, 0.42f), lighten(back, 0.22f)))
                )
                // the same emoji, same place, seen through the pocket: one flat
                // translucent copy. No blur pass, no second bitmap.
                clipPath(pocketPath(w, w)) {
                    drawText(layout, color = emojiColor, topLeft = Offset(x, y), alpha = POCKET_ALPHA)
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
}
