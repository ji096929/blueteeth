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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NetworkWifi
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.myapplication.ProvisionUiState
import com.example.myapplication.ProvisionViewModel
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

    LaunchedEffect(permissionDenied) {
        if (permissionDenied) {
            snackbarHostState.showSnackbar("Bluetooth permissions were denied.")
        }
    }
    LaunchedEffect(uiState.status?.state) {
        viewModel.onStatusConsumed(uiState.status)
    }

    ProvisionScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onRequestPermissions = onRequestPermissions,
        onScanClick = { viewModel.startScan() },
        onStopScanClick = { viewModel.stopScan() },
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
    onStopScanClick: () -> Unit,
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
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HeroCard(uiState = uiState, statusTone = statusTone, onRequestPermissions = onRequestPermissions)
                DevicePanel(
                    uiState = uiState,
                    onScanClick = onScanClick,
                    onStopScanClick = onStopScanClick,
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
private fun HeroCard(
    uiState: ProvisionUiState,
    statusTone: Color,
    onRequestPermissions: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = HarborNight),
        shape = RoundedCornerShape(28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(HarborNight, HarborBlue, HarborMint)))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "GLZN BLE Provision",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = "给设备写入 Wi‑Fi，实时看连接状态和 IP。",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                Surface(
                    modifier = Modifier.size(56.dp),
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.12f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Router, null, tint = HarborSun)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AssistChip(onClick = {}, label = { Text("Service 8d7f2000") })
                AssistChip(
                    onClick = {},
                    label = { Text(connectionSummary(uiState.connectionState)) }
                )
            }
            Surface(color = Color.White.copy(alpha = 0.1f), shape = RoundedCornerShape(22.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "状态总览",
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = uiState.status?.state ?: "idle",
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(statusTone)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = uiState.status?.ip ?: "waiting-ip",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = onRequestPermissions,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
            ) {
                Text("检查蓝牙权限", color = Color.White)
            }
        }
    }
}

@Composable
private fun DevicePanel(
    uiState: ProvisionUiState,
    onScanClick: () -> Unit,
    onStopScanClick: () -> Unit,
    onDeviceClick: (ScannedDevice) -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("1. 发现设备", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "只显示广播了配网 Service 的 BLE 设备。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = HarborSlate
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onScanClick) {
                        Icon(Icons.Rounded.BluetoothSearching, null)
                        Spacer(Modifier.size(8.dp))
                        Text("开始扫描")
                    }
                    OutlinedButton(onClick = onStopScanClick) {
                        Text("停止")
                    }
                }
            }
            if (uiState.isScanning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                    Text("正在搜索 glzn-* 设备…")
                }
            }
            if (uiState.devices.isEmpty()) {
                EmptyHint("还没发现设备。确认板子已上电、已广播并靠近手机。")
            } else {
                LazyColumn(
                    modifier = Modifier.height(220.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.devices, key = { it.address }) { device ->
                        val selected = uiState.selectedDevice?.address == device.address
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onDeviceClick(device) },
                            color = if (selected) HarborBlue.copy(alpha = 0.08f) else HarborCloud.copy(alpha = 0.35f),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) HarborBlue else HarborCloud
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(device.name, style = MaterialTheme.typography.titleMedium)
                                    Text(device.address, color = HarborSlate)
                                }
                                Text("RSSI ${device.rssi}", color = HarborMint, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CredentialsPanel(
    uiState: ProvisionUiState,
    onSsidChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("2. 输入 Wi‑Fi", style = MaterialTheme.typography.titleLarge)
            if (!uiState.lastSuccessfulSsid.isNullOrBlank()) {
                Text(
                    "上次成功的 SSID：${uiState.lastSuccessfulSsid}",
                    color = HarborSlate,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            OutlinedTextField(
                value = uiState.ssid,
                onValueChange = onSsidChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Wi‑Fi 名称") },
                leadingIcon = { Icon(Icons.Rounded.NetworkWifi, null) },
                singleLine = true
            )
            OutlinedTextField(
                value = uiState.password,
                onValueChange = onPasswordChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Wi‑Fi 密码") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true
            )
            Button(
                onClick = onSubmit,
                enabled = !uiState.isProvisioning,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (uiState.isProvisioning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.size(10.dp))
                    Text("配网中…")
                } else {
                    Icon(Icons.Rounded.Sync, null)
                    Spacer(Modifier.size(10.dp))
                    Text("发送到设备")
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
    Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, tint = statusTone)
                Spacer(Modifier.size(10.dp))
                Text("3. 配网结果", style = MaterialTheme.typography.titleLarge)
            }
            KeyValue("设备", uiState.selectedDevice?.name ?: "-")
            KeyValue("BLE 连接", connectionLabel(uiState.connectionState))
            KeyValue("状态", uiState.status?.state ?: "idle")
            KeyValue("SSID", uiState.status?.ssid ?: uiState.ssid.ifBlank { "-" })
            KeyValue("IP", uiState.status?.ip ?: "-")
            KeyValue("失败原因", uiState.status?.reason ?: "-")
            if (!uiState.status?.raw.isNullOrBlank()) {
                HorizontalDivider()
                Text("原始 JSON", style = MaterialTheme.typography.titleMedium)
                Surface(color = HarborNight.copy(alpha = 0.96f), shape = RoundedCornerShape(18.dp)) {
                    Text(
                        text = uiState.status?.raw ?: "",
                        modifier = Modifier.padding(14.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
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
        Text(label, color = HarborSlate)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun EmptyHint(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = HarborCloud.copy(alpha = 0.28f),
        shape = RoundedCornerShape(18.dp)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            color = HarborSlate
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
        is BleConnectionState.Connected -> "BLE Connected"
        is BleConnectionState.Connecting -> "Connecting"
        is BleConnectionState.Error -> "Connection Error"
        BleConnectionState.Disconnected -> "Disconnected"
    }
}
