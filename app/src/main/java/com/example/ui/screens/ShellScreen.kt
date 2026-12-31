package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.CommandSnippetEntity
import com.example.domain.LogcatLevel
import com.example.domain.TerminalEntry
import com.example.domain.TerminalLineKind
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ShellScreen(
    terminalEntries: List<TerminalEntry>,
    shellInput: String,
    isRunningShell: Boolean,
    terminalFontSp: Int,
    quickSnippets: List<CommandSnippetEntity>,
    isLogcatRunning: Boolean,
    logcatLevel: LogcatLevel,
    logcatFilter: String,
    logcatLines: List<String>,
    onShellInputChange: (String) -> Unit,
    onExecuteCommand: (String?) -> Unit,
    onClearTerminal: () -> Unit,
    onToggleLogcat: () -> Unit,
    onLogcatLevelChange: (LogcatLevel) -> Unit,
    onLogcatFilterChange: (String) -> Unit,
    onClearLogcat: () -> Unit,
    onCopied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var modeIndex by remember { mutableIntStateOf(0) } // 0 = Shell, 1 = Logcat
    val clipboard = LocalClipboardManager.current

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                    listOf("Terminal Shell", "Logcat Live").forEachIndexed { idx, label ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(idx, 2),
                            onClick = { modeIndex = idx },
                            selected = modeIndex == idx,
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                }
                IconButton(
                    onClick = {
                        val content = if (modeIndex == 0) {
                            terminalEntries.joinToString("\n") { it.text }
                        } else {
                            logcatLines.joinToString("\n")
                        }
                        clipboard.setText(AnnotatedString(content))
                        onCopied()
                    },
                    modifier = Modifier.testTag("copy_terminal_button"),
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.cd_copy))
                }
                IconButton(
                    onClick = { if (modeIndex == 0) onClearTerminal() else onClearLogcat() },
                    modifier = Modifier.testTag("clear_terminal_button"),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.cd_clear_terminal))
                }
            }

            if (modeIndex == 0) {
                // Quick command pills stay permanently fixed at the top
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickSnippets.filter { !it.isFastboot }.take(10).forEach { snip ->
                        AssistChip(
                            onClick = { onExecuteCommand(snip.command) },
                            label = { Text(snip.title) },
                            shape = RoundedCornerShape(14.dp),
                        )
                    }
                }

                // Terminal Output Surface
                val listState = rememberLazyListState()
                LaunchedEffect(terminalEntries.size) {
                    if (terminalEntries.isNotEmpty()) {
                        listState.animateScrollToItem(terminalEntries.lastIndex)
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    SelectionContainer {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(terminalEntries, key = { it.id }) { entry ->
                                val color = when (entry.kind) {
                                    TerminalLineKind.COMMAND -> MaterialTheme.colorScheme.primary
                                    TerminalLineKind.STDERR -> MaterialTheme.colorScheme.error
                                    TerminalLineKind.SUCCESS -> MaterialTheme.colorScheme.primary
                                    TerminalLineKind.INFO -> MaterialTheme.colorScheme.tertiary
                                    TerminalLineKind.SYSTEM -> MaterialTheme.colorScheme.secondary
                                    TerminalLineKind.STDOUT -> MaterialTheme.colorScheme.onSurface
                                }
                                Text(
                                    text = entry.text,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = terminalFontSp.sp,
                                    lineHeight = (terminalFontSp + 5).sp,
                                    color = color,
                                )
                            }
                        }
                    }
                }

                // Command Input Bar (moves higher above keyboard with chips docked beneath)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = shellInput,
                        onValueChange = onShellInputChange,
                        placeholder = {
                            Text(
                                "getprop ro.product.model",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 13.sp,
                            )
                        },
                        leadingIcon = {
                            Text(
                                "$",
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 16.sp,
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onExecuteCommand(null) }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("shell_command_input"),
                    )
                    Button(
                        onClick = { onExecuteCommand(null) },
                        enabled = !isRunningShell && shellInput.isNotBlank(),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("shell_send_button"),
                    ) {
                        if (isRunningShell) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.cd_send_command),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            } else {
                // Logcat controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onToggleLogcat,
                        colors = if (isLogcatRunning) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("logcat_toggle_button"),
                    ) {
                        Icon(
                            if (isLogcatRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isLogcatRunning) "Parar" else "Iniciar")
                    }
                    OutlinedTextField(
                        value = logcatFilter,
                        onValueChange = onLogcatFilterChange,
                        placeholder = { Text("Filtrar tag/texto...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("logcat_filter_input"),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LogcatLevel.entries.forEach { lvl ->
                        FilterChip(
                            selected = logcatLevel == lvl,
                            onClick = { onLogcatLevelChange(lvl) },
                            label = { Text("*:${lvl.code}") },
                            shape = RoundedCornerShape(12.dp),
                        )
                    }
                }

                val filtered = remember(logcatLines, logcatFilter) {
                    if (logcatFilter.isBlank()) logcatLines
                    else logcatLines.filter { it.contains(logcatFilter, ignoreCase = true) }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Nenhuma linha capturada ainda.\nConecte um Android via ADB e toque em Iniciar para transmitir o logcat em tempo real.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        SelectionContainer {
                            LazyColumn(
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                items(filtered) { line ->
                                    val color = when {
                                        line.contains(" E/") || line.contains(" F/") -> MaterialTheme.colorScheme.error
                                        line.contains(" W/") -> MaterialTheme.colorScheme.secondary
                                        line.contains(" I/") -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Text(
                                        text = line,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = (terminalFontSp - 1).coerceAtLeast(10).sp,
                                        lineHeight = (terminalFontSp + 3).sp,
                                        color = color,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
