package inkless.pilot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp


@Composable
internal fun TopBar(
    query: String,
    onQuery: (String) -> Unit,
    listView: Boolean,
    onToggleView: () -> Unit,
    onSortClick: () -> Unit,
    onMenu: () -> Unit,
    pill: Color,
    fg: Color,
    muted: Color,
    dark: Boolean
) {
    val btnBg = if (dark) Color(0xFF26282D) else Color(0xFFE3E6EA)
    val btnBrd = if (dark) Color(0xFF3A3D43) else Color(0xFFD5D9DE)
    val avatarRing = Color(0xFF8FB6E8)
    val gridTint = if (dark) Color(0xFFA9C7F2) else Color(0xFF3F74D6)
    val avatarBg = if (dark) Color(0xFF16233A) else Color(0xFFE8F0FC)
    Row(
        Modifier.fillMaxWidth().padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onMenu, modifier = Modifier.size(40.dp)) {
            MenuIcon(fg, 22.dp)
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(30.dp))
                .background(pill)
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = "Search",
                tint = muted,
                modifier = Modifier.size(21.dp)
            )
            TextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text("Search Inkless", color = muted, fontSize = 15.sp, maxLines = 1, softWrap = false) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = fg, fontSize = 15.sp),
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(btnBg)
                    .border(1.dp, btnBrd, RoundedCornerShape(14.dp))
                    .clickable { onToggleView() },
                contentAlignment = Alignment.Center
            ) {
                if (listView) ListIcon(gridTint, 20.dp) else GridIcon(gridTint, 20.dp)
            }
            IconButton(onClick = onSortClick, modifier = Modifier.size(44.dp)) {
                SortIcon(fg, 20.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(avatarBg)
                .border(1.5.dp, avatarRing, CircleShape)
                .clickable { onMenu() },
            contentAlignment = Alignment.Center
        ) {
            Text("S", color = avatarRing, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}


@Composable
internal fun FoldersBlock(
    folders: List<Folder>,
    notes: List<Note>,
    expanded: Boolean,
    onExpand: () -> Unit,
    onNewFolder: () -> Unit,
    onOpenFolder: (Folder) -> Unit,
    dark: Boolean,
    fg: Color,
    muted: Color
) {
    val limit = if (expanded) folders.size else minOf(8, folders.size)
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Folders",
                color = fg,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onNewFolder, modifier = Modifier.size(30.dp)) {
                PlusIcon(fg, 15.dp)
            }
        }
        var i = 0
        while (i < limit) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (j in 0 until 4) {
                    val f = folders.getOrNull(i + j)
                    Box(Modifier.weight(1f)) {
                        if (f != null) {
                            FolderTile(
                                f = f,
                                count = notes.count { it.folderId == f.id },
                                dark = dark,
                                fg = fg,
                                muted = muted,
                                onClick = { onOpenFolder(f) }
                            )
                        }
                    }
                }
            }
            i += 4
        }
        if (folders.size > 8) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onExpand() }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (expanded) "Show less" else "Show more",
                    color = Color(0xFF8FB6E8),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(6.dp))
                ChevronIcon(Color(0xFF8FB6E8), 12.dp, !expanded)
            }
        }
    }
}


private fun pocketPath(w: Float, h: Float): Path = Path().apply {
    moveTo(0f, h * 0.40f)
    lineTo(w * 0.22f, h * 0.40f)
    lineTo(w * 0.42f, h * 0.53f)
    lineTo(w, h * 0.53f)
    lineTo(w, h)
    lineTo(0f, h)
    close()
}

private fun pocketShape(): Shape = GenericShape { s, _ ->
    moveTo(0f, s.height * 0.40f)
    lineTo(s.width * 0.22f, s.height * 0.40f)
    lineTo(s.width * 0.42f, s.height * 0.53f)
    lineTo(s.width, s.height * 0.53f)
    lineTo(s.width, s.height)
    lineTo(0f, s.height)
    close()
}

private fun abovePocketShape(): Shape = GenericShape { s, _ ->
    fillType = PathFillType.EvenOdd
    addRect(Rect(0f, 0f, s.width, s.height))
    moveTo(0f, s.height * 0.40f)
    lineTo(s.width * 0.22f, s.height * 0.40f)
    lineTo(s.width * 0.42f, s.height * 0.53f)
    lineTo(s.width, s.height * 0.53f)
    lineTo(s.width, s.height)
    lineTo(0f, s.height)
    close()
}

