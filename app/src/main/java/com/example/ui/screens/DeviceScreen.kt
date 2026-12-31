package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.CommandHistoryEntity
import com.example.domain.ConnectionState
import com.example.domain.DetectedUsbDevice
import com.example.domain.DeviceInfo
import com.example.domain.DeviceProtocol
import com.example.domain.DiscoveredWifiDevice
import com.example.domain.HostCapabilities
import com.example.domain.RebootTarget
import com.example.domain.RsaKeyDetails
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.ExpressiveSectionHeader
import com.example.ui.components.ExpressiveStatTile
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceScreen(
    connectionState: ConnectionState,
    deviceInfo: DeviceInfo,
    isFetchingInfo: Boolean,
    usbDevices: List<DetectedUsbDevice>,
    wifiDevices: List<DiscoveredWifiDevice>,
    isScanningWifi: Boolean,
    hostCapabilities: HostCapabilities,
    rsaKeyDetails: RsaKeyDetails?,
    lastTcpHost: String,
    lastTcpPort: Int,
    recentHistory: List<CommandHistoryEntity>,
    onRefreshUsb: () -> Unit,
    onConnectUsb: (DetectedUsbDevice) -> Unit,
    onConnectTcp: (String, Int) -> Unit,
    onToggleWifiScan: () -> Unit,
    onDisconnect: () -> Unit,
    onRefreshInfo: () -> Unit,
    onReboot: (RebootTarget) -> Unit,
    onOpenRsaSheet: () -> Unit,
    onJumpToShell: () -> Unit,
    onJumpToFastboot: () -> Unit,
    onJumpToOta: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tcpHost by remember(lastTcpHost) { mutableStateOf(lastTcpHost) }
    var tcpPortText by remember(lastTcpPort) { mutableStateOf(lastTcpPort.toString()) }
    var showTcpForm by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Expressive Hero Banner
            item {
                HeroConnectionCard(
                    connectionState = connectionState,
                    onRefreshUsb = onRefreshUsb,
                    onToggleTcp = { showTcpForm = !showTcpForm },
                    onDisconnect = onDisconnect,
                )
            }

            // Expandable Wi-Fi TCP Form
            item {
                AnimatedVisibility(
                    visible = showTcpForm,
                    enter = expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                ) {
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
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Wifi,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                                Text("Conectar ADB via Wi-Fi (TCP)", style = MaterialTheme.typography.titleMedium)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = tcpHost,
                                    onValueChange = { tcpHost = it },
                                    label = { Text("IP ou Hostname") },
                                    placeholder = { Text("192.168.1.42") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("tcp_host_input"),
                                )
                                OutlinedTextField(
                                    value = tcpPortText,
                                    onValueChange = { tcpPortText = it.filter(Char::isDigit).take(5) },
                                    label = { Text("Porta") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .width(96.dp)
                                        .testTag("tcp_port_input"),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = {
                                        val port = tcpPortText.toIntOrNull() ?: 5555
                                        onConnectTcp(tcpHost, port)
                                        showTcpForm = false
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("tcp_connect_button"),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text("Conectar")
                                }
                                FilledTonalButton(
                                    onClick = onToggleWifiScan,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("wifi_mdns_scan_button"),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.Radar,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isScanningWifi) "Parar" else "mDNS")
                                }
                            }
                            Text(
                                text = "Dica: com cabo USB conectado em um PC ou outro Android, ative `adb tcpip 5555` para usar ADB TCP direto sem fio.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (wifiDevices.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    wifiDevices.forEach { dev ->
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    tcpHost = dev.host
                                                    tcpPortText = dev.port.toString()
                                                    onConnectTcp(dev.host, dev.port)
                                                    showTcpForm = false
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(dev.serviceName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        "${dev.host}:${dev.port} • ${dev.serviceType}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.tertiary,
                                                    )
                                                }
                                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Connected Device Telemetry
            if (connectionState is ConnectionState.Connected) {
                item {
                    ExpressiveSectionHeader(
                        title = "Telemetria do Alvo",
                        subtitle = connectionState.banner,
                        trailing = {
                            if (connectionState.protocol != DeviceProtocol.FASTBOOT_USB && !connectionState.isSideloadMode) {
                                IconButton(
                                    onClick = onRefreshInfo,
                                    enabled = !isFetchingInfo,
                                ) {
                                    if (isFetchingInfo) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Filled.Refresh, contentDescription = "Atualizar informações")
                                    }
                                }
                            }
                        },
                    )
                }

                if (connectionState.protocol != DeviceProtocol.FASTBOOT_USB && !connectionState.isSideloadMode) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ExpressiveStatTile(
                                    label = "Modelo",
                                    value = deviceInfo.model,
                                    icon = Icons.Filled.PhoneAndroid,
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                ExpressiveStatTile(
                                    label = "Android / SDK",
                                    value = "${deviceInfo.androidVersion} (API ${deviceInfo.sdkLevel})",
                                    icon = Icons.Filled.Memory,
                                    accent = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val battLabel = deviceInfo.batteryLevel?.let { "$it% • ${deviceInfo.batteryTempC ?: "—"}°C" } ?: "—"
                                ExpressiveStatTile(
                                    label = "Bateria",
                                    value = battLabel,
                                    icon = Icons.Filled.BatteryChargingFull,
                                    accent = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f),
                                )
                                ExpressiveStatTile(
                                    label = "Armazenamento",
                                    value = deviceInfo.storageSummary,
                                    icon = Icons.Filled.Storage,
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    InfoKeyRow("Fabricante", deviceInfo.manufacturer)
                                    InfoKeyRow("Codinome", deviceInfo.codename)
                                    InfoKeyRow("Patch de Segurança", deviceInfo.securityPatch)
                                    InfoKeyRow("Arquitetura ABI", deviceInfo.abi)
                                    InfoKeyRow("Slot Ativo", deviceInfo.bootloaderSlot)
                                    InfoKeyRow("Resolução", deviceInfo.resolution)
                                    InfoKeyRow("Kernel", deviceInfo.kernel)
                                    InfoKeyRow("Serial", deviceInfo.serial)
                                    InfoKeyRow("Root (su)", if (deviceInfo.isRooted) "Detectado" else "Não detectado")
                                }
                            }
                        }
                    }
                } else if (connectionState.isSideloadMode) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    "Recovery em modo ADB Sideload",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                                Text(
                                    "Abra a aba OTA & APK, selecione seu pacote .zip e toque em Iniciar Sideload.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                                Button(onClick = onJumpToOta, shape = RoundedCornerShape(14.dp)) {
                                    Text("Ir para OTA & APK")
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    "Dispositivo em modo Fastboot",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    "Use a aba Fastboot para ler getvar:all, alternar slots A/B, flashear partições ou reiniciar.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Button(onClick = onJumpToFastboot, shape = RoundedCornerShape(14.dp)) {
                                    Text("Abrir Painel Fastboot")
                                }
                            }
                        }
                    }
                }

                // Quick Reboot Strip
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExpressiveSectionHeader(title = "Reinicialização Rápida")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RebootTarget.entries.forEach { target ->
                                AssistChip(
                                    onClick = { onReboot(target) },
                                    label = { Text(target.label) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.RestartAlt,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Detected USB Devices Section
            item {
                ExpressiveSectionHeader(
                    title = "Dispositivos USB OTG",
                    subtitle = "${usbDevices.size} interface(s) ADB/Fastboot detectada(s)",
                    trailing = {
                        IconButton(
                            onClick = onRefreshUsb,
                            modifier = Modifier.testTag("refresh_usb_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.cd_refresh_usb))
                        }
                    },
                )
            }

            if (usbDevices.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.Usb,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Text("Aguardando cabo USB OTG", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Conecte um Android com Depuração USB ou Bootloader/Fastboot ativo usando um cabo OTG, ou use ADB via Wi-Fi acima.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = onJumpToShell,
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text("Abrir Shell")
                                }
                                OutlinedButton(
                                    onClick = onJumpToOta,
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text("Inspecionar OTA")
                                }
                            }
                        }
                    }
                }
            } else {
                items(usbDevices, key = { it.deviceName }) { dev ->
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val isFastboot = dev.protocol == DeviceProtocol.FASTBOOT_USB
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isFastboot) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.primaryContainer
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isFastboot) Icons.Filled.Bolt else Icons.Filled.Usb,
                                    contentDescription = null,
                                    tint = if (isFastboot) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.displayTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${if (isFastboot) "FASTBOOT" else "ADB"} • ${dev.vidPidHex}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = { onConnectUsb(dev) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text(if (dev.hasPermission) "Conectar" else "Permitir")
                            }
                        }
                    }
                }
            }

            // Host Device & RSA Key Readiness
            item {
                ExpressiveSectionHeader(title = "Ambiente Local Open Source")
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Smartphone,
                                contentDescription = null,
                                tint = if (hostCapabilities.supportsUsbHost) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                if (hostCapabilities.supportsUsbHost) "USB Host Ativo" else "Sem USB Host",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "Android ${hostCapabilities.androidVersion} • ${hostCapabilities.primaryAbi}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onOpenRsaSheet)
                            .testTag("rsa_status_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("Chave RSA-2048", style = MaterialTheme.typography.titleSmall)
                            Text(
                                rsaKeyDetails?.fingerprintSha256?.take(14)?.plus("…") ?: "Gerando...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Recent Commands Summary
            if (recentHistory.isNotEmpty()) {
                item {
                    ExpressiveSectionHeader(title = "Atividade Recente")
                }
                items(recentHistory.take(4), key = { it.id }) { item ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (item.success) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.error
                                    ),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.command,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${item.protocol} • ${item.outputPreview}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun HeroConnectionCard(
    connectionState: ConnectionState,
    onRefreshUsb: () -> Unit,
    onToggleTcp: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_connect_hero_1798750149366)
    } else {
        null
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        tonalElevation = 2.dp,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = R.drawable.img_connect_hero_1798750149366,
                contentDescription = stringResource(R.string.cd_connect_hero),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0A0F14).copy(alpha = 0.45f),
                                Color(0xFF0A0F14).copy(alpha = 0.78f),
                                Color(0xFF0A0F14).copy(alpha = 0.96f),
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ConnectionStatusPill(state = connectionState)
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.12f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Outlined.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                "Sem Limites",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val headline = when (connectionState) {
                        is ConnectionState.Connected -> connectionState.target
                        is ConnectionState.Connecting -> "Conectando..."
                        is ConnectionState.AwaitingAuth -> "Confirme no aparelho"
                        is ConnectionState.Error -> "Falha na conexão"
                        ConnectionState.Disconnected -> "Suite AOSP no bolso"
                    }
                    val subtitle = when (connectionState) {
                        is ConnectionState.Connected -> "Sessão ativa via ${connectionState.protocol.name.replace('_', ' ')}."
                        is ConnectionState.Connecting -> connectionState.detail
                        is ConnectionState.AwaitingAuth -> "Aceite a chave RSA de depuração USB na tela do alvo."
                        is ConnectionState.Error -> connectionState.message
                        ConnectionState.Disconnected -> "ADB, Fastboot, Shell, Logcat e OTA Sideload open source."
                    }
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (connectionState is ConnectionState.Connected) {
                        Button(
                            onClick = onDisconnect,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("hero_disconnect_button"),
                        ) {
                            Icon(Icons.Outlined.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Desconectar")
                        }
                    } else {
                        Button(
                            onClick = onRefreshUsb,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("hero_scan_usb_button"),
                        ) {
                            Icon(Icons.Filled.Usb, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Buscar USB")
                        }
                    }
                    FilledTonalButton(
                        onClick = onToggleTcp,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("hero_wifi_adb_button"),
                    ) {
                        Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Wi-Fi TCP")
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoKeyRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
