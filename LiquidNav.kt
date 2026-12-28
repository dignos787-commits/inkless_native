package inkless.pilot
// NAV V2: icons only

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// bends the picture at the edge of the glass (Android 13+)
private const val GLASS = """
uniform shader content;
uniform float2 center;
uniform float2 hs;
uniform float lift;
uniform float3 fill;
half4 main(float2 p) {
    float r = hs.y;
    float2 q = p - center;
    float k = max(hs.x - r, 0.0);
    float2 v = float2(q.x - clamp(q.x, -k, k), q.y);
    float d = length(v);
    float a = clamp(r - d + 0.5, 0.0, 1.0);
    if (a <= 0.0) return half4(0.0);
    float2 n = v / max(d, 0.001);
    float t = clamp((d / r - 0.5) * 2.0, 0.0, 1.0);
    t = t * t;
    float2 bend = n * t * r * 0.55 * lift;
    float2 base = center + q / (1.0 + 0.1 * lift);
    half4 y = content.eval(base + bend);
    half4 x = y;
    half4 z = y;
    if (t > 0.01) {
        x = content.eval(base + bend * 1.18);
        z = content.eval(base + bend * 0.82);
    }
    half3 f = half3(fill);
    half3 col = half3(x.r + f.r * (1.0 - x.a), y.g + f.g * (1.0 - y.a), z.b + f.b * (1.0 - z.a));
    col = min(col + half3(t * 0.16 * lift), half3(1.0));
    return half4(col * a, a);
}
"""

