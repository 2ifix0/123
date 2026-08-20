package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.network.WsConnectionState
import com.example.data.models.*
import com.example.ui.components.PowerConfirmationDialog
import com.example.ui.theme.*
import com.example.ui.viewmodels.ControlSection
import com.example.ui.viewmodels.DeviceDetailViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    viewModel: DeviceDetailViewModel,
    onNavigateBack: () -> Unit
) {
    val device by viewModel.device.collectAsStateWithLifecycle()
    val activeSection by viewModel.activeSection.collectAsStateWithLifecycle()
    val metrics by viewModel.currentMetrics.collectAsStateWithLifecycle()
    val wsState by viewModel.wsState.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()

    var pendingPowerAction by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearUserMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = device?.name ?: "Remote Host",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            // WS Indicator
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (wsState) {
                                            WsConnectionState.CONNECTED -> EmeraldAccent
                                            WsConnectionState.CONNECTING, WsConnectionState.RECONNECTING -> AmberWarning
                                            else -> RedCritical
                                        }
                                    )
                            )
                        }
                        Text(
                            text = "${device?.osType?.displayName ?: "OS"} • ${device?.baseUrl ?: ""}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.loadProcesses() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkSurface)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = DarkBackground
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Dynamic Capabilities / Section Bar
            ControlSectionTabBar(
                device = device,
                selectedSection = activeSection,
                onSelectSection = { viewModel.activeSection.value = it }
            )

            // Section Content
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (activeSection) {
                    ControlSection.OVERVIEW -> {
                        OverviewSection(
                            device = device,
                            metrics = metrics,
                            wsState = wsState,
                            onPowerAction = { pendingPowerAction = it },
                            onOpenTerminal = { viewModel.activeSection.value = ControlSection.TERMINAL },
                            onOpenProcesses = { viewModel.activeSection.value = ControlSection.PROCESSES }
                        )
                    }
                    ControlSection.MONITORING -> {
                        MonitoringTelemetrySection(
                            viewModel = viewModel,
                            metrics = metrics
                        )
                    }
                    ControlSection.PROCESSES -> {
                        ProcessesSection(viewModel = viewModel)
                    }
                    ControlSection.APPLICATIONS -> {
                        ApplicationsSection(viewModel = viewModel)
                    }
                    ControlSection.FILES -> {
                        FileManagerSection(viewModel = viewModel)
                    }
                    ControlSection.TERMINAL -> {
                        TerminalSection(viewModel = viewModel)
                    }
                    ControlSection.NETWORK_VPN -> {
                        NetworkVpnSection(viewModel = viewModel)
                    }
                    ControlSection.SCREENSHOT -> {
                        ScreenshotSection(viewModel = viewModel)
                    }
                    ControlSection.SERVICES_DOCKER -> {
                        ServicesDockerSection(viewModel = viewModel)
                    }
                    ControlSection.AI_DIAGNOSTICS -> {
                        AiDiagnosticsSection(viewModel = viewModel)
                    }
                }
            }
        }
    }

    // Power Dialog
    pendingPowerAction?.let { action ->
        PowerConfirmationDialog(
            action = action,
            onConfirm = {
                viewModel.executePowerAction(action)
                pendingPowerAction = null
            },
            onDismiss = { pendingPowerAction = null }
        )
    }
}

