package inkless.pilot
// MAIN V3

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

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
    val notes = remember { mutableStateListOf<Note>() }
    val folders = remember { mutableStateListOf<Folder>() }
    var loaded by remember { mutableStateOf(false) }
    // load in the background so the app opens at once
    LaunchedEffect(Unit) {
        val (n, f) = withContext(Dispatchers.IO) { store.loadNotes() to store.loadFolders() }
        notes.addAll(n)
        folders.addAll(f)
        loaded = true
    }
    var editing by remember { mutableStateOf<Note?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var newFolderOpen by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }

    val bg = if (dark) Color(0xFF0C0C0E) else Color(0xFFF6F8FA)
    val fg = if (dark) Color(0xFFECEEF2) else Color(0xFF1A1C1F)
    val muted = if (dark) Color(0xFF9AA3AD) else Color(0xFF5F6368)
    val cardBg = if (dark) Color(0xFF17181B) else Color(0xFFFFFFFF)
    val cardBrd = if (dark) Color(0xFF2B2D31) else Color(0xFFE2E6EA)

    fun persistNotes() = store.saveNotes(notes)
    fun persistFolders() = store.saveFolders(folders)

    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Box(Modifier.fillMaxSize().background(bg)) {
            if (!loaded) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color(0xFF0A84FF))
            } else {
            Scaffold(containerColor = bg) { pad ->
                Column(Modifier.fillMaxSize().padding(pad)) {
                    if (tab == 0) {
                        HomeV2(
                            notes, folders, query, { query = it }, dark, fg, muted,
                            { newFolderOpen = true }
                        ) { editing = it; editorOpen = true }
                    } else if (tab == 1) {
                        FoldersV2(
                            folders = folders,
                            notes = notes,
                            dark = dark,
                            fg = fg,
                            muted = muted,
                            onOpenFolder = { f -> query = f.name; tab = 0 },
                            onNewFolder = { newFolderOpen = true },
                            onOpenNote = { editing = it; editorOpen = true }
                        )
                    } else if (tab == 2) {
                        GraphPage(fg = fg, muted = muted)
                    } else {
                        MorePage(
                            noteCount = notes.size,
                            folderCount = folders.size,
                            dark = dark,
                            fg = fg,
                            muted = muted,
                            cardBg = cardBg,
                            cardBrd = cardBrd
                        ) { restoredNotes, restoredFolders ->
                            notes.clear()
                            notes.addAll(restoredNotes)
                            folders.clear()
                            folders.addAll(restoredFolders)
                        }
                    }
                }
            }

            BottomChrome(tab, { tab = it }, dark) { editing = null; editorOpen = true }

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
