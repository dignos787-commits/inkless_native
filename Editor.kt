package inkless.pilot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


@Composable
internal fun DrawerPanel(
    dark: Boolean,
    cardBg: Color,
    fg: Color,
    muted: Color,
    folderCount: Int,
    noteCount: Int,
    onClose: () -> Unit,
    onNewFolder: () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable { onClose() }
        )
        Column(
            Modifier
                .fillMaxHeight()
                .width(272.dp)
                .background(cardBg)
                .padding(horizontal = 20.dp, vertical = 26.dp)
        ) {
            Text("Inkless", color = fg, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("$noteCount notes, $folderCount folders", color = muted, fontSize = 12.sp)
            Spacer(Modifier.height(26.dp))
            Text(
                "New folder",
                color = fg,
                fontSize = 15.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onNewFolder() }
                    .padding(vertical = 10.dp)
            )
            Spacer(Modifier.weight(1f))
            Text("Inkless 0.1  native pilot", color = muted, fontSize = 11.sp)
        }
    }
}


@Composable
internal fun NewFolderDialog(
    dark: Boolean,
    muted: Color,
    onDismiss: () -> Unit,
    onCreate: (String, Int, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(0) }
    var emoji by remember { mutableStateOf(Emojis[0]) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New folder") },
        text = {
            Column {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Folder name", fontSize = 14.sp) },
                    singleLine = true
                )
                Spacer(Modifier.height(14.dp))
                for (r in Emojis.chunked(10)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        for (e in r) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (e == emoji) Color(0x333F74D6) else Color.Transparent)
                                    .clickable { emoji = e },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(e, fontSize = 16.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (i in FolderLight.indices) {
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(FolderLight[i])
                                .border(
                                    if (color == i) 2.dp else 1.dp,
                                    if (color == i) Color.White.copy(alpha = 0.85f) else Color.Transparent,
                                    CircleShape
                                )
                                .clickable { color = i }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) onCreate(name.trim(), color, emoji)
            }) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}


@Composable
internal fun NoteEditor(
    start: Note?,
    folders: List<Folder>,
    dark: Boolean,
    bg: Color,
    fg: Color,
    muted: Color,
    onCancel: () -> Unit,
    onDelete: (Note) -> Unit,
    onSave: (Note) -> Unit
) {
    var title by remember { mutableStateOf(start?.title ?: "") }
    var body by remember { mutableStateOf(start?.body ?: "") }
    var color by remember { mutableStateOf(start?.color ?: 0) }
    var pinned by remember { mutableStateOf(start?.pinned ?: false) }
    var folderId by remember { mutableStateOf(start?.folderId ?: 0L) }
    var menu by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(0) }

    fun save() {
        if (title.isBlank() && body.isBlank()) {
            onCancel()
            return
        }
        onSave(
            Note(
                id = start?.id ?: System.currentTimeMillis(),
                title = title.trim(),
                body = body,
                color = color,
                updated = System.currentTimeMillis(),
                pinned = pinned,
                folderId = folderId
            )
        )
    }

    val barBg = if (dark) Color(0xFF15161A) else Color(0xFFFFFFFF)
    val accent = if (dark) Color(0xFFA9C7F2) else Color(0xFF3F74D6)
    val chip = if (dark) Color(0xFF23252B) else Color(0xFFEDF0F4)

    Box(Modifier.fillMaxSize().background(bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).clickable { save() },
                    contentAlignment = Alignment.Center
                ) { BackIcon(fg, 15.dp) }
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Title", color = muted, fontSize = 21.sp) },
                    textStyle = MaterialTheme.typography.titleMedium.copy(
                        color = fg,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable { },
                    contentAlignment = Alignment.Center
                ) { SplitIcon(fg, 20.dp) }
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable { },
                    contentAlignment = Alignment.Center
                ) { PlusIcon(fg, 18.dp) }
                Box {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).clickable { menu = true },
                        contentAlignment = Alignment.Center
                    ) { MoreIcon(fg, 18.dp) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (pinned) "Unpin" else "Pin") },
                            onClick = { pinned = !pinned; menu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("No folder") },
                            onClick = { folderId = 0L; menu = false }
                        )
                        for (f in folders) {
                            DropdownMenuItem(
                                text = { Text(f.emoji + "  " + f.name) },
                                onClick = { folderId = f.id; menu = false }
                            )
                        }
                        if (start != null) {
                            DropdownMenuItem(
                                text = { Text("Delete note", color = Color(0xFFC0523F)) },
                                onClick = { menu = false; onDelete(start) }
                            )
                        }
                    }
                }
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                TextField(
                    value = body,
                    onValueChange = { body = it },
                    placeholder = { Text("", color = muted, fontSize = 16.sp) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = fg, fontSize = 16.sp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 4.dp)
                )
                Text(
                    "1/1",
                    color = muted.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 8.dp)
                )
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(muted.copy(alpha = 0.18f)))
            Column(Modifier.fillMaxWidth().background(barBg)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Colour", color = muted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Dot(0, color, muted, dark) { color = 0 }
                        for (i in 1..6) {
                            Dot(i, color, muted, dark) { color = i }
                        }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToolButton(tool == 0, accent, chip, { tool = 0 }) { KeyboardIcon(if (tool == 0) accent else fg, 21.dp) }
                    ToolButton(tool == 1, accent, chip, { tool = 1 }) { PenIcon(if (tool == 1) accent else fg, 21.dp) }
                    ToolButton(tool == 2, accent, chip, { tool = 2 }) { HighlightIcon(if (tool == 2) accent else fg, 21.dp) }
                    ToolButton(tool == 3, accent, chip, { tool = 3 }) { EraserIcon(if (tool == 3) accent else fg, 21.dp) }
                    ToolButton(tool == 4, accent, chip, { tool = 4 }) { LassoIcon(if (tool == 4) accent else fg, 21.dp) }
                    ToolButton(false, accent, chip, { }) { CheckBoxIcon(fg, 20.dp) }
                    ToolButton(false, accent, chip, { }) { TextStyleIcon(fg, 20.dp) }
                    ToolButton(false, accent, chip, { }) { TextBoxIcon(fg, 20.dp) }
                    ToolButton(false, accent, chip, { }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Aa", color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(2.dp))
                            ChevDown(muted, 8.dp)
                        }
                    }
                    ToolButton(false, accent, chip, { }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("17", color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(2.dp))
                            ChevDown(muted, 8.dp)
                        }
                    }
                    ToolButton(false, accent, chip, { }) { UndoIcon(fg, 20.dp) }
                    ToolButton(false, accent, chip, { }) { RedoIcon(fg, 20.dp) }
                }
            }
        }
    }
}

