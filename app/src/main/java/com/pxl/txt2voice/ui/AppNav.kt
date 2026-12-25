package com.pxl.txt2voice.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pxl.txt2voice.data.AppSettings
import com.pxl.txt2voice.ui.library.LibraryScreen
import com.pxl.txt2voice.ui.reader.ReaderScreen
import com.pxl.txt2voice.ui.settings.SettingsScreen

@Composable
fun AppRoot(settings: AppSettings, openPicker: () -> Unit, modifier: Modifier = Modifier) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "library", modifier = modifier) {
        composable("library") {
            LibraryScreen(
                settings = settings,
                openPicker = openPicker,
                onOpenBook = { id -> nav.navigate("reader/$id") },
                onOpenSettings = { nav.navigate("settings") },
            )
        }
        composable("reader/{bookId}", arguments = listOf(navArgument("bookId") { type = NavType.StringType })) {
            ReaderScreen(
                bookId = it.arguments?.getString("bookId").orEmpty(),
                onBack = { nav.navigateUp() },
            )
        }
        composable("settings") {
            SettingsScreen(settings = settings, onBack = { nav.navigateUp() })
        }
    }
}
