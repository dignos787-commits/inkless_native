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
                                .background(if (dark) FolderDark[i] else FolderLight[i])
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
    var folderMenu by remember { mutableStateOf(false) }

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

    Box(Modifier.fillMaxSize().background(bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { save() }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = fg)
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { folderMenu = true }) {
                        FolderIcon(if (folderId != 0L) fg else muted, 21.dp)
                    }
                    DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("No folder") },
                            onClick = { folderId = 0L; folderMenu = false }
                        )
                        for (f in folders) {
                            DropdownMenuItem(
                                text = { Text(f.emoji + "  " + f.name) },
                                onClick = { folderId = f.id; folderMenu = false }
                            )
                        }
                    }
                }
                IconButton(onClick = { pinned = !pinned }) {
                    PinIcon(if (pinned) fg else muted, pinned, 21.dp)
                }
                if (start != null) {
                    IconButton(onClick = { onDelete(start) }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Delete",
                            tint = Color(0xFFC0523F)
                        )
                    }
                }
            }

            TextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("Title", color = muted, fontSize = 20.sp) },
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    color = fg,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium
                ),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            )

            TextField(
                value = body,
                onValueChange = { body = it },
                placeholder = { Text("Note", color = muted, fontSize = 15.sp) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = fg, fontSize = 15.sp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 8.dp)
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(barBg)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Dot(0, color, muted, dark) { color = 0 }
                for (i in 1..6) {
                    Dot(i, color, muted, dark) { color = i }
                }
            }
        }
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