@Composable
private fun BackIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val t = w * 0.16f
        drawLine(tint, Offset(w * 0.72f, h * 0.1f), Offset(w * 0.28f, h * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.72f, h * 0.9f), Offset(w * 0.28f, h * 0.5f), strokeWidth = t, cap = StrokeCap.Round)
    }
}

@Composable
private fun ChevDown(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val t = w * 0.16f
        drawLine(tint, Offset(0f, h * 0.3f), Offset(w * 0.5f, h * 0.75f), strokeWidth = t, cap = StrokeCap.Round)
        drawLine(tint, Offset(w, h * 0.3f), Offset(w * 0.5f, h * 0.75f), strokeWidth = t, cap = StrokeCap.Round)
    }
}

@Composable
private fun ToolButton(
    selected: Boolean,
    accent: Color,
    chip: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (selected) chip else Color.Transparent)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun KeyboardIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val r = androidx.compose.ui.geometry.CornerRadius(s * 0.16f)
        drawRoundRect(
            tint,
            Offset(0f, s * 0.16f),
            androidx.compose.ui.geometry.Size(s, s * 0.68f),
            r,
            style = Stroke(width = s * 0.10f)
        )
        val d = s * 0.08f
        for (i in 0 until 3) {
            val x = s * (0.22f + i * 0.20f)
            drawCircle(tint, d, Offset(x, s * 0.40f))
            drawCircle(tint, d, Offset(x, s * 0.58f))
        }
        drawLine(
            tint,
            Offset(s * 0.30f, s * 0.72f),
            Offset(s * 0.70f, s * 0.72f),
            strokeWidth = s * 0.10f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun PenIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val p = Path().apply {
            moveTo(s * 0.14f, s * 0.86f)
            lineTo(s * 0.26f, s * 0.52f)
            lineTo(s * 0.68f, s * 0.10f)
            lineTo(s * 0.90f, s * 0.32f)
            lineTo(s * 0.48f, s * 0.74f)
            close()
        }
        drawPath(p, tint, style = Stroke(width = s * 0.10f, join = StrokeJoin.Round))
    }
}

