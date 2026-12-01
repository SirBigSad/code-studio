package com.sirbigsad.codestudio.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.sirbigsad.codestudio.Studio
import com.sirbigsad.codestudio.data.Settings
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(s: Studio) {
    var repo by remember { mutableStateOf(s.settings.repo) }
    var branch by remember { mutableStateOf(s.settings.branch) }
    var token by remember { mutableStateOf(s.settings.token) }
    var showToken by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var newProject by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val draft = Settings(repo.trim().removePrefix("https://github.com/").removeSuffix(".git").trim('/'), branch, token)

    Column(Modifier.fillMaxSize()) {
        Bar("Settings", "Which GitHub repo to edit")
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            OutlinedTextField(
                repo, { repo = it; result = null }, Modifier.fillMaxWidth(),
                label = { Text("Repo (owner/name)") }, placeholder = { Text("SirBigSad/field-crm") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                branch, { branch = it; result = null }, Modifier.fillMaxWidth(),
                label = { Text("Branch") }, singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                token, { token = it; result = null }, Modifier.fillMaxWidth(),
                label = { Text("GitHub token") }, singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                trailingIcon = {
                    IconButton(onClick = { showToken = !showToken }) {
                        Icon(if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (showToken) "Hide" else "Show")
                    }
                },
            )
            Text(
                "Stored only on this phone, encrypted by Android's keystore.",
                style = MaterialTheme.typography.bodySmall, color = Palette.dim, modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(16.dp))
            Row {
                OutlinedButton(
                    onClick = { testing = true; scope.launch { result = s.test(draft); testing = false } },
                    enabled = draft.complete && !testing, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(if (testing) "Testing…" else "Test") }
                Spacer(Modifier.width(12.dp))
                Button(
                    onClick = { s.saveSettings(draft); result = "Saved." },
                    enabled = draft.complete, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Save") }
            }
            result?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = if (it.startsWith("Connected") || it == "Saved.") Palette.good else Palette.warn)
            }

            Spacer(Modifier.height(24.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Palette.raised)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Make a token (2 minutes)", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "1. Tap the button below and sign in to GitHub.\n" +
                            "2. Name it \"Code Studio\" and pick an expiration.\n" +
                            "3. Repository access: Only select repositories → choose your app's repo.\n" +
                            "4. Repository permissions → set these to Read and write:\n" +
                            "     • Contents (save files)\n" +
                            "     • Actions (start and re-run builds)\n" +
                            "     • Workflows (edit files in .github/workflows)\n" +
                            "5. Generate token, copy it, and paste it above.",
                        color = Palette.dim,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { s.openUrl("https://github.com/settings/personal-access-tokens/new") }) {
                        Text("Create a token on GitHub")
                    }
                }
            }

            if (s.settings.complete) {
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Palette.raised)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("New project", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Puts a tiny working Android app (one screen) and a cloud build into ${s.settings.repo}, " +
                                "so you can build your own app from there.",
                            color = Palette.dim,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { newProject = true }) { Text("Create starter project") }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
    if (newProject) NewProjectDialog(s) { newProject = false }
}
