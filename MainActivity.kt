package inkless.pilot

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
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

internal val PaletteLight = listOf(
    Color(0xFFF2C4C0), Color(0xFFF6E6A8), Color(0xFFCFE6CD),
    Color(0xFFCFDFF5), Color(0xFFDDD0F5), Color(0xFFF6D5E3)
)
internal val PaletteDark = listOf(
    Color(0xFF7D1F2E), Color(0xFF6B5417), Color(0xFF1F5537),
    Color(0xFF1E3F6B), Color(0xFF452A63), Color(0xFF6B2340)
)
internal val FolderLight = listOf(
    Color(0xFF1E88E5), Color(0xFFE0457B), Color(0xFFF2A93B), Color(0xFF7B4DE0),
    Color(0xFFE5484D), Color(0xFF12B5B0), Color(0xFF35B85A), Color(0xFFF2762E)
)

internal fun lighten(c: Color, f: Float) = Color(
    red = c.red + (1f - c.red) * f,
    green = c.green + (1f - c.green) * f,
    blue = c.blue + (1f - c.blue) * f,
    alpha = 1f
)
internal val FolderDark = listOf(
    Color(0xFF5A2A5A), Color(0xFF24406A), Color(0xFF6A5018), Color(0xFF3E2E6A),
    Color(0xFF6A2440), Color(0xFF1E5050), Color(0xFF1E5A38), Color(0xFF6A3418)
)
internal val Emojis = listOf(
    "\uD83D\uDCC1", "\uD83D\uDCDA", "\uD83D\uDCBC", "\uD83D\uDED2", "\uD83D\uDCA1", "\u2708",
    "\uD83C\uDFB5", "\uD83C\uDFE0", "\u2764", "\u2B50", "\uD83D\uDCDD", "\uD83C\uDFAF",
    "\uD83C\uDF7D", "\uD83C\uDFCB", "\uD83C\uDF31", "\uD83C\uDF81", "\uD83D\uDC8A", "\uD83D\uDCB0",
    "\uD83D\uDCDE", "\uD83E\uDDFE"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bar = if (dark) 0xFF0C0C0E.toInt() else 0xFFF6F8FA.toInt()
        window.statusBarColor = bar
        window.navigationBarColor = bar
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
        val store = Store(this)
        setContent { InklessApp(store) }
    }
}

