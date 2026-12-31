package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CommandHistoryEntity
import com.example.data.local.CommandSnippetEntity
import com.example.data.protocol.FastbootClient
import com.example.domain.ConnectionState
import com.example.domain.DeviceProtocol
import com.example.domain.InstalledAppInfo
import com.example.domain.SnippetCategory
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptsScreen(
    connectionState: ConnectionState,
    snippets: List<CommandSnippetEntity>,
    history: List<CommandHistoryEntity>,
    installedApps: List<InstalledAppInfo>,
    isLoadingApps: Boolean,
    showSystemApps: Boolean,
    onRunSnippet: (CommandSnippetEntity) -> Unit,
    onToggleFavorite: (CommandSnippetEntity) -> Unit,
    onSaveSnippet: (CommandSnippetEntity) -> Unit,
    onDeleteSnippet: (CommandSnippetEntity) -> Unit,
    onClearHistory: () -> Unit,
    onLoadApps: (Boolean) -> Unit,
    onPackageAction: (pkg: String, action: String) -> Unit,
    onCopied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var sectionIndex by remember { mutableIntStateOf(0) } // 0=Scripts, 1=Pacotes, 2=Histórico
    var selectedCategory by remember { mutableStateOf<SnippetCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var editingSnippet by remember { mutableStateOf<CommandSnippetEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var pendingDangerSnippet by remember { mutableStateOf<CommandSnippetEntity?>(null) }
    val clipboard = LocalClipboardManager.current

    val isAdbConnected = (connectionState as? ConnectionState.Connected)?.let {
        it.protocol != DeviceProtocol.FASTBOOT_USB && !it.isSideloadMode
    } ?: false

    pendingDangerSnippet?.let { snip ->
        AlertDialog(
            onDismissRequest = { pendingDangerSnippet = null },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Comando Bloqueado") },
            text = {
                Text(
                    "Por segurança, o DroidLibre não executa comandos destrutivos (flashing lock, oem lock, erase, format ou -w):\n\n${snip.command}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(onClick = { pendingDangerSnippet = null }) {
                    Text("Entendi")
                }
            },
        )
    }

    if (showEditor) {
        SnippetEditorDialog(
            initial = editingSnippet,
            onSave = { entity ->
                onSaveSnippet(entity)
                showEditor = false
                editingSnippet = null
            },
            onDismiss = {
                showEditor = false
                editingSnippet = null
            },
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("Scripts", "Pacotes", "Histórico").forEachIndexed { idx, label ->
                    SegmentedButton(
                        shape = SegmentedButtonDefaults.itemShape(idx, 3),
                        onClick = { sectionIndex = idx },
                        selected = sectionIndex == idx,
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }

            when (sectionIndex) {
                0 -> {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Buscar scripts ADB / Fastboot...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scripts_search_input"),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("Todos (${snippets.size})") },
                            shape = RoundedCornerShape(12.dp),
                        )
                        SnippetCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label) },
                                shape = RoundedCornerShape(12.dp),
                            )
                        }
                    }

                    val filtered = remember(snippets, selectedCategory, searchQuery) {
                        snippets.filter { item ->
                            val matchesCat = selectedCategory == null || item.category == selectedCategory?.name
                            val matchesQuery = searchQuery.isBlank() ||
                                item.title.contains(searchQuery, ignoreCase = true) ||
                                item.command.contains(searchQuery, ignoreCase = true) ||
                                item.description.contains(searchQuery, ignoreCase = true)
                            matchesCat && matchesQuery
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.id }) { snippet ->
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = if (snippet.isFastboot) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = if (snippet.isFastboot) "FASTBOOT" else snippet.category,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (snippet.isFastboot) MaterialTheme.colorScheme.onSecondaryContainer
                                                else MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                        Text(
                                            text = snippet.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (snippet.isDangerous) {
                                            Icon(
                                                Icons.Outlined.WarningAmber,
                                                contentDescription = "Ação sensível",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        IconButton(onClick = { onToggleFavorite(snippet) }) {
                                            Icon(
                                                if (snippet.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                                contentDescription = stringResource(R.string.cd_favorite),
                                                tint = if (snippet.isFavorite) MaterialTheme.colorScheme.secondary
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = snippet.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    ) {
                                        Text(
                                            text = snippet.command,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row {
                                            IconButton(onClick = {
                                                clipboard.setText(AnnotatedString(snippet.command))
                                                onCopied()
                                            }) {
                                                Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.cd_copy), modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = {
                                                editingSnippet = snippet
                                                showEditor = true
                                            }) {
                                                Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.cd_edit), modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { onDeleteSnippet(snippet) }) {
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.cd_delete), modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Button(
                                            onClick = {
                                                if (snippet.isDangerous || (snippet.isFastboot && FastbootClient.isDestructiveCommand(snippet.command))) {
                                                    pendingDangerSnippet = snippet
                                                } else {
                                                    onRunSnippet(snippet)
                                                }
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.height(48.dp),
                                        ) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Executar")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Switch(
                                checked = showSystemApps,
                                onCheckedChange = { onLoadApps(it) },
                                enabled = isAdbConnected,
                            )
                            Text("Incluir apps do sistema", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = { onLoadApps(showSystemApps) },
                            enabled = isAdbConnected && !isLoadingApps,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp),
                        ) {
                            if (isLoadingApps) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Listar")
                        }
                    }
                    if (!isAdbConnected) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Outlined.Android, contentDescription = null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("Gerenciador de Pacotes ADB", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Conecte um dispositivo Android via ADB para listar, forçar parada, limpar dados, desativar ou desinstalar pacotes.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(installedApps, key = { it.packageName }) { app ->
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(app.packageName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(app.apkPath, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            AssistChip(onClick = { onPackageAction(app.packageName, "stop") }, label = { Text("Parar") })
                                            AssistChip(onClick = { onPackageAction(app.packageName, "clear") }, label = { Text("Limpar") })
                                            AssistChip(onClick = { onPackageAction(app.packageName, "disable") }, label = { Text("Desativar") })
                                            AssistChip(onClick = { onPackageAction(app.packageName, "uninstall") }, label = { Text("Desinstalar") })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${history.size} execução(ões) salva(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(
                            onClick = onClearHistory,
                            enabled = history.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Limpar")
                        }
                    }
                    if (history.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "Nenhum comando registrado ainda.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(history, key = { it.id }) { item ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 5.dp)
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (item.success) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.error
                                                ),
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(item.command, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                            Text("${item.protocol} • ${item.targetLabel} • ${item.outputPreview}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (sectionIndex == 0) {
            FloatingActionButton(
                onClick = {
                    editingSnippet = null
                    showEditor = true
                },
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(18.dp)
                    .testTag("add_snippet_fab"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_snippet))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SnippetEditorDialog(
    initial: CommandSnippetEntity?,
    onSave: (CommandSnippetEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var command by remember { mutableStateOf(initial?.command.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var category by remember {
        mutableStateOf(
            initial?.category?.let { c -> SnippetCategory.entries.firstOrNull { it.name == c } } ?: SnippetCategory.ADB
        )
    }
    var isFastboot by remember { mutableStateOf(initial?.isFastboot ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Novo Script" else "Editar Script") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("snippet_title_input"),
                )
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text("Comando") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("snippet_command_input"),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Descrição") },
                    shape = RoundedCornerShape(14.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SnippetCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = {
                                category = cat
                                if (cat == SnippetCategory.FASTBOOT) isFastboot = true
                            },
                            label = { Text(cat.label) },
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Executar via Fastboot", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = isFastboot, onCheckedChange = { isFastboot = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val entity = (initial ?: CommandSnippetEntity(title = "", command = "", description = "", category = category.name))
                        .copy(
                            title = title.trim(),
                            command = command.trim(),
                            description = description.trim().ifBlank { "Script personalizado" },
                            category = category.name,
                            isFastboot = isFastboot,
                            isBuiltIn = false,
                        )
                    onSave(entity)
                },
                enabled = title.isNotBlank() && command.isNotBlank(),
                modifier = Modifier.testTag("save_snippet_button"),
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