// the folder icon sits a tenth of the tile height above the middle of the tile. The
// offset is worked out while placing the icon, from the tile it is being placed in, so
// the tile does not need a BoxWithConstraints (a subcomposition of its own) to know its
// own size, and no extra layer is created for it either.
private fun Modifier.iconOffset(): Modifier = this.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val x = (constraints.maxWidth - placeable.width) / 2
    val y = (constraints.maxHeight - placeable.height) / 2 - (constraints.maxHeight * 0.10f).roundToInt()
    layout(placeable.width, placeable.height) { placeable.place(x, y) }
}

@Composable
internal fun FolderTile(
    f: Folder,
    count: Int,
    dark: Boolean,
    fg: Color,
    muted: Color,
    onClick: () -> Unit
) {
    val back = FolderLight[f.color % FolderLight.size]
    val pocketShapeV = remember { pocketShape() }
    val aboveShape = remember { abovePocketShape() }
    Column(
        Modifier.fillMaxWidth().clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // a plain Box, not BoxWithConstraints: a subcomposition per tile is what made a
        // whole row of tiles cost a frame when the block came back into view. The icon
        // still sits a tenth of the tile height above the middle, placed by iconOffset().
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(24.dp))
        ) {
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(lighten(back, 0.28f), back)),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.26f)
                )
            }
            Box(Modifier.matchParentSize().clip(aboveShape)) {
                Text(f.emoji, fontSize = 34.sp, modifier = Modifier.iconOffset())
            }
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                drawPath(
                    pocketPath(w, h),
                    Brush.verticalGradient(listOf(lighten(back, 0.42f), lighten(back, 0.22f)))
                )
            }
            Box(Modifier.matchParentSize().clip(pocketShapeV)) {
                Box(Modifier.matchParentSize().blur(3.dp).alpha(0.55f)) {
                    Text(f.emoji, fontSize = 34.sp, modifier = Modifier.iconOffset())
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            f.name,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text("$count notes", color = muted, fontSize = 10.5.sp, maxLines = 1)
    }
}


@Composable
internal fun FoldersPage(
    folders: List<Folder>,
    notes: List<Note>,
    dark: Boolean,
    fg: Color,
    muted: Color,
    onOpenFolder: (Folder) -> Unit,
    onNewFolder: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Folders", color = fg, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable { onNewFolder() },
                contentAlignment = Alignment.Center
            ) { PlusIcon(fg, 17.dp) }
        }
        if (folders.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No folders yet", color = muted, fontSize = 14.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(folders, key = { it.id }) { f ->
                    FolderTile(
                        f = f,
                        count = notes.count { it.folderId == f.id },
                        dark = dark,
                        fg = fg,
                        muted = muted,
                        onClick = { onOpenFolder(f) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun GraphPage(fg: Color, muted: Color) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            "Graph",
            color = fg,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Graph view comes next", color = muted, fontSize = 14.sp)
        }
    }
}

@Composable
internal fun ProfilePage(
    noteCount: Int,
    folderCount: Int,
    fg: Color,
    muted: Color,
    cardBg: Color,
    cardBrd: Color
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            "Profile",
            color = fg,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 14.dp, bottom = 14.dp)
        )
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .border(1.dp, cardBrd, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF3F74D6).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) { IosProfileIcon(Color(0xFF6E9BE8), 22.dp) }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Inkless", color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("$noteCount notes, $folderCount folders", color = muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        for (row in listOf("Backup & restore", "Appearance", "Folders", "About Inkless")) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { }
                    .padding(vertical = 15.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(row, color = fg, fontSize = 15.sp)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(10.dp)) {
                    Canvas(Modifier.size(10.dp)) {
                        val w = size.width
                        val t = w * 0.16f
                        drawLine(fg.copy(alpha = 0.5f), Offset(0f, 0f), Offset(w * 0.5f, w * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
                        drawLine(fg.copy(alpha = 0.5f), Offset(w, 0f), Offset(w * 0.5f, w * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
                    }
                }
            }
        }
    }
}