@Composable
private fun HighlightIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val p = Path().apply {
            moveTo(s * 0.30f, s * 0.10f)
            lineTo(s * 0.86f, s * 0.44f)
            lineTo(s * 0.62f, s * 0.86f)
            lineTo(s * 0.06f, s * 0.52f)
            close()
        }
        drawPath(p, tint, style = Stroke(width = s * 0.10f, join = StrokeJoin.Round))
    }
}

@Composable
private fun EraserIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val p = Path().apply {
            moveTo(s * 0.16f, s * 0.66f)
            lineTo(s * 0.54f, s * 0.20f)
            lineTo(s * 0.88f, s * 0.48f)
            lineTo(s * 0.56f, s * 0.84f)
            lineTo(s * 0.30f, s * 0.84f)
            close()
        }
        drawPath(p, tint, style = Stroke(width = s * 0.10f, join = StrokeJoin.Round))
        drawLine(
            tint,
            Offset(s * 0.44f, s * 0.42f),
            Offset(s * 0.72f, s * 0.66f),
            strokeWidth = s * 0.10f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun LassoIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val dash = PathEffect.dashPathEffect(floatArrayOf(s * 0.14f, s * 0.10f), 0f)
        drawRoundRect(
            tint,
            Offset(s * 0.10f, s * 0.14f),
            androidx.compose.ui.geometry.Size(s * 0.80f, s * 0.72f),
            androidx.compose.ui.geometry.CornerRadius(s * 0.32f),
            style = Stroke(width = s * 0.09f, pathEffect = dash)
        )
    }
}

@Composable
private fun CheckBoxIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        drawRoundRect(
            tint,
            Offset(s * 0.08f, s * 0.08f),
            androidx.compose.ui.geometry.Size(s * 0.84f, s * 0.84f),
            androidx.compose.ui.geometry.CornerRadius(s * 0.24f),
            style = Stroke(width = s * 0.10f)
        )
        val t = Path().apply {
            moveTo(s * 0.26f, s * 0.52f)
            lineTo(s * 0.44f, s * 0.70f)
            lineTo(s * 0.74f, s * 0.32f)
        }
        drawPath(t, tint, style = Stroke(width = s * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun TextStyleIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        drawLine(tint, Offset(s * 0.18f, s * 0.16f), Offset(s * 0.82f, s * 0.16f), strokeWidth = s * 0.11f, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.50f, s * 0.16f), Offset(s * 0.50f, s * 0.72f), strokeWidth = s * 0.11f, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.24f, s * 0.90f), Offset(s * 0.76f, s * 0.90f), strokeWidth = s * 0.10f, cap = StrokeCap.Round)
    }
}

@Composable
private fun TextBoxIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        drawRoundRect(
            tint,
            Offset(s * 0.08f, s * 0.14f),
            androidx.compose.ui.geometry.Size(s * 0.84f, s * 0.72f),
            androidx.compose.ui.geometry.CornerRadius(s * 0.16f),
            style = Stroke(width = s * 0.09f)
        )
        drawLine(tint, Offset(s * 0.32f, s * 0.34f), Offset(s * 0.68f, s * 0.34f), strokeWidth = s * 0.09f, cap = StrokeCap.Round)
        drawLine(tint, Offset(s * 0.50f, s * 0.34f), Offset(s * 0.50f, s * 0.68f), strokeWidth = s * 0.09f, cap = StrokeCap.Round)
    }
}

