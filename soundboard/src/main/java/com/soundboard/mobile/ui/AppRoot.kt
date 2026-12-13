package com.soundboard.mobile.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.soundboard.mobile.Container
import com.soundboard.mobile.ui.board.BoardScreen
import com.soundboard.mobile.ui.boards.ManageBoardsScreen
import com.soundboard.mobile.ui.edit.EditPadScreen
import com.soundboard.mobile.ui.record.RecordScreen
import com.soundboard.mobile.ui.settings.SettingsScreen

@Composable
fun AppRoot(container: Container) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val incoming by container.incoming.collectAsStateWithLifecycle()

    // Messages from anywhere in the app, with an optional "Edit" action.
    LaunchedEffect(Unit) {
        container.messages.collect { msg ->
            val result = snackbar.showSnackbar(
                message = msg.text,
                actionLabel = if (msg.editPadId != null) "Edit" else null,
                withDismissAction = msg.editPadId == null,
                duration = if (msg.editPadId != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed && msg.editPadId != null) nav.navigate("edit/${msg.editPadId}")
        }
    }

    // Audio shared to the app goes onto the board you were last looking at.
    LaunchedEffect(incoming) {
        if (incoming.isEmpty()) return@LaunchedEffect
        val uris = incoming
        container.incoming.value = emptyList()
        val lib = container.library.state.value
        val boardId = container.settings.state.value.lastBoardId?.takeIf { lib.board(it) != null }
            ?: lib.boards.lastOrNull()?.id
            ?: container.library.addBoard("My sounds", "🎙️").id
        // Starred, so they show up on Favorites, where the app opens.
        container.importSounds(uris, boardId, favorite = true)
    }

    NavHost(navController = nav, startDestination = "board") {
        composable("board") {
            BoardScreen(
                container = container,
                snackbar = snackbar,
                onEdit = { nav.navigate("edit/$it") },
                onRecord = { boardId, favorite -> nav.navigate("record/$boardId?favorite=$favorite") },
                onSettings = { nav.navigate("settings") },
                onManageBoards = { nav.navigate("boards") },
            )
        }
        composable(
            "edit/{padId}",
            arguments = listOf(navArgument("padId") { type = NavType.StringType }),
        ) { entry ->
            EditPadScreen(
                container = container,
                padId = entry.arguments?.getString("padId").orEmpty(),
                snackbar = snackbar,
                // Only once: deleting the pad also makes the screen ask to close.
                onDone = { if (nav.currentBackStackEntry == entry) nav.popBackStack() },
            )
        }
        composable(
            "record/{boardId}?favorite={favorite}",
            arguments = listOf(
                navArgument("boardId") { type = NavType.StringType },
                navArgument("favorite") { type = NavType.BoolType; defaultValue = false },
            ),
        ) { entry ->
            RecordScreen(
                container = container,
                boardId = entry.arguments?.getString("boardId").orEmpty(),
                favorite = entry.arguments?.getBoolean("favorite") ?: false,
                snackbar = snackbar,
                onBack = { if (nav.currentBackStackEntry == entry) nav.popBackStack() },
                onSaved = { padId ->
                    nav.navigate("edit/$padId") { popUpTo("board") }
                },
            )
        }
        composable("settings") {
            SettingsScreen(container = container, snackbar = snackbar, onBack = { nav.popBackStack() })
        }
        composable("boards") {
            ManageBoardsScreen(container = container, snackbar = snackbar, onBack = { nav.popBackStack() })
        }
    }
}
