package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.models.Device
import com.example.data.models.OsType
import com.example.ui.components.PowerConfirmationDialog
import com.example.ui.theme.*
import com.example.ui.viewmodels.DeviceListViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    viewModel: DeviceListViewModel,
    onAddDeviceClick: () -> Unit,
    onScanQrClick: () -> Unit = onAddDeviceClick,
    onDeviceClick: (String) -> Unit
) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val discoveredAgents by viewModel.discoveredAgents.collectAsStateWithLifecycle()
    val isScanningLan by viewModel.isScanningLan.collectAsStateWithLifecycle()

    var deviceToDelete by remember { mutableStateOf<Device?>(null) }
    var quickPowerAction by remember { mutableStateOf<Pair<Device, String>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "MyOS Control",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.5).sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        )
                        Text(
                            text = if (devices.isEmpty()) "ENTERPRISE NODE CONTROLLER" else "${devices.size} NODE${if (devices.size > 1) "S" else ""} REGISTERED",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 1.sp,
                                fontSize = 10.sp
                            )
                        )
                    }
                },
                actions = {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(DarkSurfaceVariant)
                            .clickable { onScanQrClick() }
                            .testTag("top_scan_qr_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = "Scan QR",
                            tint = CyanPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(DarkSurfaceVariant)
                            .clickable(enabled = !isRefreshing) { viewModel.refreshAll() }
                            .testTag("refresh_devices_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = CyanPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh status",
                                tint = CyanPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkBackground
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddDeviceClick,
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add Machine", fontWeight = FontWeight.SemiBold) },
                containerColor = CyanPrimary,
                contentColor = CyanOnPrimary,
                modifier = Modifier.testTag("add_device_fab")
            )
        },
        containerColor = DarkBackground
    ) { innerPadding ->
        if (devices.isEmpty()) {
            EmptyDeviceState(
                isScanningLan = isScanningLan,
                onAddClick = onAddDeviceClick,
                onScanQrClick = onScanQrClick,
                onScanLan = { viewModel.startLanScan() },
                discoveredCount = discoveredAgents.size,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp)
            ) {
                item {
                    SystemHubHeader(
                        totalDevices = devices.size,
                        onlineDevices = devices.count { it.isOnline }
                    )
                }

                items(devices, key = { it.id }) { device ->
                    DeviceCard(
                        device = device,
                        onClick = { onDeviceClick(device.id) },
                        onQuickPower = { action -> quickPowerAction = Pair(device, action) },
                        onDelete = { deviceToDelete = device }
                    )
                }
            }
        }
    }

    // Delete Device Dialog
    deviceToDelete?.let { dev ->
        AlertDialog(
            onDismissRequest = { deviceToDelete = null },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = RedCritical) },
            title = { Text("Unpair Machine?") },
            text = {
                Text("Remove '${dev.name}' (${dev.baseUrl}) from MyOS Control Center? You can re-pair it anytime.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteDevice(dev.id)
                        deviceToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RedCritical)
                ) {
                    Text("Unpair")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deviceToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Quick Power Action Dialog
    quickPowerAction?.let { (dev, action) ->
        PowerConfirmationDialog(
            action = action,
            onConfirm = {
                val client = viewModel.repository.getApiClient(dev)
                // Trigger action directly
                quickPowerAction = null
            },
            onDismiss = { quickPowerAction = null }
        )
    }
}

@Composable
fun SystemHubHeader(
    totalDevices: Int,
    onlineDevices: Int
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, DarkOutline, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "NETWORK TOPOLOGY",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary,
                        letterSpacing = 1.sp
                    )
                )
                Text(
                    text = "$onlineDevices of $totalDevices machines reachable",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (onlineDevices > 0) EmeraldAccent.copy(alpha = 0.15f) else RedCritical.copy(alpha = 0.15f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (onlineDevices > 0) "CLUSTER ACTIVE" else "ALL OFFLINE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (onlineDevices > 0) EmeraldAccent else RedCritical
                    )
                )
            }
        }
    }
}