@Composable
private fun SplitIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        drawRoundRect(
            tint,
            Offset(s * 0.04f, s * 0.16f),
            androidx.compose.ui.geometry.Size(s * 0.44f, s * 0.68f),
            androidx.compose.ui.geometry.CornerRadius(s * 0.10f),
            style = Stroke(width = s * 0.09f)
        )
        drawRoundRect(
            tint,
            Offset(s * 0.54f, s * 0.16f),
            androidx.compose.ui.geometry.Size(s * 0.42f, s * 0.68f),
            androidx.compose.ui.geometry.CornerRadius(s * 0.10f),
            style = Stroke(width = s * 0.09f)
        )
    }
}

@Composable
private fun MoreIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val r = s * 0.075f
        drawCircle(tint, r, Offset(s * 0.5f, s * 0.14f))
        drawCircle(tint, r, Offset(s * 0.5f, s * 0.50f))
        drawCircle(tint, r, Offset(s * 0.5f, s * 0.86f))
    }
}

@Composable
private fun UndoIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val arc = Path().apply {
            moveTo(s * 0.22f, s * 0.36f)
            lineTo(s * 0.22f, s * 0.66f)
            quadraticBezierTo(s * 0.22f, s * 0.86f, s * 0.50f, s * 0.86f)
            quadraticBezierTo(s * 0.82f, s * 0.86f, s * 0.82f, s * 0.60f)
            quadraticBezierTo(s * 0.82f, s * 0.36f, s * 0.52f, s * 0.36f)
            lineTo(s * 0.20f, s * 0.36f)
        }
        drawPath(arc, tint, style = Stroke(width = s * 0.10f, join = StrokeJoin.Round))
        val head = Path().apply {
            moveTo(s * 0.36f, s * 0.16f)
            lineTo(s * 0.16f, s * 0.36f)
            lineTo(s * 0.36f, s * 0.56f)
        }
        drawPath(head, tint, style = Stroke(width = s * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun RedoIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width
        val arc = Path().apply {
            moveTo(s * 0.78f, s * 0.36f)
            lineTo(s * 0.78f, s * 0.66f)
            quadraticBezierTo(s * 0.78f, s * 0.86f, s * 0.50f, s * 0.86f)
            quadraticBezierTo(s * 0.18f, s * 0.86f, s * 0.18f, s * 0.60f)
            quadraticBezierTo(s * 0.18f, s * 0.36f, s * 0.48f, s * 0.36f)
            lineTo(s * 0.80f, s * 0.36f)
        }
        drawPath(arc, tint, style = Stroke(width = s * 0.10f, join = StrokeJoin.Round))
        val head = Path().apply {
            moveTo(s * 0.64f, s * 0.16f)
            lineTo(s * 0.84f, s * 0.36f)
            lineTo(s * 0.64f, s * 0.56f)
        }
        drawPath(head, tint, style = Stroke(width = s * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}


@Composable
internal fun FolderIcon(tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val p = Path().apply {
            moveTo(0f, h * 0.22f)
            lineTo(w * 0.42f, h * 0.22f)
            lineTo(w * 0.52f, h * 0.34f)
            lineTo(w, h * 0.34f)
            lineTo(w, h * 0.84f)
            lineTo(0f, h * 0.84f)
            close()
        }
        drawPath(p, color = tint, style = Stroke(width = w * 0.09f))
    }
}

@Composable
internal fun Dot(index: Int, selected: Int, muted: Color, dark: Boolean, onClick: () -> Unit) {
    val fill = when {
        index == 0 -> Color.Transparent
        dark -> PaletteDark[index - 1]
        else -> PaletteLight[index - 1]
    }
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (index == 0) (if (dark) Color(0xFF1E2024) else Color(0xFFEDF1F5)) else fill)
            .border(
                if (selected == index) 2.dp else 1.dp,
                if (selected == index) (if (dark) Color(0xFFECEEF2) else Color(0xFF111A26)) else muted.copy(alpha = 0.25f),
                CircleShape
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (index == 0) {
            Text("A", color = muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}
