package inkless.pilot

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    half4 x = content.eval(base + bend * 1.18);
    half4 y = content.eval(base + bend);
    half4 z = content.eval(base + bend * 0.82);
    half3 f = half3(fill);
    half3 col = half3(x.r + f.r * (1.0 - x.a), y.g + f.g * (1.0 - y.a), z.b + f.b * (1.0 - z.a));
    col = min(col + half3(t * 0.16 * lift), half3(1.0));
    return half4(col * a, a);
}
"""

@Composable
internal fun LiquidNavBar(tab: Int, onTab: (Int) -> Unit, dark: Boolean) {
    var pressed by remember { mutableStateOf(false) }
    var finger by remember { mutableStateOf(0f) }
    val pick by rememberUpdatedState(onTab)

    val target = if (pressed) finger else tab.toFloat()
    val pos by animateFloatAsState(target, spring(dampingRatio = 0.72f, stiffness = 220f))
    val moving = pressed || abs(pos - tab) > 0.08f
    val lift by animateFloatAsState(if (moving) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 300f))
    val up = lift.coerceIn(0f, 1f)

    val barColor = if (dark) Color(0xFF1C1D22) else Color(0xFFFDFDFE)
    val rest = if (dark) Color(0xFF34363D) else Color(0xFFE9E9EE)
    val glass = if (dark) Color(0xFF25272E) else Color.White
    val fill = lerp(rest, glass, up)
    val off = if (dark) Color(0xFFE6E8EE) else Color(0xFF12141A)
    val blue = Color(0xFF0A84FF)
    val shader = remember { if (Build.VERSION.SDK_INT >= 33) RuntimeShader(GLASS) else null }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(start = 26.dp, end = 26.dp, bottom = 28.dp)
            .height(76.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val start = awaitFirstDown()
                    fun at(x: Float) = (x / (size.width / 4f) - 0.5f).coerceIn(0f, 3f)
                    finger = at(start.position.x).roundToInt().toFloat()
                    pressed = true
                    var sliding = false
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == start.id } ?: break
                        if (!c.pressed) break
                        if (abs(c.position.x - start.position.x) > viewConfiguration.touchSlop) sliding = true
                        if (sliding) finger = at(c.position.x)
                        c.consume()
                    }
                    pick(finger.roundToInt())
                    pressed = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val slot = maxWidth / 4
        val stretch = abs(target - pos).coerceAtMost(1f) * 14f
        val lensW = slot - 4.dp + (16f * lift + stretch).dp
        val lensH = (62f + 24f * lift - stretch * 0.3f).dp
        val centerX = slot * (pos + 0.5f)

        fun DrawScope.lensRect(): RoundRect {
            val w = lensW.toPx()
            val h = lensH.toPx()
            val l = centerX.toPx() - w / 2
            val t = size.height / 2 - h / 2
            return RoundRect(l, t, l + w, t + h, CornerRadius(h / 2))
        }

        // bar
        val pill = RoundedCornerShape(38.dp)
        Box(Modifier.fillMaxSize().shadow(14.dp, pill).background(barColor, pill))

        // normal icons, hidden under the glass
        NavRow(
            off,
            Modifier.requiredHeight(108.dp).drawWithContent {
                val hole = Path().apply { addRoundRect(lensRect()) }
                clipPath(hole, ClipOp.Difference) { this@drawWithContent.drawContent() }
            }
        )

        // blue icons seen through the glass
        NavRow(
            blue,
            Modifier
                .requiredHeight(108.dp)
                .graphicsLayer {
                    if (Build.VERSION.SDK_INT >= 33 && shader != null) {
                        shader.setFloatUniform("center", centerX.toPx(), size.height / 2)
                        shader.setFloatUniform("hs", lensW.toPx() / 2, lensH.toPx() / 2)
                        shader.setFloatUniform("lift", up)
                        shader.setFloatUniform("fill", fill.red, fill.green, fill.blue)
                        renderEffect = android.graphics.RenderEffect
                            .createRuntimeShaderEffect(shader, "content")
                            .asComposeRenderEffect()
                    }
                }
                .drawWithContent {
                    if (Build.VERSION.SDK_INT >= 33) {
                        drawContent()
                    } else {
                        val hole = Path().apply { addRoundRect(lensRect()) }
                        clipPath(hole) {
                            drawRect(fill)
                            this@drawWithContent.drawContent()
                        }
                    }
                }
        )

        // glass edge shine
        Canvas(Modifier.fillMaxWidth().requiredHeight(108.dp)) {
            val r = lensRect()
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.85f * up),
                        Color.Gray.copy(alpha = 0.25f * up),
                        Color.White.copy(alpha = 0.6f * up)
                    ),
                    startY = r.top,
                    endY = r.bottom
                ),
                topLeft = Offset(r.left, r.top),
                size = Size(r.width, r.height),
                cornerRadius = CornerRadius(r.height / 2),
                style = Stroke(1.4.dp.toPx())
            )
        }

        // for screen readers
        Row(Modifier.fillMaxSize()) {
            for (i in 0 until 4) {
                Box(Modifier.weight(1f).fillMaxHeight().semantics { onClick(NAMES[i]) { pick(i); true } })
            }
        }
    }
}

private val NAMES = listOf("Home", "Folders", "Graph", "Profile")

@Composable
private fun NavRow(tint: Color, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 4) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(24.dp)) { navIcon(i, tint) }
                Spacer(Modifier.height(4.dp))
                Text(NAMES[i], color = tint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun DrawScope.navIcon(i: Int, tint: Color) {
    val w = size.width
    fun o(x: Float, y: Float) = Offset(w * x, w * y)
    fun shape(vararg p: Float) {
        val path = Path().apply {
            moveTo(w * p[0], w * p[1])
            for (n in 2 until p.size step 2) lineTo(w * p[n], w * p[n + 1])
            close()
        }
        drawPath(path, tint)
        drawPath(path, tint, style = Stroke(w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    when (i) {
        0 -> shape(0.50f, 0.09f, 0.88f, 0.42f, 0.88f, 0.86f, 0.12f, 0.86f, 0.12f, 0.42f)
        1 -> shape(0.11f, 0.22f, 0.36f, 0.22f, 0.44f, 0.34f, 0.89f, 0.34f, 0.89f, 0.83f, 0.11f, 0.83f)
        2 -> {
            val pts = listOf(o(0.21f, 0.25f), o(0.79f, 0.25f), o(0.50f, 0.78f))
            for (n in 0..2) {
                drawLine(tint, pts[n], pts[(n + 1) % 3], w * 0.11f)
                drawCircle(tint, w * 0.18f, pts[n])
            }
        }
        else -> {
            drawCircle(tint, w * 0.20f, o(0.50f, 0.28f))
            drawArc(tint, 180f, 180f, true, o(0.12f, 0.57f), Size(w * 0.76f, w * 0.68f))
        }
    }
}