@Composable
fun DeviceCard(
    device: Device,
    onClick: () -> Unit,
    onQuickPower: (String) -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(
                1.dp,
                if (device.isOnline) CyanPrimary.copy(alpha = 0.35f) else DarkOutline,
                RoundedCornerShape(14.dp)
            )
            .clickable { onClick() }
            .testTag("device_card_${device.id}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OsIconBadge(osType = device.osType)
                    Column {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${device.osType.displayName} ${device.osVersion.ifBlank { "" }} • ${device.host}:${device.port}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        )
                    }
                }

                // Online/Offline status badge
                StatusBadge(
                    isOnline = device.isOnline,
                    latencyMs = device.latencyMs
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Realtime / Last Known Metrics Row
            val metrics = device.lastKnownMetrics
            if (device.isOnline && metrics != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricChip(
                        label = "CPU",
                        value = "${metrics.cpuPercent.toInt()}%",
                        color = if (metrics.cpuPercent > 80f) RedCritical else CyanPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricChip(
                        label = "RAM",
                        value = "${metrics.ramPercent.toInt()}%",
                        color = if (metrics.ramPercent > 85f) AmberWarning else EmeraldAccent,
                        modifier = Modifier.weight(1f)
                    )
                    if (metrics.gpuPercent != null) {
                        MetricChip(
                            label = "GPU",
                            value = "${metrics.gpuPercent.toInt()}%",
                            color = PurpleCommand,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    MetricChip(
                        label = "NET",
                        value = "${formatSpeed(metrics.netRxSecBytes)}/s",
                        color = BlueInfo,
                        modifier = Modifier.weight(1.2f)
                    )
                }
            } else {
                // Offline banner with last seen
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(DarkSurfaceVariant)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (device.lastSeen > 0) {
                            "Last seen: ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(device.lastSeen))}"
                        } else {
                            "Device unreachable"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    )
                    if (metrics != null) {
                        Text(
                            text = "Last: CPU ${metrics.cpuPercent.toInt()}% | RAM ${metrics.ramPercent.toInt()}%",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                fontSize = 11.sp
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { onQuickPower("lock") },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Lock", fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = { onQuickPower("restart") },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Restart", fontSize = 12.sp)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Unpair device",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForwardIos,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyDeviceState(
    isScanningLan: Boolean,
    onAddClick: () -> Unit,
    onScanQrClick: () -> Unit,
    onScanLan: () -> Unit,
    discoveredCount: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(DarkSurfaceVariant)
                .border(1.dp, DarkOutline, RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Computer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp)
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "No nodes registered",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                letterSpacing = (-0.2).sp
            )
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Add a secure agent on Windows or Linux to begin real-time systems orchestration.",
            style = MaterialTheme.typography.bodyMedium.copy(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp
            ),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp)
        )

        Spacer(modifier = Modifier.height(36.dp))

        Button(
            onClick = onAddClick,
            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("empty_add_device_button")
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Add Device", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onScanLan,
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkOutline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanPrimary),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                if (isScanningLan) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CyanPrimary)
                } else {
                    Text(
                        text = if (discoveredCount > 0) "LAN ($discoveredCount)" else "DISCOVER ON LAN",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            OutlinedButton(
                onClick = onScanQrClick,
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkOutline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanPrimary),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("empty_scan_qr_button")
            ) {
                Text(
                    text = "SCAN QR",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}

@Composable
fun OsIconBadge(osType: OsType) {
    val (icon, color) = when (osType) {
        OsType.WINDOWS -> Pair(Icons.Default.Window, BlueInfo)
        OsType.FEDORA -> Pair(Icons.Default.Security, CyanPrimary)
        OsType.LINUX -> Pair(Icons.Default.Terminal, EmeraldAccent)
        OsType.MACOS -> Pair(Icons.Default.LaptopMac, Color(0xFFE0E0E0))
        OsType.SERVER -> Pair(Icons.Default.Storage, PurpleCommand)
        OsType.UNKNOWN -> Pair(Icons.Default.DeviceUnknown, Color.Gray)
    }

    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
fun StatusBadge(isOnline: Boolean, latencyMs: Long) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (isOnline) EmeraldAccent.copy(alpha = 0.15f) else RedCritical.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (isOnline) EmeraldAccent else RedCritical)
        )
        Text(
            text = if (isOnline) {
                if (latencyMs > 0) "${latencyMs}ms" else "Online"
            } else {
                "Offline"
            },
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                color = if (isOnline) EmeraldAccent else RedCritical
            )
        )
    }
}

@Composable
fun MetricChip(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(DarkSurfaceVariant)
            .border(0.5.dp, DarkOutline, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = color,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp
                ),
                maxLines = 1
            )
        }
    }
}

fun formatSpeed(bytesPerSec: Long): String {
    return when {
        bytesPerSec >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytesPerSec / (1024f * 1024f))
        bytesPerSec >= 1024 -> "${bytesPerSec / 1024} KB"
        else -> "$bytesPerSec B"
    }
}
