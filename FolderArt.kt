package inkless.pilot
// FOLDER ART: each folder tile is drawn once into a small bitmap and kept, so the
// folders row can come back on screen by copying pictures instead of drawing a dozen
// tiles again. The picture holds the whole tile, its name and its note count, so
// coming back to the row lays out no text at all: one drawImage per folder.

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

    // a tile is about 230x370 on a 2.6x screen, so this holds sixteen of them: a whole
    // visible row of twelve stays, and the oldest is dropped instead of growing for ever
    private const val MAX_BYTES = 6 * 1024 * 1024
    private var bytes = 0

    private val cache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
            if (size <= 4 || bytes <= MAX_BYTES) return false
            eldest?.value?.let { bytes -= it.width * it.height * 4 }
            return true
        }
    }

    /** How tall the tile is for a given square, in pixels: square, gap, name, count. */
    fun tileHeight(measurer: TextMeasurer, nameStyle: TextStyle, countStyle: TextStyle, sidePx: Int, gapPx: Int): Int {
        val side = sidePx.coerceAtLeast(1)
        val nameH = measurer.measure(
            text = AnnotatedString("Ag"),
            style = nameStyle,
            overflow = TextOverflow.Ellipsis,
            softWrap = true,
            maxLines = 1,
            constraints = Constraints(maxWidth = side)
        ).size.height
        val countH = measurer.measure(
            text = AnnotatedString("0"),
            style = countStyle,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = 1,
            constraints = Constraints(maxWidth = side)
        ).size.height
        return side + gapPx + nameH + countH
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
        nameStyle: TextStyle,
        countStyle: TextStyle,
        nameColor: Color,
        countColor: Color,
        emoji: String,
        name: String,
        count: Int,
        colorIndex: Int,
        sidePx: Int,
        gapPx: Int,
        density: Density,
        direction: LayoutDirection
    ): ImageBitmap {
        val side = sidePx.coerceAtLeast(1)
        val key = colorIndex.toString() + '|' + emoji + '|' + name + '|' + count + '|' + side + '|' + gapPx + '|' +
            (density.fontScale * 100f).roundToInt() + '|' + emojiColor.value + '|' + nameColor.value + '|' + countColor.value
        cache[key]?.let { return it }
        val art = render(
            measurer, emojiStyle, emojiColor, nameStyle, countStyle, nameColor, countColor,
            emoji, name, count, colorIndex, side, gapPx, density, direction
        )
        cache[key] = art
        bytes += art.width * art.height * 4
        return art
    }

    private fun render(
        measurer: TextMeasurer,
        emojiStyle: TextStyle,
        emojiColor: Color,
        nameStyle: TextStyle,
        countStyle: TextStyle,
        nameColor: Color,
        countColor: Color,
        emoji: String,
        name: String,
        count: Int,
        colorIndex: Int,
        side: Int,
        gapPx: Int,
        density: Density,
        direction: LayoutDirection
    ): ImageBitmap {
        val colors = FolderLight.size
        val back = FolderLight[((colorIndex % colors) + colors) % colors]

        val emojiLayout = measurer.measure(
            text = AnnotatedString(emoji),
            style = emojiStyle,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = Int.MAX_VALUE,
            constraints = Constraints(maxWidth = side)
        )
        // the placement iconOffset() used to make: centred across, a tenth of the tile
        // above the middle
        val ex = ((side - emojiLayout.size.width) / 2).toFloat()
        val ey = ((side - emojiLayout.size.height) / 2 - (side * 0.10f).roundToInt()).toFloat()

        // the two lines under the square, measured exactly as the Text composables that
        // used to sit there measured them: same style, same one line, same ellipsis on
        // the name, same clip on the count
        val nameLayout = measurer.measure(
            text = AnnotatedString(if (name.isEmpty()) " " else name),
            style = nameStyle,
            overflow = TextOverflow.Ellipsis,
            softWrap = true,
            maxLines = 1,
            constraints = Constraints(maxWidth = side)
        )
        val countLayout = measurer.measure(
            text = AnnotatedString("$count notes"),
            style = countStyle,
            overflow = TextOverflow.Clip,
            softWrap = true,
            maxLines = 1,
            constraints = Constraints(maxWidth = side)
        )

        val w = side.toFloat()
        val nameTop = side + gapPx
        val countTop = nameTop + nameLayout.size.height
        val h = countTop + countLayout.size.height

        val art = ImageBitmap(side, h)
        CanvasDrawScope().draw(density, direction, Canvas(art), Size(w, h.toFloat())) {
            clipPath(roundedSquare(w, 24.dp.toPx())) {
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(lighten(back, 0.28f), back)),
                    cornerRadius = CornerRadius(w * 0.26f)
                )
                // the top half of the emoji, standing above the pocket
                clipPath(abovePocketPath(w, w)) {
                    drawText(emojiLayout, color = emojiColor, topLeft = Offset(ex, ey))
                }
                drawPath(
                    pocketPath(w, w),
                    Brush.verticalGradient(listOf(lighten(back, 0.42f), lighten(back, 0.22f)))
                )
                // the same emoji, same place, seen through the pocket: one flat
                // translucent copy. No blur pass, no second bitmap.
                clipPath(pocketPath(w, w)) {
                    drawText(emojiLayout, color = emojiColor, topLeft = Offset(ex, ey), alpha = POCKET_ALPHA)
                }
            }
            // the name and the count, centred under the square the way the Column used
            // to centre them
            drawText(
                nameLayout,
                color = nameColor,
                topLeft = Offset(((side - nameLayout.size.width) / 2).toFloat(), nameTop.toFloat())
            )
            drawText(
                countLayout,
                color = countColor,
                topLeft = Offset(((side - countLayout.size.width) / 2).toFloat(), countTop.toFloat())
            )
        }
        return art
    }

    private fun roundedSquare(side: Float, radius: Float) = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(0f, 0f, side, side, CornerRadius(radius, radius))
        )
    }
}
