package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.protocol.OtaInspector
import com.example.domain.ConnectionState
import com.example.domain.DeviceProtocol
import com.example.domain.InspectedPackageFile
import com.example.domain.RebootTarget
import com.example.domain.TransferProgress
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun OtaApkScreen(
    connectionState: ConnectionState,
    inspectedFile: InspectedPackageFile?,
    isInspectingFile: Boolean,
    transferProgress: TransferProgress?,
    onPickFile: (Uri) -> Unit,
    onInstallApk: () -> Unit,
    onStartOtaSideload: () -> Unit,
    onRebootToSideload: () -> Unit,
    onCopied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val conn = connectionState as? ConnectionState.Connected
    val isAdbConnected = conn != null && conn.protocol != DeviceProtocol.FASTBOOT_USB

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> if (uri != null) onPickFile(uri) },
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.tertiary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiary,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("OTA Sideload & Instalador APK", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Usa o Seletor de Arquivos do Android (SAF) — zero permissão ampla de armazenamento.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = {
                                    filePicker.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/vnd.android.package-archive",
                                            "application/octet-stream",
                                            "*/*",
                                        )
                                    )
                                },
                                enabled = !isInspectingFile,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("ota_pick_file_button"),
                            ) {
                                if (isInspectingFile) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Analisando...")
                                } else {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Selecionar .zip / .apk")
                                }
                            }
                            FilledTonalButton(
                                onClick = onRebootToSideload,
                                enabled = isAdbConnected && !(conn?.isSideloadMode ?: false),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.height(50.dp),
                            ) {
                                Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sideload")
                            }
                        }
                    }
                }
            }

            if (transferProgress != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(transferProgress.label, style = MaterialTheme.typography.titleMedium)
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

            if (inspectedFile == null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp),
                            )
                            Text("Verificador SHA-256 & Manifesto OTA", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Escolha qualquer pacote OTA (.zip), app (.apk) ou imagem (.img) para calcular o hash SHA-256 real e inspecionar metadados AOSP (payload_properties.txt e META-INF/com/android/metadata) mesmo antes de conectar o aparelho.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                item {
                    ExpressiveSectionHeader(title = "Pacote Inspecionado")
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (inspectedFile.isApk) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.tertiaryContainer
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        if (inspectedFile.isApk) Icons.Filled.Android else Icons.Filled.SystemUpdate,
                                        contentDescription = null,
                                        tint = if (inspectedFile.isApk) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        inspectedFile.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        buildString {
                                            append(OtaInspector.formatBytes(inspectedFile.sizeBytes))
                                            if (inspectedFile.zipEntryCount > 0) append(" • ${inspectedFile.zipEntryCount} entradas")
                                            if (inspectedFile.hasUpdaterScript) append(" • updater-script")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "SHA-256",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        SelectionContainer {
                                            Text(
                                                inspectedFile.sha256,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(inspectedFile.sha256))
                                            onCopied()
                                        }
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar hash SHA-256")
                                    }
                                }
                            }

                            if (inspectedFile.isZip && isAdbConnected && !(conn?.isSideloadMode ?: false)) {
                                Text(
                                    text = "Aviso: o aparelho está em Android ADB normal. Reinicie em Recovery > Apply update from ADB (Sideload) para liberar o envio da OTA.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (inspectedFile.isZip) {
                                    Button(
                                        onClick = onStartOtaSideload,
                                        enabled = isAdbConnected && (conn?.isSideloadMode == true) && !inspectedFile.isApk && transferProgress == null,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("start_ota_sideload_button"),
                                    ) {
                                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Iniciar Sideload")
                                    }
                                }
                                if (inspectedFile.isApk) {
                                    Button(
                                        onClick = onInstallApk,
                                        enabled = isAdbConnected && !(conn?.isSideloadMode ?: false) && transferProgress == null,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("install_apk_button"),
                                    ) {
                                        Icon(Icons.Outlined.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Instalar APK")
                                    }
                                }
                            }
                        }
                    }
                }

                if (inspectedFile.otaMetadata.isNotEmpty()) {
                    item {
                        ExpressiveSectionHeader(title = "META-INF/com/android/metadata")
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                inspectedFile.otaMetadata.forEach { (k, v) ->
                                    Text(
                                        "$k = $v",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }

                if (inspectedFile.payloadProperties.isNotEmpty()) {
                    item {
                        ExpressiveSectionHeader(title = "payload_properties.txt")
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                inspectedFile.payloadProperties.forEach { (k, v) ->
                                    Text(
                                        "$k = $v",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Sideload Guide Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Fluxo OTA Sideload (Open Source)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "1. Reinicie o aparelho alvo em Recovery e selecione \"Apply update from ADB\".\n2. Conecte via USB OTG e aceite a interface ADB na aba Dispositivo.\n3. Escolha o .zip OTA acima, valide o SHA-256 e inicie o sideload.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
