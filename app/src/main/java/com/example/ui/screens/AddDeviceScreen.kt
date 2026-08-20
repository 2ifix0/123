package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import com.example.ui.viewmodels.AddDeviceTab
import com.example.ui.viewmodels.AddDeviceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddDeviceScreen(
    viewModel: AddDeviceViewModel,
    onNavigateBack: () -> Unit,
    onDevicePaired: (String) -> Unit
) {
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val host by viewModel.host.collectAsStateWithLifecycle()
    val port by viewModel.port.collectAsStateWithLifecycle()
    val protocol by viewModel.protocol.collectAsStateWithLifecycle()
    val token by viewModel.token.collectAsStateWithLifecycle()
    val customName by viewModel.customName.collectAsStateWithLifecycle()
    val allowSelfSigned by viewModel.allowSelfSigned.collectAsStateWithLifecycle()
    val rawQrInput by viewModel.rawQrInput.collectAsStateWithLifecycle()

    val isPairing by viewModel.isPairing.collectAsStateWithLifecycle()
    val pairingError by viewModel.pairingError.collectAsStateWithLifecycle()
    val pairedSuccess by viewModel.pairedSuccess.collectAsStateWithLifecycle()
    val discoveredAgents by viewModel.discoveredAgents.collectAsStateWithLifecycle()
    val isScanningLan by viewModel.isScanningLan.collectAsStateWithLifecycle()

    LaunchedEffect(pairedSuccess) {
        pairedSuccess?.let { dev ->
            viewModel.clearSuccess()
            onDevicePaired(dev.id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add MyOS Machine", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkSurface)
            )
        },
        containerColor = DarkBackground
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Tab Selector
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = currentTab == AddDeviceTab.MANUAL,
                    onClick = { viewModel.currentTab.value = AddDeviceTab.MANUAL },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3)
                ) {
                    Text("Manual", fontSize = 13.sp)
                }
                SegmentedButton(
                    selected = currentTab == AddDeviceTab.QR_SCAN,
                    onClick = { viewModel.currentTab.value = AddDeviceTab.QR_SCAN },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3)
                ) {
                    Text("QR / Token", fontSize = 13.sp)
                }
                SegmentedButton(
                    selected = currentTab == AddDeviceTab.LAN_DISCOVERY,
                    onClick = {
                        viewModel.currentTab.value = AddDeviceTab.LAN_DISCOVERY
                        viewModel.startLanScan()
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3)
                ) {
                    Text("LAN Scan", fontSize = 13.sp)
                }
            }

            // Error Banner
            pairingError?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = RedCritical.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, RedCritical.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = RedCritical)
                        Column {
                            Text("Connection Failed", fontWeight = FontWeight.Bold, color = RedCritical, fontSize = 14.sp)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(err, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                        }
                    }
                }
            }

            when (currentTab) {
                AddDeviceTab.MANUAL -> {
                    ManualConfigSection(
                        host = host,
                        onHostChange = { viewModel.host.value = it },
                        port = port,
                        onPortChange = { viewModel.port.value = it },
                        protocol = protocol,
                        onProtocolChange = { viewModel.protocol.value = it },
                        token = token,
                        onTokenChange = { viewModel.token.value = it },
                        customName = customName,
                        onCustomNameChange = { viewModel.customName.value = it },
                        allowSelfSigned = allowSelfSigned,
                        onAllowSelfSignedChange = { viewModel.allowSelfSigned.value = it }
                    )
                }
                AddDeviceTab.QR_SCAN -> {
                    QrScanSection(
                        rawInput = rawQrInput,
                        onInputChange = { viewModel.parseAndApplyQrData(it) },
                        onQrDetected = { parsed ->
                            viewModel.applyParsedQr(parsed)
                        },
                        onSwitchToManual = { viewModel.currentTab.value = AddDeviceTab.MANUAL }
                    )
                }
                AddDeviceTab.LAN_DISCOVERY -> {
                    LanDiscoverySection(
                        isScanning = isScanningLan,
                        agents = discoveredAgents,
                        onRescan = { viewModel.startLanScan() },
                        onSelectAgent = { viewModel.selectLanAgent(it) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Pair Action Button
            Button(
                onClick = { viewModel.executePairing() },
                enabled = !isPairing && host.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyanPrimary,
                    contentColor = CyanOnPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("pair_device_button")
            ) {
                if (isPairing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = CyanOnPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Handshaking with Agent...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.Link, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Authenticate & Connect", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }

            // Architecture Hint
            Text(
                text = "Target endpoint: $protocol://${if (host.isBlank()) "<IP_or_Domain>" else host}:${port.ifBlank { "8443" }}/api/v1/system/info",
                style = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                ),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
fun ManualConfigSection(
    host: String,
    onHostChange: (String) -> Unit,
    port: String,
    onPortChange: (String) -> Unit,
    protocol: String,
    onProtocolChange: (String) -> Unit,
    token: String,
    onTokenChange: (String) -> Unit,
    customName: String,
    onCustomNameChange: (String) -> Unit,
    allowSelfSigned: Boolean,
    onAllowSelfSignedChange: (Boolean) -> Unit
) {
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "CONNECTION PARAMETERS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    color = CyanPrimary,
                    letterSpacing = 1.sp
                )
            )

            // Name
            OutlinedTextField(
                value = customName,
                onValueChange = onCustomNameChange,
                label = { Text("Display Name (Optional)") },
                placeholder = { Text("e.g. My Gaming PC / Fedora Workstation") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("device_name_input")
            )

            // Protocol & Host
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Protocol Dropdown / Segment
                OutlinedCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onProtocolChange(if (protocol == "https") "http" else "https") }
                        .padding(top = 8.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(protocol.uppercase(), fontWeight = FontWeight.Bold, color = CyanPrimary)
                        Icon(
                            imageVector = if (protocol == "https") Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = null,
                            tint = if (protocol == "https") EmeraldAccent else AmberWarning,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Port
                OutlinedTextField(
                    value = port,
                    onValueChange = onPortChange,
                    label = { Text("Port") },
                    placeholder = { Text("8443") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("device_port_input")
                )
            }

            // Host / IP
            OutlinedTextField(
                value = host,
                onValueChange = onHostChange,
                label = { Text("Host / IP Address / Domain") },
                placeholder = { Text("192.168.1.150 or mypc.local or 85.12.34.56") },
                leadingIcon = { Icon(Icons.Default.Dns, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("device_host_input")
            )

            // Auth Token / Secret
            OutlinedTextField(
                value = token,
                onValueChange = onTokenChange,
                label = { Text("Bearer Auth Token (if required)") },
                placeholder = { Text("myos_sec_token_...") },
                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("device_token_input")
            )

            // Self-Signed TLS toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Trust Self-Signed Certificates", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        "Allows HTTPS connection with self-generated agent TLS certificates on local network.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    )
                }
                Switch(
                    checked = allowSelfSigned,
                    onCheckedChange = onAllowSelfSignedChange,
                    modifier = Modifier.testTag("self_signed_switch")
                )
            }
        }
    }
}

@Composable
fun QrScanSection(
    rawInput: String,
    onInputChange: (String) -> Unit,
    onQrDetected: (com.example.core.utils.ParsedQrResult) -> Unit,
    onSwitchToManual: () -> Unit
) {
    var showRawInput by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Live Camera Scanner & Image Decoder
        com.example.ui.components.QrScannerView(
            onQrDetected = onQrDetected,
            onManualInputClick = onSwitchToManual
        )

        // Manual Paste Accordion / Toggle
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showRawInput = !showRawInput },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null, tint = CyanPrimary, modifier = Modifier.size(18.dp))
                        Text(
                            text = "PASTE RAW TOKEN / URI / JSON",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = CyanPrimary,
                                letterSpacing = 1.sp
                            )
                        )
                    }
                    Icon(
                        imageVector = if (showRawInput) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (showRawInput) {
                    Text(
                        text = "Paste connection URI (e.g. myos://HOME-PC:8443?token=...) or JSON payload generated by the PC agent.",
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )

                    OutlinedTextField(
                        value = rawInput,
                        onValueChange = onInputChange,
                        label = { Text("Pairing String / URI / JSON") },
                        placeholder = {
                            Text("myos://HOME-PC:8443?token=4287e90a-3e8c-49dc-9228-faf7784633d7")
                        },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag("qr_raw_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onSwitchToManual,
                            colors = ButtonDefaults.outlinedButtonColors(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Edit in Manual Form", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LanDiscoverySection(
    isScanning: Boolean,
    agents: List<com.example.data.models.LanDiscoveredAgent>,
    onRescan: () -> Unit,
    onSelectAgent: (com.example.data.models.LanDiscoveredAgent) -> Unit
) {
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LOCAL SUBNET PROBE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = CyanPrimary,
                        letterSpacing = 1.sp
                    )
                )

                IconButton(onClick = onRescan, enabled = !isScanning) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Rescan")
                    }
                }
            }

            if (isScanning && agents.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = CyanPrimary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Scanning active subnet on port 8443...", fontSize = 13.sp)
                }
            } else if (agents.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No agents discovered automatically on this Wi-Fi network.\nUse 'Manual' tab to enter the IP or domain directly.",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    agents.forEach { agent ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = DarkSurfaceVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectAgent(agent) },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Default.Computer, contentDescription = null, tint = CyanPrimary)
                                    Column {
                                        Text(agent.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(
                                            "${agent.host}:${agent.port} • ${agent.os}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onSelectAgent(agent) },
                                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimaryContainer),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("Select", fontSize = 12.sp, color = CyanOnPrimaryContainer)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
