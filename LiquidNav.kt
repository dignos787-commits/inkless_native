package inkless.pilot
// NAV V4: simple slide, plus the Graph page folding the bar away to a small handle

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicInteger

@Composable
internal fun LiquidNavBar(tab: Int, onTab: (Int) -> Unit, dark: Boolean) {
 val barColor = if (dark) Color(0xFF1C1D22) else Color(0xFFFDFDFE)
 val markColor = if (dark) Color(0xFF34363D) else Color(0xFFE9E9EE)
 val off = if (dark) Color(0xFFE6E8EE) else Color(0xFF12141A)
 // The tab he just tapped, taken from the same frame. The pager only reports its new
 // page halfway through its own slide, so waiting for it made the bubble look late on
 // every tap. Cleared the moment the pager gets there, or if it never does.
 var picked by remember { mutableStateOf(-1) }
 LaunchedEffect(tab, picked) { if (picked == tab) picked = -1 }
 LaunchedEffect(picked) { if (picked >= 0) { delay(1200); picked = -1 } }
 val shown = if (picked >= 0) picked else tab
 // short, and fast from the first frame: FastOutSlowIn spent its first frames barely
 // moving, which is exactly the lag he could feel
 val pos by animateFloatAsState(shown.toFloat(), tween(190, easing = LinearOutSlowInEasing))
 val pill = RoundedCornerShape(31.dp)

 // Graph page only: a few idle seconds after he arrives, the bar folds itself away and
 // leaves one small round handle at the right edge. Home, Folders and Profile never
 // fold, so the timer only runs while the graph is the page on screen.
 var folded by remember { mutableStateOf(false) }
 // taps on the bar during this visit to the graph page: the first fold waits 3s, every
 // fold after a tap waits 4s. Counted outside composition, so a tap never recomposes
 // the bar and never restarts an animation.
 val taps = remember(tab) { AtomicInteger(0) }
 LaunchedEffect(tab) { folded = false }
 LaunchedEffect(tab, folded) {
  if (tab != 2 || folded) return@LaunchedEffect
  var seen = taps.get()
  var wait = if (seen == 0) 3000L else 4000L
  while (true) {
   delay(wait)
   val now = taps.get()
   if (now != seen) { seen = now; wait = 4000L; continue }
   folded = true
   return@LaunchedEffect
  }
 }
 // 0 while the bar is out, 1 once it has folded away: one short slide and fade
 val away by animateFloatAsState(if (folded) 1f else 0f, tween(220, easing = FastOutSlowInEasing))

 // the handle has to outlive the bar, so the bar is the part that slides away and the
 // handle is its sibling, not its child
 Box(
 Modifier
 .fillMaxWidth()
 .padding(bottom = 28.dp)
 .height(62.dp)
 ) {
 BoxWithConstraints(
 Modifier
 .fillMaxSize()
 .padding(start = 40.dp, end = 40.dp)
 .graphicsLayer {
  alpha = 1f - away
  translationX = away * (size.width + 40.dp.toPx())
 }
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

 NavRow(shown, off, Modifier.fillMaxHeight())

 // touch areas
 Row(Modifier.fillMaxSize()) {
 for (i in 0 until 4) {
 Box(
 Modifier
 .weight(1f)
 .fillMaxHeight()
 .clip(pill)
 .semantics { contentDescription = NAMES[i] }
 .clickable(enabled = !folded) { taps.getAndIncrement(); picked = i; onTab(i) }
 )
 }
 }
 }

 // what the bar leaves behind on the graph page: one small round button at the right
 // edge, sitting just above the line the bar was on, so the graph's toolbar at the top
 // and its footer line at the bottom both stay clear of it
 // The handle stays composed and is faded from the draw layer, so the fold animation
 // does not recompose the whole bar frame by frame. It only takes touches once it is
 // the thing on screen.
 Box(
 Modifier
 .align(Alignment.CenterEnd)
 .offset { IntOffset((-8).dp.roundToPx(), (-10).dp.roundToPx()) }
 .graphicsLayer { alpha = away }
 .size(46.dp)
 .shadow(8.dp, CircleShape)
 .background(barColor, CircleShape)
 .then(
  if (folded) Modifier
   .semantics { contentDescription = "Show tabs" }
   .clickable { taps.getAndIncrement(); folded = false }
  else Modifier
 ),
 contentAlignment = Alignment.Center
 ) { GraphMark(Color(0xFF0A84FF)) }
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
 val tint by animateColorAsState(if (tab == i) Color(0xFF0A84FF) else off, tween(170, easing = LinearOutSlowInEasing))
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

// the Graph tab's own mark, drawn again for the folded handle
@Composable
private fun GraphMark(tint: Color) {
 Canvas(Modifier.size(24.dp)) {
 scale(size.width / 24f, pivot = Offset.Zero) {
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
 }
}
