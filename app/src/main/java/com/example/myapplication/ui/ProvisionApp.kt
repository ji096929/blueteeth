package com.example.myapplication.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NetworkWifi
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalWifi0Bar
import androidx.compose.material.icons.rounded.SignalWifi4Bar
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.ProvisionUiState
import com.example.myapplication.ProvisionViewModel
import com.example.myapplication.WifiNetwork
import com.example.myapplication.ble.BleConnectionState
import com.example.myapplication.ble.ScannedDevice
import com.example.myapplication.ui.theme.HarborBlue
import com.example.myapplication.ui.theme.HarborCloud
import com.example.myapplication.ui.theme.HarborCoral
import com.example.myapplication.ui.theme.HarborMint
import com.example.myapplication.ui.theme.HarborNight
import com.example.myapplication.ui.theme.HarborSlate
import com.example.myapplication.ui.theme.HarborSuccess
import com.example.myapplication.ui.theme.HarborSun

@Composable
fun ProvisionApp(
    viewModel: ProvisionViewModel,
    permissionDenied: Boolean,
    onRequestPermissions: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var lastPermissionPrompt by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(permissionDenied) {
        if (permissionDenied) {
            snackbarHostState.showSnackbar("Bluetooth permissions were denied.")
        }
    }
    LaunchedEffect(Unit) {
        viewModel.refreshWifiNetworks()
        viewModel.startScan()
    }
    LaunchedEffect(uiState.status?.state) {
        viewModel.onStatusConsumed(uiState.status)
    }
    LaunchedEffect(uiState.permissionMessage) {
        val message = uiState.permissionMessage
        if (message != null &&
            message.contains("permissions", ignoreCase = true) &&
            message != lastPermissionPrompt
        ) {
            lastPermissionPrompt = message
            onRequestPermissions()
        } else if (message == null) {
            lastPermissionPrompt = null
        }
    }

    ProvisionScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onRequestPermissions = onRequestPermissions,
        onScanClick = { viewModel.startScan() },
        onDeviceClick = { viewModel.selectDevice(it) },
        onSsidChange = viewModel::updateSsid,
        onPasswordChange = viewModel::updatePassword,
        onSubmit = viewModel::submitProvision,
        onClearError = viewModel::clearError
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProvisionScreen(
    uiState: ProvisionUiState,
    snackbarHostState: SnackbarHostState,
    onRequestPermissions: () -> Unit,
    onScanClick: () -> Unit,
    onDeviceClick: (ScannedDevice) -> Unit,
    onSsidChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClearError: () -> Unit
) {
    val statusTone = when (uiState.status?.state) {
        "connected" -> HarborSuccess
        "failed" -> HarborCoral
        "connecting", "received" -> HarborSun
        else -> HarborBlue
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            onClearError()
        }
    }
    LaunchedEffect(uiState.permissionMessage) {
        uiState.permissionMessage?.let {
            snackbarHostState.showSnackbar(it)
        }
    }
    val pageScrollState = rememberScrollState()
    LaunchedEffect(uiState.isScanning) {
        if (uiState.isScanning) {
            pageScrollState.animateScrollTo(0)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = Color.Transparent
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFFE6FBFF), Color(0xFFF8FAFC), Color(0xFFEFF6FF))
                    )
                )
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(pageScrollState)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                DevicePanel(
                    uiState = uiState,
                    onRequestPermissions = onRequestPermissions,
                    onScanClick = onScanClick,
                    onDeviceClick = onDeviceClick
                )
                CredentialsPanel(
                    uiState = uiState,
                    onSsidChange = onSsidChange,
                    onPasswordChange = onPasswordChange,
                    onSubmit = onSubmit
                )
                ResultPanel(uiState = uiState, statusTone = statusTone)
            }
        }
    }
}