@Composable
internal fun LiquidNavBar(tab: Int, onTab: (Int) -> Unit, dark: Boolean) {
    // values are read only while drawing, so nothing recomposes during the animation
    val pos = remember { Animatable(tab.toFloat()) }
    val lift = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val job = remember { arrayOfNulls<Job>(1) }
    val goal = remember { intArrayOf(tab) }
    val pick by rememberUpdatedState(onTab)
    val hole = remember { Path() }

    fun go(i: Int) {
        goal[0] = i
        job[0]?.cancel()
        job[0] = scope.launch {
            launch { lift.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 700f)) }
            val move = launch { pos.animateTo(i.toFloat(), spring(dampingRatio = 0.78f, stiffness = 260f)) }
            delay(220) // open the page after the glass has travelled, to avoid stutter
            pick(i)
            move.join()
            lift.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 320f))
        }
    }
    LaunchedEffect(tab) { if (tab != goal[0]) go(tab) }

    val barColor = if (dark) Color(0xFF1C1D22) else Color(0xFFFDFDFE)
    val rest = if (dark) Color(0xFF34363D) else Color(0xFFE9E9EE)
    val glass = if (dark) Color(0xFF25272E) else Color.White
    val off = if (dark) Color(0xFFE6E8EE) else Color(0xFF12141A)
    val shader = remember { if (Build.VERSION.SDK_INT >= 33) RuntimeShader(GLASS) else null }

    fun up() = lift.value.coerceIn(0f, 1f)
    fun DrawScope.lensRect(): RoundRect {
        val slot = size.width / 4
        val stretch = (abs(pos.velocity) * 2f).coerceAtMost(14f).dp.toPx()
        val w = slot - 10.dp.toPx() + 22.dp.toPx() * lift.value + stretch
        val h = 50.dp.toPx() + 28.dp.toPx() * lift.value - stretch * 0.3f
        val l = slot * (pos.value + 0.5f) - w / 2
        val t = size.height / 2 - h / 2
        return RoundRect(l, t, l + w, t + h, CornerRadius(h / 2))
    }
    fun DrawScope.lensPath(): Path {
        hole.reset()
        hole.addRoundRect(lensRect())
        return hole
    }

    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 40.dp, end = 40.dp, bottom = 28.dp)
            .height(62.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val start = awaitFirstDown()
                    fun at(x: Float) = (x / (size.width / 4f) - 0.5f).coerceIn(0f, 3f)
                    var last = at(start.position.x)
                    var sliding = false
                    go(last.roundToInt())
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == start.id } ?: break
                        if (!c.pressed) break
                        if (abs(c.position.x - start.position.x) > viewConfiguration.touchSlop) sliding = true
                        if (sliding) {
                            job[0]?.cancel()
                            last = at(c.position.x)
                            val x = last
                            scope.launch { lift.animateTo(1f) }
                            scope.launch { pos.animateTo(x, spring(dampingRatio = 1f, stiffness = 1400f)) }
                        }
                        c.consume()
                    }
                    if (sliding) go(last.roundToInt())
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val pill = RoundedCornerShape(31.dp)
        Box(Modifier.fillMaxSize().shadow(14.dp, pill).background(barColor, pill))

        // normal icons, hidden under the glass
        NavRow(
            off,
            Modifier.requiredHeight(96.dp).drawWithContent {
                clipPath(lensPath(), ClipOp.Difference) { this@drawWithContent.drawContent() }
            }
        )

        // blue icons seen through the glass
        NavRow(
            Color(0xFF0A84FF),
            Modifier
                .requiredHeight(96.dp)
                .graphicsLayer {
                    renderEffect = null
                    if (Build.VERSION.SDK_INT >= 33 && shader != null && up() > 0.01f) {
                        val slot = size.width / 4
                        val stretch = (abs(pos.velocity) * 2f).coerceAtMost(14f).dp.toPx()
                        val w = slot - 10.dp.toPx() + 22.dp.toPx() * lift.value + stretch
                        val h = 50.dp.toPx() + 28.dp.toPx() * lift.value - stretch * 0.3f
                        val fill = lerp(rest, glass, up())
                        shader.setFloatUniform("center", slot * (pos.value + 0.5f), size.height / 2)
                        shader.setFloatUniform("hs", w / 2, h / 2)
                        shader.setFloatUniform("lift", up())
                        shader.setFloatUniform("fill", fill.red, fill.green, fill.blue)
                        renderEffect = android.graphics.RenderEffect
                            .createRuntimeShaderEffect(shader, "content")
                            .asComposeRenderEffect()
                    }
                }
                .drawWithContent {
                    if (Build.VERSION.SDK_INT >= 33 && shader != null && up() > 0.01f) {
                        drawContent()
                    } else {
                        val fill = lerp(rest, glass, up())
                        clipPath(lensPath()) {
                            drawRect(fill)
                            this@drawWithContent.drawContent()
                        }
                    }
                }
        )

        // glass edge shine
        Canvas(Modifier.fillMaxWidth().requiredHeight(96.dp)) {
            val a = up()
            if (a > 0.01f) {
                val r = lensRect()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.8f * a),
                            Color.Gray.copy(alpha = 0.2f * a),
                            Color.White.copy(alpha = 0.5f * a)
                        ),
                        startY = r.top,
                        endY = r.bottom
                    ),
                    topLeft = Offset(r.left, r.top),
                    size = Size(r.width, r.height),
                    cornerRadius = CornerRadius(r.height / 2),
                    style = Stroke(1.2.dp.toPx())
                )
            }
        }

        // names for screen readers
        Row(Modifier.fillMaxSize()) {
            for (i in 0 until 4) {
                Box(Modifier.weight(1f).fillMaxHeight().semantics {
                    contentDescription = NAMES[i]
                    onClick { go(i); true }
                })
            }
        }
    }
}

private val NAMES = listOf("Home", "Folders", "Graph", "Profile")

private fun svg(d: String): Path = PathParser().parsePathString(d).toPath()

@Composable
private fun NavRow(tint: Color, modifier: Modifier) {
    val home = remember { svg("M10.6 3.200a2.200 2.200 0 0 1 2.800 0l6.400 5.300a3 3 0 0 1 1.100 2.300V18a3 3 0 0 1-3 3h-2.400v-4.600a2 2 0 0 0-2-2h-3a2 2 0 0 0-2 2V21H6.100a3 3 0 0 1-3-3v-7.200a3 3 0 0 1 1.100-2.300z") }
    val folder = remember { svg("M2.500 7a3 3 0 0 1 3-3h3.300c0.800 0 1.500 0.300 2 0.900L12 6.200h6.500a3 3 0 0 1 3 3V17a3 3 0 0 1-3 3h-13a3 3 0 0 1-3-3z") }
    val person = remember { svg("M12 3a4.500 4.500 0 1 1 0 9a4.500 4.500 0 0 1 0-9zM12 14c4.600 0 8 2.500 8 5.200c0 1.100-0.900 1.800-2 1.800H6c-1.100 0-2-0.700-2-1.800C4 16.500 7.400 14 12 14z") }

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 4) {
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