@Composable
fun ControlSectionTabBar(
    device: Device?,
    selectedSection: ControlSection,
    onSelectSection: (ControlSection) -> Unit
) {
    val sections = remember(device) {
        ControlSection.values().filter { section ->
            when (section) {
                ControlSection.OVERVIEW, ControlSection.MONITORING -> true
                ControlSection.PROCESSES -> device?.hasCapability(DeviceCapabilities.PROCESSES) != false
                ControlSection.APPLICATIONS -> device?.hasCapability(DeviceCapabilities.APPLICATIONS) != false
                ControlSection.FILES -> device?.hasCapability(DeviceCapabilities.FILES) != false
                ControlSection.TERMINAL -> device?.hasCapability(DeviceCapabilities.TERMINAL) != false
                ControlSection.NETWORK_VPN -> device?.hasCapability(DeviceCapabilities.NETWORK) != false || device?.hasCapability(DeviceCapabilities.VPN) != false
                ControlSection.SCREENSHOT -> device?.hasCapability(DeviceCapabilities.SCREENSHOT) != false
                ControlSection.SERVICES_DOCKER -> device?.hasCapability(DeviceCapabilities.SERVICES) != false || device?.hasCapability(DeviceCapabilities.DOCKER) != false
                ControlSection.AI_DIAGNOSTICS -> true
            }
        }
    }

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(DarkSurfaceVariant)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(sections) { section ->
            val isSelected = section == selectedSection
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) CyanPrimary else DarkSurface)
                    .border(
                        1.dp,
                        if (isSelected) CyanPrimary else DarkOutline,
                        RoundedCornerShape(8.dp)
                    )
                    .clickable { onSelectSection(section) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) CyanOnPrimary else MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        }
    }
}

// 1. Overview Section
@Composable
fun OverviewSection(
    device: Device?,
    metrics: RealtimeMetrics?,
    wsState: WsConnectionState,
    onPowerAction: (String) -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenProcesses: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Connection & Stream State Banner
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, DarkOutline, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "TELEMETRY STREAM",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = CyanPrimary,
                                letterSpacing = 1.sp
                            )
                        )
                        Text(
                            text = when (wsState) {
                                WsConnectionState.CONNECTED -> "Realtime WebSocket connected"
                                WsConnectionState.CONNECTING -> "Connecting WebSocket stream..."
                                WsConnectionState.RECONNECTING -> "Reconnecting to Agent..."
                                else -> "Polling via HTTPS endpoint"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (wsState == WsConnectionState.CONNECTED) EmeraldAccent.copy(alpha = 0.15f) else AmberWarning.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (wsState == WsConnectionState.CONNECTED) "LIVE" else "POLLING",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (wsState == WsConnectionState.CONNECTED) EmeraldAccent else AmberWarning
                            )
                        )
                    }
                }
            }
        }

        // Live Realtime Gauges
        item {
            if (metrics != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GaugeCard(
                        title = "CPU LOAD",
                        percent = metrics.cpuPercent,
                        subtitle = "${metrics.cpuCores} cores",
                        color = if (metrics.cpuPercent > 80f) RedCritical else CyanPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    GaugeCard(
                        title = "RAM USAGE",
                        percent = metrics.ramPercent,
                        subtitle = "${formatBytes(metrics.ramUsedBytes)} / ${formatBytes(metrics.ramTotalBytes)}",
                        color = if (metrics.ramPercent > 85f) AmberWarning else EmeraldAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GaugeCard(
                        title = "GPU ENGINE",
                        percent = metrics.gpuPercent ?: 0f,
                        subtitle = metrics.gpuName ?: "Integrated",
                        color = PurpleCommand,
                        modifier = Modifier.weight(1f)
                    )
                    GaugeCard(
                        title = "NETWORK RX",
                        percent = ((metrics.netRxSecBytes / (1024f * 1024f)) * 10f).coerceIn(0f, 100f),
                        subtitle = "${formatSpeed(metrics.netRxSecBytes)}/s",
                        color = BlueInfo,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Awaiting real metrics from agent...",
                            style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                }
            }
        }

        // Power Management Section
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, DarkOutline, RoundedCornerShape(12.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "POWER MANAGEMENT",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary,
                            letterSpacing = 1.sp
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PowerButton(label = "Lock", icon = Icons.Default.Lock, onClick = { onPowerAction("lock") }, modifier = Modifier.weight(1f))
                        PowerButton(label = "Sleep", icon = Icons.Default.Bedtime, onClick = { onPowerAction("sleep") }, modifier = Modifier.weight(1f))
                        PowerButton(label = "Hibernate", icon = Icons.Default.ModeNight, onClick = { onPowerAction("hibernate") }, modifier = Modifier.weight(1f))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PowerButton(
                            label = "Restart",
                            icon = Icons.Default.RestartAlt,
                            onClick = { onPowerAction("restart") },
                            color = AmberWarning,
                            modifier = Modifier.weight(1f)
                        )
                        PowerButton(
                            label = "Shutdown",
                            icon = Icons.Default.PowerSettingsNew,
                            onClick = { onPowerAction("shutdown") },
                            color = RedCritical,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Quick Launchers
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenTerminal,
                    colors = ButtonDefaults.buttonColors(containerColor = DarkSurfaceVariant),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Terminal, contentDescription = null, tint = CyanPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Interactive PTY", color = Color.White)
                }

                Button(
                    onClick = onOpenProcesses,
                    colors = ButtonDefaults.buttonColors(containerColor = DarkSurfaceVariant),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.List, contentDescription = null, tint = EmeraldAccent)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kill Processes", color = Color.White)
                }
            }
        }
    }
}