@Composable
private fun DevicePanel(
    uiState: ProvisionUiState,
    onRequestPermissions: () -> Unit,
    onScanClick: () -> Unit,
    onDeviceClick: (ScannedDevice) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "发现设备",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = onScanClick,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("扫描")
                }
            }

            Text(
                text = when (val state = uiState.connectionState) {
                    is BleConnectionState.Connected -> "✓ 已连接 ${state.name}"
                    is BleConnectionState.Connecting -> "连接中..."
                    is BleConnectionState.Error -> "连接失败"
                    BleConnectionState.Disconnected -> "自动扫描附近的蓝牙设备"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = when (uiState.connectionState) {
                    is BleConnectionState.Connected -> HarborSuccess
                    is BleConnectionState.Error -> HarborCoral
                    else -> HarborSlate
                }
            )

            if (uiState.isScanning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = HarborBlue
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("搜索中...", style = MaterialTheme.typography.bodySmall, color = HarborSlate)
                }
            }

            if (uiState.devices.isEmpty()) {
                EmptyHint("未发现设备\n请确认设备已开启并检查蓝牙权限")
            } else {
                LazyColumn(
                    modifier = Modifier.height(200.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.devices, key = { it.address }) { device ->
                        val selected = uiState.selectedDevice?.address == device.address
                        val connected = selected && uiState.connectionState is BleConnectionState.Connected

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onDeviceClick(device) },
                            color = if (selected) HarborBlue.copy(alpha = 0.1f) else Color(0xFFF8FAFC),
                            border = if (selected) BorderStroke(2.dp, HarborBlue) else null
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        device.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        device.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HarborSlate
                                    )

                                }
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "RSSI ${device.rssi}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HarborMint,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (connected) {
                                        Surface(
                                            color = HarborSuccess,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                        Text(
                                            "已连接",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CredentialsPanel(
    uiState: ProvisionUiState,
    onSsidChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val ssidSuggestions = remember(uiState.availableWifiNetworks, uiState.lastSuccessfulSsid) {
        buildList {
            // 先添加上次成功的SSID
            if (!uiState.lastSuccessfulSsid.isNullOrBlank() &&
                uiState.availableWifiNetworks.none { it.ssid == uiState.lastSuccessfulSsid }) {
                add(WifiNetwork(ssid = uiState.lastSuccessfulSsid, level = 4))
            }
            // 再添加扫描到的WiFi网络
            addAll(uiState.availableWifiNetworks)
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Wi-Fi 配置",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded }
            ) {
                OutlinedTextField(
                    value = uiState.ssid,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(type = androidx.compose.material3.MenuAnchorType.PrimaryEditable, enabled = true),
                    label = { Text("选择 Wi-Fi") },
                    leadingIcon = { Icon(Icons.Rounded.NetworkWifi, null, tint = HarborBlue) },
                    trailingIcon = {
                        if (ssidSuggestions.isNotEmpty()) {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    colors = TextFieldDefaults.colors()
                )
                ExposedDropdownMenu(
                    expanded = expanded && ssidSuggestions.isNotEmpty(),
                    onDismissRequest = { expanded = false }
                ) {
                    ssidSuggestions.forEach { network ->
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = wifiSignalIcon(network.level),
                                    contentDescription = null,
                                    tint = if (network.isCurrent) HarborSuccess else HarborBlue
                                )
                            },
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(network.ssid)
                                    if (network.isCurrent) {
                                        Text(
                                            "当前",
                                            color = HarborSuccess,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            },
                            onClick = {
                                onSsidChange(network.ssid)
                                expanded = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = uiState.password,
                onValueChange = onPasswordChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("密码") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                shape = RoundedCornerShape(12.dp),
                singleLine = true
            )

            Button(
                onClick = onSubmit,
                enabled = !uiState.isProvisioning,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (uiState.isProvisioning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.size(12.dp))
                    Text("配网中...", style = MaterialTheme.typography.titleMedium)
                } else {
                    Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(12.dp))
                    Text("开始配网", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun ResultPanel(
    uiState: ProvisionUiState,
    statusTone: Color
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "连接状态",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (uiState.status != null) {
                Surface(
                    color = when (uiState.status.state) {
                        "connected" -> HarborSuccess.copy(alpha = 0.1f)
                        "failed" -> HarborCoral.copy(alpha = 0.1f)
                        else -> HarborBlue.copy(alpha = 0.1f)
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        KeyValue("状态", uiState.status.state.uppercase())
                        if (!uiState.status.ssid.isNullOrBlank()) {
                            KeyValue("网络", uiState.status.ssid)
                        }
                        if (!uiState.status.ip.isNullOrBlank()) {
                            KeyValue("IP 地址", uiState.status.ip)
                        }
                        if (!uiState.status.reason.isNullOrBlank()) {
                            KeyValue("失败原因", uiState.status.reason)
                        }
                    }
                }
            } else {
                EmptyHint("等待配网结果...")
            }

            if (uiState.bleDebug.logLines.isNotEmpty()) {
                Text(
                    "调试日志",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Surface(
                    color = Color(0xFFF8FAFC),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    SelectionContainer {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            uiState.bleDebug.logLines.takeLast(20).forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HarborSlate,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyValue(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = HarborSlate
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color(0xFFF8FAFC),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = HarborSlate,
            textAlign = TextAlign.Center
        )
    }
}

private fun connectionLabel(state: BleConnectionState): String {
    return when (state) {
        is BleConnectionState.Connected -> "已连接 ${state.address}"
        is BleConnectionState.Connecting -> "连接中"
        is BleConnectionState.Error -> state.message
        BleConnectionState.Disconnected -> "未连接"
    }
}

private fun connectionSummary(state: BleConnectionState): String {
    return when (state) {
        is BleConnectionState.Connected -> "已连接"
        is BleConnectionState.Connecting -> "连接中"
        is BleConnectionState.Error -> "连接失败"
        BleConnectionState.Disconnected -> "未连接"
    }
}

private fun wifiSignalIcon(level: Int) = when (level.coerceIn(0, 4)) {
    4 -> Icons.Rounded.SignalWifi4Bar
    3 -> Icons.Rounded.SignalWifi4Bar
    2 -> Icons.Rounded.NetworkWifi
    1 -> Icons.Rounded.NetworkWifi
    else -> Icons.Rounded.SignalWifi0Bar
}