@Composable
private fun LineHome(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            lineTo(w * 0.90f, h * 0.45f)
            lineTo(w * 0.90f, h * 0.88f)
            lineTo(w * 0.10f, h * 0.88f)
            lineTo(w * 0.10f, h * 0.45f)
            close()
        }
        drawPath(p, tint, style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun LineFolder(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.10f, h * 0.24f)
            lineTo(w * 0.38f, h * 0.24f)
            lineTo(w * 0.47f, h * 0.38f)
            lineTo(w * 0.90f, h * 0.38f)
            lineTo(w * 0.90f, h * 0.84f)
            lineTo(w * 0.10f, h * 0.84f)
            close()
        }
        drawPath(p, tint, style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun LineGraph(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val a = Offset(w * 0.22f, h * 0.26f)
        val b = Offset(w * 0.78f, h * 0.26f)
        val c = Offset(w * 0.50f, h * 0.78f)
        drawLine(tint, a, b, strokeWidth = w * 0.08f, cap = StrokeCap.Round)
        drawLine(tint, a, c, strokeWidth = w * 0.08f, cap = StrokeCap.Round)
        drawLine(tint, b, c, strokeWidth = w * 0.08f, cap = StrokeCap.Round)
        drawCircle(tint, w * 0.13f, a, style = Stroke(width = w * 0.08f))
        drawCircle(tint, w * 0.13f, b, style = Stroke(width = w * 0.08f))
        drawCircle(tint, w * 0.13f, c, style = Stroke(width = w * 0.08f))
    }
}

