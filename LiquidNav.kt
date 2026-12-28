package inkless.pilot
// NAV V3: simple slide

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

@Composable
internal fun LiquidNavBar(tab: Int, onTab: (Int) -> Unit, dark: Boolean) {
    val barColor = if (dark) Color(0xFF1C1D22) else Color(0xFFFDFDFE)
    val markColor = if (dark) Color(0xFF34363D) else Color(0xFFE9E9EE)
    val off = if (dark) Color(0xFFE6E8EE) else Color(0xFF12141A)
    val pos by animateFloatAsState(tab.toFloat(), tween(300, easing = FastOutSlowInEasing))
    val pill = RoundedCornerShape(31.dp)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(start = 40.dp, end = 40.dp, bottom = 28.dp)
            .height(62.dp)
            .shadow(14.dp, pill)
            .background(barColor, pill)
    ) {
        val slot = maxWidth / 4

        // sliding selection
        Box(
            Modifier
                .offset { IntOffset((slot * pos + 5.dp).roundToPx(), 6.dp.roundToPx()) }
                .size(slot - 10.dp, 50.dp)
                .background(markColor, RoundedCornerShape(25.dp))
        )

        NavRow(tab, off, Modifier.fillMaxHeight())

        // touch areas
        Row(Modifier.fillMaxSize()) {
            for (i in 0 until 4) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pill)
                        .semantics { contentDescription = NAMES[i] }
                        .clickable { onTab(i) }
                )
            }
        }
    }
}

private val NAMES = listOf("Home", "Folders", "Graph", "Profile")

private fun svg(d: String): Path = PathParser().parsePathString(d).toPath()

@Composable
private fun NavRow(tab: Int, off: Color, modifier: Modifier) {
    val home = remember { svg("M10.6 3.200a2.200 2.200 0 0 1 2.800 0l6.400 5.300a3 3 0 0 1 1.100 2.300V18a3 3 0 0 1-3 3h-2.400v-4.600a2 2 0 0 0-2-2h-3a2 2 0 0 0-2 2V21H6.100a3 3 0 0 1-3-3v-7.200a3 3 0 0 1 1.100-2.300z") }
    val folder = remember { svg("M2.500 7a3 3 0 0 1 3-3h3.300c0.800 0 1.500 0.300 2 0.900L12 6.200h6.500a3 3 0 0 1 3 3V17a3 3 0 0 1-3 3h-13a3 3 0 0 1-3-3z") }
    val person = remember { svg("M12 3a4.500 4.500 0 1 1 0 9a4.500 4.500 0 0 1 0-9zM12 14c4.600 0 8 2.500 8 5.200c0 1.100-0.900 1.800-2 1.800H6c-1.100 0-2-0.700-2-1.800C4 16.500 7.400 14 12 14z") }

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 4) {
            val tint by animateColorAsState(if (tab == i) Color(0xFF0A84FF) else off, tween(250))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(27.dp)) {
                    scale(size.width / 24f, pivot = Offset.Zero) {
                        when (i) {
                            0 -> drawPath(home, tint)
                            1 -> drawPath(folder, tint)
                            2 -> {
                                val a = Offset(6f, 7.5f)
                                val b = Offset(18f, 6f)
                                val c = Offset(13f, 18f)
                                drawLine(tint, a, b, 1.8f)
                                drawLine(tint, b, c, 1.8f)
                                drawLine(tint, c, a, 1.8f)
                                drawCircle(tint, 3.3f, a)
                                drawCircle(tint, 2.8f, b)
                                drawCircle(tint, 3.6f, c)
                            }
                            else -> drawPath(person, tint)
                        }
                    }
                }
            }
        }
    }
}
