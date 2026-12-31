package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.protocol.FastbootClient
import com.example.data.protocol.OtaInspector
import com.example.domain.ConnectionState
import com.example.domain.DeviceProtocol
import com.example.domain.FastbootLogEntry
import com.example.domain.FastbootVar
import com.example.domain.InspectedPackageFile
import com.example.domain.RebootTarget
import com.example.domain.TransferProgress
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.SafetyConfirmDialog
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FastbootScreen(
    connectionState: ConnectionState,
    fastbootVars: List<FastbootVar>,
    fastbootLogs: List<FastbootLogEntry>,
    inspectedFile: InspectedPackageFile?,
    transferProgress: TransferProgress?,
    isBusy: Boolean,
    onPickImageFile: (Uri) -> Unit,
    onRefreshVars: () -> Unit,
    onRunCommand: (String) -> Unit,
    onFlashPartition: (partition: String, uri: String, bootOnly: Boolean) -> Unit,
    onReboot: (RebootTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFastbootConnected = (connectionState as? ConnectionState.Connected)?.protocol == DeviceProtocol.FASTBOOT_USB
    val isValidFastbootImage = inspectedFile != null && inspectedFile.isImage && !inspectedFile.isZip && !inspectedFile.isApk
    var selectedPartition by remember { mutableStateOf("boot") }
    var customCmd by remember { mutableStateOf("") }
    var pendingDangerAction by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    val commonPartitions = remember {
        listOf("boot", "init_boot", "vendor_boot", "recovery", "dtbo", "vbmeta", "super", "system")
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> if (uri != null) onPickImageFile(uri) },
    )

    pendingDangerAction?.let { (message, action) ->
        SafetyConfirmDialog(
            title = "Confirmar Ação Fastboot",
            message = message,
            confirmLabel = "Executar",
            onConfirm = {
                pendingDangerAction = null
                action()
            },
            onDismiss = { pendingDangerAction = null },
        )
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = if (isFastbootConnected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = if (isFastbootConnected) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = if (isFastbootConnected) "Bootloader Fastboot Conectado"
                                else "Fastboot USB AOSP",
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                        Text(
                            text = if (isFastbootConnected) {
                                "Pronto para leitura de variáveis, troca de slot A/B, boot temporário em RAM e flash direto."
                            } else {
                                "Reinicie o aparelho alvo em modo bootloader/fastboot e conecte via USB OTG. Você também pode selecionar e validar imagens .img (SHA-256) offline."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onRefreshVars,
                                enabled = isFastbootConnected && !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("fastboot_getvar_all_button"),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("getvar:all")
                            }
                            OutlinedButton(
                                onClick = { imagePicker.launch(arrayOf("*/*")) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("fastboot_pick_image_button"),
                            ) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Escolher .img")
                            }
                        }
                    }
                }
            }

            if (transferProgress != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(transferProgress.label, style = MaterialTheme.typography.titleSmall)
                            LinearProgressIndicator(
                                progress = { transferProgress.fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                "${transferProgress.statusMessage} • ${OtaInspector.formatBytes(transferProgress.bytesTransferred)} / ${OtaInspector.formatBytes(transferProgress.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Flash & Boot card
            item {
                ExpressiveSectionHeader(title = "Flash de Partição / Boot RAM")
            }
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            commonPartitions.forEach { part ->
                                FilterChip(
                                    selected = selectedPartition == part,
                                    onClick = { selectedPartition = part },
                                    label = { Text(part, fontFamily = JetBrainsMonoFontFamily) },
                                    shape = RoundedCornerShape(12.dp),
                                )
                            }
                        }

                        if (inspectedFile != null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isValidFastbootImage) {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        inspectedFile.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isValidFastbootImage) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onErrorContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (isValidFastbootImage) {
                                            "${OtaInspector.formatBytes(inspectedFile.sizeBytes)} • SHA-256: ${inspectedFile.sha256.take(16)}…"
                                        } else {
                                            "Bloqueado para Fastboot: selecione um arquivo .img ou .bin (arquivos .zip/.apk não podem ser gravados em partições)."
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isValidFastbootImage) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    val file = inspectedFile ?: return@Button
                                    pendingDangerAction = (
                                        "Gravar '${file.displayName}' na partição '$selectedPartition'? Verifique se a imagem corresponde exatamente ao modelo e slot do aparelho."
                                    ) to { onFlashPartition(selectedPartition, file.uriString, false) }
                                },
                                enabled = isFastbootConnected && isValidFastbootImage && !isBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("fastboot_flash_button"),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Outlined.FlashOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Flash :$selectedPartition", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    val file = inspectedFile ?: return@OutlinedButton
                                    onFlashPartition("", file.uriString, true)
                                },
                                enabled = isFastbootConnected && isValidFastbootImage && !isBusy,
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Outlined.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Boot RAM")
                            }
                        }
                    }
                }
            }

            // Slot A/B & Erase Controls
            item {
                ExpressiveSectionHeader(title = "Slots A/B e Controle do Bootloader")
            }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(
                        onClick = { onRunCommand("set_active:a") },
                        enabled = isFastbootConnected && !isBusy,
                        label = { Text("Ativar Slot A") },
                        leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = { onRunCommand("set_active:b") },
                        enabled = isFastbootConnected && !isBusy,
                        label = { Text("Ativar Slot B") },
                        leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = { onReboot(RebootTarget.FASTBOOTD) },
                        enabled = isFastbootConnected && !isBusy,
                        label = { Text("Fastbootd") },
                        leadingIcon = { Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = { onReboot(RebootTarget.SYSTEM) },
                        enabled = isFastbootConnected && !isBusy,
                        label = { Text("Reboot Sistema") },
                        leadingIcon = { Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                    AssistChip(
                        onClick = {
                            pendingDangerAction = (
                                "Apagar a partição '$selectedPartition' (fastboot erase:$selectedPartition)?"
                            ) to { onRunCommand("erase:$selectedPartition") }
                        },
                        enabled = isFastbootConnected && !isBusy,
                        label = { Text("Erase :$selectedPartition") },
                        leadingIcon = { Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    )
                }
            }

            // Custom Command Runner
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customCmd,
                        onValueChange = { customCmd = it },
                        placeholder = { Text("getvar:current-slot", fontFamily = JetBrainsMonoFontFamily) },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fastboot_custom_input"),
                    )
                    Button(
                        onClick = {
                            val cmdToRun = customCmd.trim()
                            if (FastbootClient.isDestructiveCommand(cmdToRun)) {
                                pendingDangerAction = (
                                    "Comando potencialmente destrutivo detectado:\n\nfastboot $cmdToRun\n\nComandos como flashing lock, oem lock, erase ou format podem apagar dados ou travar o bootloader. Deseja realmente continuar?"
                                ) to {
                                    onRunCommand(cmdToRun)
                                    customCmd = ""
                                }
                            } else {
                                onRunCommand(cmdToRun)
                                customCmd = ""
                            }
                        },
                        enabled = customCmd.isNotBlank() && !isBusy,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("fastboot_send_button"),
                    ) {
                        Text("Enviar")
                    }
                }
            }

            // Parsed getvar:all table
            if (fastbootVars.isNotEmpty()) {
                item {
                    ExpressiveSectionHeader(title = "Variáveis (${fastbootVars.size})")
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            fastbootVars.forEach { entry ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        entry.key,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        entry.value,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Fastboot Console Log
            if (fastbootLogs.isNotEmpty()) {
                item {
                    ExpressiveSectionHeader(title = "Log Fastboot")
                }
                items(fastbootLogs.reversed().take(40), key = { it.id }) { log ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = log.prefix,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (log.isError) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = log.message,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