@Composable
private fun LineProfile(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(tint, w * 0.17f, Offset(w * 0.50f, h * 0.28f), style = Stroke(width = w * 0.09f))
        val body = Path().apply {
            moveTo(w * 0.14f, h * 0.88f)
            quadraticBezierTo(w * 0.16f, h * 0.56f, w * 0.50f, h * 0.56f)
            quadraticBezierTo(w * 0.84f, h * 0.56f, w * 0.86f, h * 0.88f)
        }
        drawPath(body, tint, style = Stroke(width = w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun GlassNavBar(
    tab: Int,
    onTab: (Int) -> Unit,
    dark: Boolean
) {
    val pillShape = RoundedCornerShape(38.dp)
    val markShape = RoundedCornerShape(26.dp)
    val on = if (dark) Color(0xFFFDFDFF) else Color(0xFF12141A)
    val off = if (dark) Color(0xFFD3DAE4) else Color(0xFF5B6069)
    val names = listOf("Home", "Folders", "Graph", "Profile")

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(start = 26.dp, end = 26.dp, bottom = 28.dp)
            .height(76.dp)
    ) {
        val slot = maxWidth / 4
        val markW = slot - 10.dp
        val markH = 62.dp
        val target = slot * tab + 5.dp

        val x by animateDpAsState(
            targetValue = target,
            animationSpec = spring(dampingRatio = 0.62f, stiffness = 220f)
        )
        val lift = remember { Animatable(0f) }
        var firstFrame by remember { mutableStateOf(true) }
        LaunchedEffect(tab) {
            if (firstFrame) { firstFrame = false; return@LaunchedEffect }
            lift.snapTo(0f)
            lift.animateTo(1f, tween(durationMillis = 140, easing = FastOutSlowInEasing))
            lift.animateTo(0f, spring(dampingRatio = 0.52f, stiffness = 280f))
        }

        // thin glass pill
        Box(
            Modifier
                .fillMaxSize()
                .shadow(16.dp, pillShape, clip = false)
                .clip(pillShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.10f else 0.65f),
                            Color.White.copy(alpha = if (dark) 0.04f else 0.40f)
                        )
                    )
                )
        )
        Box(
            Modifier
                .fillMaxSize()
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.55f else 0.95f),
                            Color.White.copy(alpha = if (dark) 0.16f else 0.45f)
                        )
                    ),
                    pillShape
                )
        )

        // sliding selection mark: lifts, travels, settles
        Box(
            Modifier
                .offset(x = x, y = (-8).dp * lift.value)
                .size(markW, markH)
                .clip(markShape)
                .background(Color.White.copy(alpha = if (dark) 0.16f else 0.55f))
        )
        Box(
            Modifier
                .offset(x = x, y = (-8).dp * lift.value)
                .size(markW, markH)
                .border(
                    1.2.dp,
                    Color.White.copy(alpha = if (dark) 0.55f else 0.85f),
                    markShape
                )
        )

        Row(Modifier.fillMaxSize()) {
            for (i in 0 until 4) {
                Box(
                    Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { onTab(i) },
                        verticalArrangement = Arrangement.Center
                    ) {
                        val active = tab == i
                        val tint = if (active) on else off
                        val sz = 23.dp
                        when (i) {
                            0 -> LineHome(tint, sz)
                            1 -> LineFolder(tint, sz)
                            2 -> LineGraph(tint, sz)
                            else -> LineProfile(tint, sz)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = names[i],
                            color = tint,
                            fontSize = 9.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IosHomeIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.50f, h * 0.09f)
            lineTo(w * 0.88f, h * 0.42f)
            lineTo(w * 0.88f, h * 0.86f)
            lineTo(w * 0.12f, h * 0.86f)
            lineTo(w * 0.12f, h * 0.42f)
            close()
        }
        drawPath(p, tint)
        drawPath(p, tint, style = Stroke(width = w * 0.15f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun IosFolderIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.11f, h * 0.27f)
            lineTo(w * 0.36f, h * 0.27f)
            lineTo(w * 0.44f, h * 0.39f)
            lineTo(w * 0.89f, h * 0.39f)
            lineTo(w * 0.89f, h * 0.83f)
            lineTo(w * 0.11f, h * 0.83f)
            close()
        }
        drawPath(p, tint)
        drawPath(p, tint, style = Stroke(width = w * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun IosGraphIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val a = Offset(w * 0.21f, h * 0.28f)
        val b = Offset(w * 0.79f, h * 0.28f)
        val c = Offset(w * 0.50f, h * 0.80f)
        drawLine(tint, a, b, strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        drawLine(tint, a, c, strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        drawLine(tint, b, c, strokeWidth = w * 0.11f, cap = StrokeCap.Round)
        drawCircle(tint, w * 0.19f, a)
        drawCircle(tint, w * 0.19f, b)
        drawCircle(tint, w * 0.19f, c)
    }
}

@Composable
private fun IosProfileIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(tint, w * 0.19f, Offset(w * 0.50f, h * 0.29f))
        val body = Path().apply {
            moveTo(w * 0.13f, h * 0.90f)
            quadraticBezierTo(w * 0.15f, h * 0.56f, w * 0.50f, h * 0.56f)
            quadraticBezierTo(w * 0.85f, h * 0.56f, w * 0.87f, h * 0.90f)
            close()
        }
        drawPath(body, tint)
        drawPath(body, tint, style = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun SectionLabel(text: String, muted: Color) {
    Text(
        text,
        color = muted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
    )
}


@Composable
internal fun MenuIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val t = s * 0.11f
        drawLine(tint, Offset(0f, s * 0.16f), Offset(s, s * 0.16f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, s * 0.5f), Offset(s, s * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, s * 0.84f), Offset(s, s * 0.84f), strokeWidth = t, cap = StrokeCap.Round)
    }
}


@Composable
internal fun PlusIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val t = s * 0.12f
        drawLine(tint, Offset(s * 0.5f, 0f), Offset(s * 0.5f, s), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, s * 0.5f), Offset(s, s * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
    }
}


@Composable
internal fun GridIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val gap = s * 0.16f
        val b = (s - gap) / 2f
        val r = androidx.compose.ui.geometry.CornerRadius(b * 0.32f)
        drawRoundRect(tint, Offset(0f, 0f), androidx.compose.ui.geometry.Size(b, b), r)
        drawRoundRect(tint, Offset(b + gap, 0f), androidx.compose.ui.geometry.Size(b, b), r)
        drawRoundRect(tint, Offset(0f, b + gap), androidx.compose.ui.geometry.Size(b, b), r)
        drawRoundRect(tint, Offset(b + gap, b + gap), androidx.compose.ui.geometry.Size(b, b), r)
    }
}


@Composable
internal fun ListIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val t = s * 0.12f
        drawLine(tint, Offset(0f, s * 0.2f), Offset(s, s * 0.2f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, s * 0.5f), Offset(s, s * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, s * 0.8f), Offset(s, s * 0.8f), strokeWidth = t, cap = StrokeCap.Round)
    }
}