@Composable
fun InklessApp(store: Store) {
    val dark = isSystemInDarkTheme()
    val notes = remember { mutableStateListOf<Note>().also { it.addAll(store.loadNotes()) } }
    val folders = remember { mutableStateListOf<Folder>().also { it.addAll(store.loadFolders()) } }
    var editing by remember { mutableStateOf<Note?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var listView by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(0) }
    var sortOpen by remember { mutableStateOf(false) }
    var foldersOpen by remember { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) }
    var newFolderOpen by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }

    val bg = if (dark) Color(0xFF0C0C0E) else Color(0xFFF6F8FA)
    val fg = if (dark) Color(0xFFECEEF2) else Color(0xFF1A1C1F)
    val muted = if (dark) Color(0xFF9AA3AD) else Color(0xFF5F6368)
    val cardBg = if (dark) Color(0xFF17181B) else Color(0xFFFFFFFF)
    val cardBrd = if (dark) Color(0xFF2B2D31) else Color(0xFFE2E6EA)
    val pill = if (dark) Color(0xFF1D1F23) else Color(0xFFECEEF1)

    fun persistNotes() = store.saveNotes(notes)
    fun persistFolders() = store.saveFolders(folders)

    val ordered = when (sortMode) {
        1 -> notes.sortedByDescending { it.id }
        2 -> notes.sortedByDescending { it.updated }
        else -> notes.toList()
    }
    val shown = ordered.filter {
        query.isBlank() || it.title.contains(query, true) || it.body.contains(query, true)
    }
    val pinned = shown.filter { it.pinned }
    val others = shown.filter { !it.pinned }

    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Box(Modifier.fillMaxSize().background(bg)) {
            Scaffold(
                containerColor = bg,
                floatingActionButton = {
                    if (tab == 0) FloatingActionButton(
                        modifier = Modifier.padding(bottom = 112.dp),
                        onClick = { editing = null; editorOpen = true },
                        containerColor = Color(0xFF3F74D6),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(19.dp)
                    ) {
                        Text("+", fontSize = 26.sp, fontWeight = FontWeight.Medium)
                    }
                }
            ) { pad ->
                Column(Modifier.fillMaxSize().padding(pad)) {
                    if (tab == 0) {
                    TopBar(
                        query = query,
                        onQuery = { query = it },
                        listView = listView,
                        onToggleView = { listView = !listView },
                        onSortClick = { sortOpen = true },
                        onMenu = { drawerOpen = true },
                        pill = pill,
                        fg = fg,
                        muted = muted,
                        dark = dark
                    )

                    if (shown.isEmpty() && folders.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Tap + to write your first note", color = muted, fontSize = 14.sp)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "New folder",
                                    color = Color(0xFF6E9BE8),
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { newFolderOpen = true }
                                        .padding(10.dp)
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(if (listView) 1 else 3),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 104.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            if (folders.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    FoldersBlock(
                                        folders = folders,
                                        notes = notes,
                                        expanded = foldersOpen,
                                        onExpand = { foldersOpen = !foldersOpen },
                                        onNewFolder = { newFolderOpen = true },
                                        onOpenFolder = { f ->
                                            query = f.name
                                        },
                                        dark = dark,
                                        fg = fg,
                                        muted = muted
                                    )
                                }
                            }
                            if (pinned.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    SectionLabel("PINNED", muted)
                                }
                                items(pinned, key = { it.id }) { n ->
                                    NoteCard(n, dark, cardBg, cardBrd, fg, listView) {
                                        editing = n; editorOpen = true
                                    }
                                }
                            }
                            if (others.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    SectionLabel(if (pinned.isEmpty()) "NOTES" else "OTHERS", muted)
                                }
                                items(others, key = { it.id }) { n ->
                                    NoteCard(n, dark, cardBg, cardBrd, fg, listView) {
                                        editing = n; editorOpen = true
                                    }
                                }
                            }
                        }
                    }
                                    } else if (tab == 1) {
                        FoldersPage(
                            folders = folders,
                            notes = notes,
                            dark = dark,
                            fg = fg,
                            muted = muted,
                            onOpenFolder = { f -> query = f.name; tab = 0 },
                            onNewFolder = { newFolderOpen = true }
                        )
                    } else if (tab == 2) {
                        GraphPage(fg = fg, muted = muted)
                    } else {
                        ProfilePage(
                            noteCount = notes.size,
                            folderCount = folders.size,
                            fg = fg,
                            muted = muted,
                            cardBg = cardBg,
                            cardBrd = cardBrd
                        )
                    }
                }
            }

            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                LiquidNavBar(tab = tab, onTab = { tab = it }, dark = dark)
            }

            if (editorOpen) {
                NoteEditorV2(
                    start = editing,
                    folders = folders,
                    dark = dark,
                    bg = bg,
                    fg = fg,
                    muted = muted,
                    onCancel = { editorOpen = false },
                    onDelete = { note ->
                        notes.removeAll { it.id == note.id }
                        persistNotes()
                        editorOpen = false
                    },
                    onSave = { note ->
                        val i = notes.indexOfFirst { it.id == note.id }
                        if (i >= 0) notes[i] = note else notes.add(0, note)
                        persistNotes()
                        editorOpen = false
                    }
                )
            }

            if (drawerOpen) {
                DrawerPanel(
                    dark = dark,
                    cardBg = cardBg,
                    fg = fg,
                    muted = muted,
                    folderCount = folders.size,
                    noteCount = notes.size,
                    onClose = { drawerOpen = false },
                    onNewFolder = { drawerOpen = false; newFolderOpen = true }
                )
            }

            if (sortOpen) {
                SortSheet(
                    current = sortMode,
                    onPick = { sortMode = it; sortOpen = false },
                    onDismiss = { sortOpen = false },
                    fg = fg,
                    muted = muted,
                    sheetBg = if (dark) Color(0xFF1B1D21) else Color(0xFFFFFFFF)
                )
            }

            if (newFolderOpen) {
                NewFolderDialog(
                    dark = dark,
                    muted = muted,
                    onDismiss = { newFolderOpen = false },
                    onCreate = { name, color, emoji ->
                        folders.add(
                            Folder(
                                id = System.currentTimeMillis(),
                                name = name,
                                color = color,
                                emoji = emoji
                            )
                        )
                        persistFolders()
                        newFolderOpen = false
                    }
                )
            }
        }
    }
}