@Composable
fun GaugeCard(
    title: String,
    percent: Float,
    subtitle: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.border(1.dp, DarkOutline, RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${percent.toInt()}%",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = color,
                    fontFamily = FontFamily.Monospace
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (percent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = color,
                trackColor = DarkSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PowerButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    color: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(label, fontSize = 11.sp, color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

// 2. Monitoring & Telemetry Section
@Composable
fun MonitoringTelemetrySection(
    viewModel: DeviceDetailViewModel,
    metrics: RealtimeMetrics?
) {
    val cpuHistory by viewModel.cpuHistory.collectAsStateWithLifecycle()
    val ramHistory by viewModel.ramHistory.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, DarkOutline, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "CPU UTILIZATION HISTORY",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary,
                            letterSpacing = 1.sp
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SparklineGraph(data = cpuHistory, color = CyanPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Current: ${metrics?.cpuPercent?.toInt() ?: 0}% • ${metrics?.cpuFreqMhz?.toInt() ?: 0} MHz",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, DarkOutline, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "RAM ALLOCATION HISTORY",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = EmeraldAccent,
                            letterSpacing = 1.sp
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SparklineGraph(data = ramHistory, color = EmeraldAccent)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Allocated: ${formatBytes(metrics?.ramUsedBytes ?: 0L)} / ${formatBytes(metrics?.ramTotalBytes ?: 0L)} (${metrics?.ramPercent?.toInt() ?: 0}%)",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    )
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, DarkOutline, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "STORAGE VOLUMES & PARTITIONS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = CyanPrimary,
                            letterSpacing = 1.sp
                        )
                    )

                    if (metrics != null && metrics.disks.isNotEmpty()) {
                        metrics.disks.forEach { disk ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(disk.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("${disk.percent.toInt()}% (${formatBytes(disk.usedBytes)} / ${formatBytes(disk.totalBytes)})", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                }
                                LinearProgressIndicator(
                                    progress = { (disk.percent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                    color = if (disk.percent > 90f) RedCritical else CyanPrimary,
                                    trackColor = DarkSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Text("No disk partitions reported by agent.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun SparklineGraph(data: List<Float>, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(70.dp)
            .background(DarkSurfaceVariant, RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        if (data.isEmpty()) {
            Text(
                "Accumulating telemetry...",
                modifier = Modifier.align(Alignment.Center),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                val stepX = if (data.size > 1) size.width / (data.size - 1) else size.width
                val path = androidx.compose.ui.graphics.Path()
                data.forEachIndexed { index, value ->
                    val x = index * stepX
                    val y = size.height - (value / 100f * size.height)
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = color,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f)
                )
            }
        }
    }
}

// 3. Process Manager Section
@Composable
fun ProcessesSection(viewModel: DeviceDetailViewModel) {
    val processes by viewModel.processes.collectAsStateWithLifecycle()
    val searchQuery by viewModel.processSearchQuery.collectAsStateWithLifecycle()
    val sortBy by viewModel.processSortBy.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingProcesses.collectAsStateWithLifecycle()

    var processToKill by remember { mutableStateOf<ProcessItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadProcesses()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Search and Sort
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.processSearchQuery.value = it },
                label = { Text("Filter processes...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )

            IconButton(onClick = { viewModel.loadProcesses() }, enabled = !isLoading) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh processes")
                }
            }
        }

        val filtered = remember(processes, searchQuery, sortBy) {
            val list = if (searchQuery.isBlank()) processes else processes.filter { it.name.contains(searchQuery, ignoreCase = true) || it.pid.toString().contains(searchQuery) }
            when (sortBy) {
                "cpu" -> list.sortedByDescending { it.cpuPercent }
                "ram" -> list.sortedByDescending { it.memoryBytes }
                "name" -> list.sortedBy { it.name.lowercase() }
                else -> list.sortedBy { it.pid }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(filtered, key = { it.pid }) { proc ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().border(0.5.dp, DarkOutline, RoundedCornerShape(8.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(proc.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(
                                "PID: ${proc.pid} • User: ${proc.user} • RAM: ${formatBytes(proc.memoryBytes)}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "${proc.cpuPercent.toInt()}% CPU",
                                fontWeight = FontWeight.Bold,
                                color = if (proc.cpuPercent > 10f) AmberWarning else CyanPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp
                            )
                            IconButton(
                                onClick = { processToKill = proc },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Kill", tint = RedCritical, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    processToKill?.let { proc ->
        AlertDialog(
            onDismissRequest = { processToKill = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = RedCritical) },
            title = { Text("Terminate Process?") },
            text = { Text("Kill process '${proc.name}' (PID: ${proc.pid})?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.killProcess(proc.pid, force = true)
                        processToKill = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RedCritical)
                ) {
                    Text("Kill Forcefully")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { processToKill = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

// 4. Applications Section
@Composable
fun ApplicationsSection(viewModel: DeviceDetailViewModel) {
    val apps by viewModel.applications.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingApps.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadApplications()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("REGISTERED APPLICATIONS", fontWeight = FontWeight.Bold, color = CyanPrimary, fontSize = 12.sp)
            IconButton(onClick = { viewModel.loadApplications() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh")
            }
        }

        if (isLoading && apps.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CyanPrimary)
            }
        } else if (apps.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No applications configured in agent manifest.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(apps, key = { it.id }) { app ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, DarkOutline, RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(app.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(app.category, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(
                                onClick = { viewModel.launchApplication(app.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Launch", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// 5. File Manager Section
@Composable
fun FileManagerSection(viewModel: DeviceDetailViewModel) {
    val currentPath by viewModel.currentPath.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingFiles.collectAsStateWithLifecycle()
    val editorContent by viewModel.fileEditorContent.collectAsStateWithLifecycle()

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var fileToDelete by remember { mutableStateOf<FileItem?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadFiles()
    }

    if (editorContent != null) {
        // Text File Editor
        var editBuffer by remember(editorContent) { mutableStateOf(editorContent!!.second) }
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    editorContent!!.first,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    maxLines = 1
                )
                Row {
                    Button(onClick = { viewModel.saveFileEditor(editorContent!!.first, editBuffer) }) {
                        Text("Save")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = { viewModel.closeFileEditor() }) {
                        Text("Close")
                    }
                }
            }
            OutlinedTextField(
                value = editBuffer,
                onValueChange = { editBuffer = it },
                modifier = Modifier.fillMaxSize(),
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            )
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Path Breadcrumbs & Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = { viewModel.navigateUp() }) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Up")
                    }
                    Text(
                        currentPath,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row {
                    IconButton(onClick = { showNewFolderDialog = true }) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder")
                    }
                    IconButton(onClick = { viewModel.loadFiles(currentPath) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CyanPrimary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(files, key = { it.path }) { file ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = DarkSurface),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (file.isDir) {
                                        viewModel.loadFiles(file.path)
                                    } else {
                                        viewModel.openFileEditor(file)
                                    }
                                }
                                .border(0.5.dp, DarkOutline, RoundedCornerShape(8.dp))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (file.isDir) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (file.isDir) CyanPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Column {
                                        Text(file.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            if (file.isDir) "Directory • ${file.permissions}" else "${formatBytes(file.sizeBytes)} • ${file.permissions}",
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                IconButton(onClick = { fileToDelete = file }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = RedCritical, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Directory") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createFolder(newFolderName)
                    newFolderName = ""
                    showNewFolderDialog = false
                }) {
                    Text("Create")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showNewFolderDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    fileToDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { fileToDelete = null },
            title = { Text("Delete ${if (f.isDir) "Folder" else "File"}?") },
            text = { Text("Permanently delete '${f.name}' from the host computer?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteFile(f)
                        fileToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RedCritical)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { fileToDelete = null }) { Text("Cancel") }
            }
        )
    }
}

// 6. Interactive Terminal Section
@Composable
fun TerminalSection(viewModel: DeviceDetailViewModel) {
    val logs by viewModel.terminalLogs.collectAsStateWithLifecycle()
    val input by viewModel.terminalInput.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.connectTerminalSession()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TerminalBackground)
            .padding(8.dp)
    ) {
        // Output Window
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF04060A), RoundedCornerShape(6.dp))
                .border(1.dp, Color(0xFF1F293D), RoundedCornerShape(6.dp))
                .padding(8.dp)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                reverseLayout = true
            ) {
                items(logs.reversed()) { line ->
                    Text(
                        text = stripAnsi(line),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = TerminalGreen
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Quick Modifier Keys Toolbar
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                Button(
                    onClick = { viewModel.sendTerminalSignal("SIGINT") },
                    colors = ButtonDefaults.buttonColors(containerColor = RedCritical),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Ctrl+C", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            item {
                OutlinedButton(
                    onClick = { viewModel.sendTerminalCommand("clear") },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Clear", fontSize = 11.sp)
                }
            }
            item {
                OutlinedButton(
                    onClick = { viewModel.sendTerminalCommand("ls -la") },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("ls -la", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
            item {
                OutlinedButton(
                    onClick = { viewModel.sendTerminalCommand("top -b -n 1") },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("top", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
            item {
                OutlinedButton(
                    onClick = { viewModel.sendTerminalCommand("uname -a") },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("uname -a", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Input Field
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { viewModel.terminalInput.value = it },
                placeholder = { Text("Type shell command...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = TerminalCyan)
            )
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                onClick = { viewModel.sendTerminalCommand() },
                modifier = Modifier.background(CyanPrimary, RoundedCornerShape(8.dp))
            ) {
                Icon(Icons.Default.Send, contentDescription = "Execute", tint = CyanOnPrimary)
            }
        }
    }
}

// 7. Network & VPN Section
@Composable
fun NetworkVpnSection(viewModel: DeviceDetailViewModel) {
    val interfaces by viewModel.networkInterfaces.collectAsStateWithLifecycle()
    val vpn by viewModel.vpnStatus.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadNetworkVpn()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // VPN Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, if (vpn?.isConnected == true) EmeraldAccent else DarkOutline, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.VpnKey, contentDescription = null, tint = if (vpn?.isConnected == true) EmeraldAccent else AmberWarning)
                            Text("VPN TUNNEL (${vpn?.provider ?: "WireGuard"})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Switch(
                            checked = vpn?.isConnected == true,
                            onCheckedChange = { viewModel.toggleVpn(it) }
                        )
                    }
                    vpn?.let { v ->
                        Text("Server: ${v.serverName.ifBlank { "Default Gateway" }} • IP: ${v.ipAddress}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        // Interfaces
        item {
            Text("NETWORK INTERFACES", fontWeight = FontWeight.Bold, color = CyanPrimary, fontSize = 12.sp)
        }

        items(interfaces) { net ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().border(0.5.dp, DarkOutline, RoundedCornerShape(8.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(net.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    net.ipV4?.let { Text("IPv4: $it", fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
                    net.ipV6?.let { Text("IPv6: $it", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

// 8. Screenshot Section
@Composable
fun ScreenshotSection(viewModel: DeviceDetailViewModel) {
    val screenshot by viewModel.screenshot.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingScreenshot.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.captureScreenshot()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("LIVE DESKTOP CAPTURE", fontWeight = FontWeight.Bold, color = CyanPrimary, fontSize = 12.sp)
            Button(
                onClick = { viewModel.captureScreenshot() },
                enabled = !isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Capture Live")
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black, RoundedCornerShape(10.dp))
                .border(1.dp, DarkOutline, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (screenshot != null) {
                androidx.compose.foundation.Image(
                    bitmap = screenshot!!.asImageBitmap(),
                    contentDescription = "Desktop screenshot",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("No screenshot capture available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// 9. Services & Docker Section
@Composable
fun ServicesDockerSection(viewModel: DeviceDetailViewModel) {
    val services by viewModel.services.collectAsStateWithLifecycle()
    val docker by viewModel.dockerContainers.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadServicesAndDocker()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (docker.isNotEmpty()) {
            item {
                Text("DOCKER CONTAINERS", fontWeight = FontWeight.Bold, color = CyanPrimary, fontSize = 12.sp)
            }
            items(docker) { container ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().border(0.5.dp, DarkOutline, RoundedCornerShape(8.dp))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(container.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(container.image, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(container.state.uppercase(), fontWeight = FontWeight.Bold, color = if (container.state == "running") EmeraldAccent else RedCritical, fontSize = 11.sp)
                    }
                }
            }
        }

        item {
            Text("SYSTEM SERVICES", fontWeight = FontWeight.Bold, color = CyanPrimary, fontSize = 12.sp)
        }

        items(services) { s ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().border(0.5.dp, DarkOutline, RoundedCornerShape(8.dp))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(s.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(s.description.ifBlank { "Service unit" }, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(s.state.uppercase(), fontWeight = FontWeight.Bold, color = if (s.state == "active" || s.state == "running") EmeraldAccent else AmberWarning, fontSize = 11.sp)
                }
            }
        }
    }
}

// 10. AI Diagnostics Section
@Composable
fun AiDiagnosticsSection(viewModel: DeviceDetailViewModel) {
    val result by viewModel.aiDiagnosticResult.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzingAi.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().border(1.dp, DarkOutline, RoundedCornerShape(12.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = CyanPrimary)
                    Text("AI TELEMETRY DIAGNOSTICS", fontWeight = FontWeight.Bold, color = CyanPrimary, fontSize = 13.sp)
                }
                Text(
                    "Analyzes real CPU usage, RAM pressure, heavy processes, and storage bottlenecks on the connected machine to provide actionable diagnosis.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { viewModel.runAiDiagnostics() },
                    enabled = !isAnalyzing,
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Analyze System Health")
                    }
                }
            }
        }

        result?.let { res ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(res, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f GB", bytes / (1024f * 1024f * 1024f))
        bytes >= 1024L * 1024L -> "${bytes / (1024 * 1024)} MB"
        bytes >= 1024L -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }
}

fun stripAnsi(text: String): String {
    return text.replace(Regex("\u001B\\[[;?0-9]*[a-zA-Z]"), "")
}
