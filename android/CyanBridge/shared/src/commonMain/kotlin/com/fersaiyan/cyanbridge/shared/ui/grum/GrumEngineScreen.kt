@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package com.fersaiyan.cyanbridge.shared.ui.grum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 구름 안경 진단 · 연결 설정 — the only screen behind the home's "엔진 설정" and the server tab's
 * diagnostics button. Everything here is 구름 안경's own words: the link (Bluetooth), the glasses'
 * reconnect/reset, the 구름 server address and the glasses' firmware/diagnostic info.
 * No CyanBridge dashboard, no vendor app names, no subscriptions.
 */
data class GrumEngineUi(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val scanning: Boolean = false,
    val deviceName: String? = null,
    val deviceAddress: String? = null,
    val batteryPercent: Int? = null,
    /** The app's own SDK link flag. */
    val sdkConnected: Boolean = false,
    /** Why the last connect attempt failed, in the owner's words. */
    val note: String? = null,
    val appVersion: String = "",
    val serverUrl: String = "",
    val serverKeySaved: Boolean = false,
    val hardwareVersion: String? = null,
    val firmwareVersion: String? = null,
    val wifiFirmwareVersion: String? = null,
    val readingInfo: Boolean = false,
    val infoNote: String? = null,
)

@Composable
fun GrumEngineScreen(
    state: GrumEngineUi,
    onBack: () -> Unit,
    onReconnect: () -> Unit,
    onScan: () -> Unit,
    onDisconnect: () -> Unit,
    onReadInfo: () -> Unit,
    onOpenServer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "구름 안경 진단 · 연결 설정",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val busy = state.connecting || state.scanning
            EngineCard(title = "안경 연결") {
                EngineRow(
                    "블루투스 상태",
                    when {
                        state.connected -> "안경 연결됨"
                        state.connecting -> "연결하는 중…"
                        state.scanning -> "안경 찾는 중…"
                        else -> "연결 끊김"
                    },
                )
                state.deviceName?.let { EngineRow("안경 이름", it) }
                state.deviceAddress?.let { EngineRow("안경 주소", it) }
                state.batteryPercent?.let { EngineRow("배터리", "$it%") }
                EngineRow("앱 연결 상태", if (state.sdkConnected) "연결됨" else "끊김")
                state.note?.let { message ->
                    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onReconnect,
                        shapes = ButtonDefaults.shapes(),
                        enabled = !busy,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        Icon(Icons.Outlined.Bluetooth, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("다시 연결")
                    }
                    FilledTonalButton(
                        onClick = onScan,
                        shapes = ButtonDefaults.shapes(),
                        enabled = !busy,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        Icon(Icons.Outlined.BluetoothSearching, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("안경 찾기")
                    }
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    shapes = ButtonDefaults.shapes(),
                    enabled = state.connected || state.sdkConnected,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Outlined.BluetoothDisabled, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("안경 연결 끊기 (초기화)")
                }
            }

            EngineCard(title = "구름 서버") {
                EngineRow("서버 주소", state.serverUrl.ifBlank { "아직 설정하지 않았어요" })
                EngineRow("안경 열쇠", if (state.serverKeySaved) "저장돼 있어요" else "없어요")
                Button(
                    onClick = onOpenServer,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Outlined.Cloud, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("구름 서버 설정 열기", fontWeight = FontWeight.Bold)
                }
            }

            EngineCard(title = "안경 정보 · 진단") {
                EngineRow("앱 버전", if (state.appVersion.isBlank()) "-" else "v${state.appVersion}")
                EngineRow("펌웨어", state.firmwareVersion ?: "아직 읽지 않았어요")
                EngineRow("하드웨어", state.hardwareVersion ?: "아직 읽지 않았어요")
                state.wifiFirmwareVersion?.let { EngineRow("Wi-Fi 펌웨어", it) }
                state.infoNote?.let { message ->
                    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(
                    onClick = onReadInfo,
                    shapes = ButtonDefaults.shapes(),
                    enabled = !state.readingInfo,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    if (state.readingInfo) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Sync, contentDescription = null)
                    }
                    Spacer(Modifier.size(6.dp))
                    Text("안경 정보 다시 읽기")
                }
            }
        }
    }
}

@Composable
private fun EngineCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun EngineRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.36f),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.64f))
    }
}
