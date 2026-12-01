package com.sirbigsad.codestudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sirbigsad.codestudio.Screen
import com.sirbigsad.codestudio.Studio
import com.sirbigsad.codestudio.Tab

@Composable
fun App(s: Studio) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(s.message) {
        s.message?.let { snack.showSnackbar(it, withDismissAction = true); s.message = null }
    }
    BackHandler(enabled = s.stack.isNotEmpty() || (s.tab == Tab.Files && s.folder.isNotEmpty())) { s.back() }

    // Surface sets the default text colour for every screen (without it, plain Text is black).
    Surface(Modifier.fillMaxSize(), color = Palette.bg, contentColor = Palette.text) {
    Box(Modifier.fillMaxSize()) {
        when (val top = s.stack.lastOrNull()) {
            is Screen.Editor -> EditorScreen(s, top.path, top.line, top.note)
            is Screen.DiffView -> DiffScreen(s, top.path)
            is Screen.RunView -> RunScreen(s, top.id)
            null -> Tabs(s)
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
        s.busy?.let { label ->
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Surface(shape = MaterialTheme.shapes.large, color = Palette.raised) {
                    Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.width(16.dp))
                        Text(label)
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun Tabs(s: Studio) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (s.tab) {
                Tab.Files -> FilesScreen(s)
                Tab.Changes -> ChangesScreen(s)
                Tab.Builds -> BuildsScreen(s)
                Tab.Settings -> SettingsScreen(s)
            }
        }
        NavigationBar(containerColor = Palette.panel) {
            NavigationBarItem(
                selected = s.tab == Tab.Files, onClick = { s.tab = Tab.Files },
                icon = { Icon(Icons.Filled.Folder, null) }, label = { Text("Files") },
            )
            NavigationBarItem(
                selected = s.tab == Tab.Changes, onClick = { s.tab = Tab.Changes },
                icon = {
                    BadgedBox(badge = { if (s.drafts.isNotEmpty()) Badge { Text("${s.drafts.size}") } }) {
                        Icon(Icons.Filled.Edit, null)
                    }
                },
                label = { Text("Changes") },
            )
            NavigationBarItem(
                selected = s.tab == Tab.Builds, onClick = { s.tab = Tab.Builds },
                icon = {
                    BadgedBox(badge = { if (s.runs.any { it.running }) Badge(containerColor = Palette.warn) }) {
                        Icon(Icons.Filled.Build, null)
                    }
                },
                label = { Text("Builds") },
            )
            NavigationBarItem(
                selected = s.tab == Tab.Settings, onClick = { s.tab = Tab.Settings },
                icon = { Icon(Icons.Filled.Settings, null) }, label = { Text("Settings") },
            )
        }
    }
}