@Composable
internal fun SortIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val t = s * 0.11f
        drawLine(tint, Offset(s * 0.3f, s * 0.9f), Offset(s * 0.3f, s * 0.12f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.14f, s * 0.28f), Offset(s * 0.3f, s * 0.12f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.46f, s * 0.28f), Offset(s * 0.3f, s * 0.12f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.7f, s * 0.1f), Offset(s * 0.7f, s * 0.88f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.54f, s * 0.72f), Offset(s * 0.7f, s * 0.88f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.86f, s * 0.72f), Offset(s * 0.7f, s * 0.88f), strokeWidth = t, cap = StrokeCap.Round)
    }
}


@Composable
internal fun PinIcon(tint: Color, filled: Boolean, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val head = Path().apply {
            moveTo(w * 0.32f, h * 0.12f)
            lineTo(w * 0.68f, h * 0.12f)
            lineTo(w * 0.60f, h * 0.44f)
            lineTo(w * 0.78f, h * 0.58f)
            lineTo(w * 0.22f, h * 0.58f)
            lineTo(w * 0.40f, h * 0.44f)
            close()
        }
        if (filled) {
            drawPath(head, color = tint)
        } else {
            drawPath(head, color = tint, style = Stroke(width = w * 0.09f))
        }
        drawLine(
            tint,
            Offset(w * 0.5f, h * 0.56f),
            Offset(w * 0.5f, h * 0.9f),
            strokeWidth = w * 0.09f,
            cap = StrokeCap.Round
        )
    }
}


@Composable
internal fun NoteCard(
    n: Note,
    dark: Boolean,
    cardBg: Color,
    cardBrd: Color,
    fg: Color,
    wide: Boolean,
    onOpen: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val coloured = n.color in 1..6
    val bg = when {
        !coloured -> cardBg
        dark -> PaletteDark[n.color - 1]
        else -> PaletteLight[n.color - 1]
    }
    val text = if (coloured && dark) Color(0xFFF0EEF2) else fg
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, if (coloured) Color.Transparent else cardBrd, shape)
            .clickable { onOpen() }
            .padding(if (wide) 15.dp else 12.dp)
    ) {
        if (n.title.isNotBlank()) {
            Text(
                n.title,
                color = text,
                fontSize = if (wide) 15.sp else 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (wide) 2 else 6
            )
        }
        if (n.body.isNotBlank()) {
            if (n.title.isNotBlank()) Spacer(Modifier.height(6.dp))
            Text(
                n.body,
                color = text.copy(alpha = 0.88f),
                fontSize = if (wide) 13.5.sp else 12.5.sp,
                maxLines = if (wide) 6 else 14
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SortSheet(
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    fg: Color,
    muted: Color,
    sheetBg: Color
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetBg,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(muted.copy(alpha = 0.45f))
            )
        }
    ) {
        SortSheetContent(current, onPick, fg)
    }
}

@Composable
internal fun SortSheetContent(current: Int, onPick: (Int) -> Unit, fg: Color) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp)
    ) {
        Text(
            "Sort by",
            color = fg,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)
        )
        SortRow("Custom (default)", current == 0, fg) { onPick(0) }
        SortRow("Date created", current == 1, fg) { onPick(1) }
        SortRow("Date modified", current == 2, fg) { onPick(2) }
    }
}

@Composable
private fun SortRow(label: String, selected: Boolean, fg: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color(0x1AFFFFFF) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(30.dp)) {
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Text(label, color = fg, fontSize = 15.sp)
    }
}

@Composable
private fun ChevronIcon(tint: Color, size: Dp, down: Boolean) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val t = w * 0.16f
        if (down) {
            drawLine(tint, Offset(0f, h * 0.3f), Offset(w * 0.5f, h * 0.75f), strokeWidth = t, cap = StrokeCap.Round)
            drawLine(tint, Offset(w, h * 0.3f), Offset(w * 0.5f, h * 0.75f), strokeWidth = t, cap = StrokeCap.Round)
        } else {
            drawLine(tint, Offset(0f, h * 0.7f), Offset(w * 0.5f, h * 0.25f), strokeWidth = t, cap = StrokeCap.Round)
            drawLine(tint, Offset(w, h * 0.7f), Offset(w * 0.5f, h * 0.25f), strokeWidth = t, cap = StrokeCap.Round)
        }
    }
}
