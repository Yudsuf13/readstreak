package dev.nitika.readstreak

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.nitika.readstreak.ui.ChapterEditScreen
import dev.nitika.readstreak.ui.LibraryScreen
import dev.nitika.readstreak.ui.ProfileScreen
import dev.nitika.readstreak.ui.theme.ReaderScreen
import dev.nitika.readstreak.ui.RecapScreen
import dev.nitika.readstreak.ui.SettingsScreen
import dev.nitika.readstreak.ui.TodayScreen
import dev.nitika.readstreak.ui.theme.ReadStreakTheme

sealed interface Screen {
    data object Today : Screen
    data object Library : Screen
    data object Settings : Screen
    data object Profile : Screen
    data class Reader(val bookId: Long, val initialPage: Int? = null) : Screen
    data class ChapterEdit(val bookId: Long) : Screen
    data class Recap(val bookId: Long) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ReadStreakTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NotificationPermissionRequest()
                    AppNav()
                }
            }
        }
    }
}

@Composable
private fun NotificationPermissionRequest() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        val perm = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED) {
            launcher.launch(perm)
        }
    }
}

@Composable
private fun AppNav() {
    var screen by remember { mutableStateOf<Screen>(Screen.Today) }
    fun goBack() {
        screen = when (val s = screen) {
            is Screen.Reader -> Screen.Today
            is Screen.ChapterEdit -> Screen.Library
            is Screen.Recap -> Screen.Today
            Screen.Library -> Screen.Today
            Screen.Settings -> Screen.Today
            Screen.Profile -> Screen.Today
            Screen.Today -> Screen.Today
        }
    }

    BackHandler(enabled = screen != Screen.Today, onBack = { goBack() })

    when (val s = screen) {
        Screen.Today -> TodayScreen(
            onOpenLibrary = { screen = Screen.Library },
            onOpenSettings = { screen = Screen.Settings },
            onOpenProfile = { screen = Screen.Profile },
            onContinue = { screen = Screen.Reader(it) },
            onRecap = { screen = Screen.Recap(it) }
        )

        Screen.Library -> LibraryScreen(
            onBack = { goBack() },
            onOpenBook = { screen = Screen.Reader(it) },
            onEditChapters = { screen = Screen.ChapterEdit(it) },
            onImported = { screen = Screen.ChapterEdit(it) },
            onRecap = { screen = Screen.Recap(it) }
        )

        Screen.Settings -> SettingsScreen(onBack = { goBack() })

        Screen.Profile -> ProfileScreen(onBack = { goBack() })

        is Screen.Reader -> ReaderScreen(
            bookId = s.bookId,
            initialPage = s.initialPage,
            onBack = { goBack() }
        )

        is Screen.ChapterEdit -> ChapterEditScreen(
            bookId = s.bookId,
            onBack = { goBack() },
            onDone = { screen = Screen.Library }
        )

        is Screen.Recap -> RecapScreen(
            bookId = s.bookId,
            onBack = { goBack() },
            onContinue = { bookId, initialPage ->
                screen = Screen.Reader(bookId, initialPage)
            }
        )
    }
}