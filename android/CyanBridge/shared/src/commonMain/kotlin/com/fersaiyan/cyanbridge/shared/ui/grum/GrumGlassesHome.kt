@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fersaiyan.cyanbridge.shared.ui.grum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fersaiyan.cyanbridge.shared.glasses.GlassesDashboardAction
import com.fersaiyan.cyanbridge.shared.glasses.GlassesDashboardUiState
import com.fersaiyan.cyanbridge.shared.navigation.AppDestination

/** One extra app on the home screen's app shelf (구름앱, a plugin, an app the user added later). */
data class GrumAppSlot(
    val id: String,
    val title: String,
    val subtitle: String,
)

/**
 * 구름 안경 home: the whole app as the user sees it. CyanBridge's engine (connection, Live, capture, sync,
 * plugins) stays underneath; its original dashboard is one tap away behind "엔진 설정".
 */
@Composable
fun GrumGlassesHome(
    state: GlassesDashboardUiState,
    onAction: (GlassesDashboardAction) -> Unit,
    grumLiveReady: Boolean,
    onTranslate: () -> Unit,
    apps: List<GrumAppSlot>,
    onOpenApp: (GrumAppSlot) -> Unit,
    onOpenEngine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The engine reports "Connected - <device name>" for HeyCyan glasses, so match the start only.
    val connected = state.connectionLabel.trim().startsWith("Connected")
    val connecting = state.connectionLabel.trim().startsWith("Connecting")
    val deviceName = state.connectionLabel.substringAfter(" - ", "").trim()
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Header(onOpenEngine)
        StatusCard(state, connected, connecting, deviceName, onAction)
        LiveButton(connected, grumLiveReady) { onAction(GlassesDashboardAction.StartGeminiLive) }
        QuickActions(state, connected, onAction, onTranslate)
        if (state.transfer.isVisible) TransferRow(state, onAction)
        AppShelf(apps, onOpenApp)
        Spacer(Modifier.height(24.dp))
    }
    }
}

@Composable
private fun Header(onOpenEngine: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.size(8.dp))
        Text("구름 안경", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        TextButton(onClick = onOpenEngine, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Outlined.Tune, contentDescription = null)
            Spacer(Modifier.size(4.dp))
            Text("엔진 설정")
        }
    }
}

@Composable
private fun StatusCard(
    state: GlassesDashboardUiState,
    connected: Boolean,
    connecting: Boolean,
    deviceName: String,
    onAction: (GlassesDashboardAction) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (connected) Icons.Outlined.Bluetooth else Icons.Outlined.BluetoothDisabled,
                contentDescription = null,
                tint = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        connected -> "안경 연결됨"
                        connecting -> "연결하는 중…"
                        else -> "안경 연결 끊김"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                val battery = state.batteryPercent
                Text(
                    listOfNotNull(
                        deviceName.takeIf { connected && it.isNotEmpty() },
                        battery?.takeIf { state.showBattery }?.let { "배터리 $it%" },
                    ).joinToString(" · ").ifEmpty { state.deviceClassLabel },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!connected && !connecting) {
                Column(horizontalAlignment = Alignment.End) {
                    FilledTonalButton(
                        onClick = { onAction(GlassesDashboardAction.Reconnect) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("다시 연결") }
                    // First pairing, or a different pair of glasses.
                    TextButton(
                        onClick = { onAction(GlassesDashboardAction.Scan) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("안경 찾기") }
                }
            }
        }
    }
}

@Composable
private fun LiveButton(connected: Boolean, grumLiveReady: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = connected,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp)
            .semantics { contentDescription = "구름이 라이브 시작" },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(6.dp))
            Text("구름이랑 라이브", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                when {
                    !connected -> "안경을 먼저 연결해 주세요"
                    grumLiveReady -> "말하고, 보여 주고, 같이 찾아봐요"
                    else -> "구름 서버 열쇠가 없어 기본 Gemini로 연결돼요"
                },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun QuickActions(
    state: GlassesDashboardUiState,
    connected: Boolean,
    onAction: (GlassesDashboardAction) -> Unit,
    onTranslate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(Icons.Outlined.PhotoCamera, "사진", connected, Modifier.weight(1f)) {
                onAction(GlassesDashboardAction.CapturePhoto)
            }
            QuickTile(
                if (state.isVideoRecording) Icons.Outlined.Stop else Icons.Outlined.Videocam,
                if (state.isVideoRecording) "영상 멈춤" else "영상",
                connected,
                Modifier.weight(1f),
            ) { onAction(GlassesDashboardAction.ToggleVideo) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile(Icons.Outlined.Mic, if (state.isAudioRecording) "녹음 중" else "녹음", connected, Modifier.weight(1f)) {
                onAction(GlassesDashboardAction.StartAudioRecording)
            }
            QuickTile(Icons.Outlined.Translate, "번역", connected, Modifier.weight(1f), onTranslate)
        }
        OutlinedButton(
            onClick = { onAction(GlassesDashboardAction.StartSync) },
            enabled = connected && !state.transfer.isVisible,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(Icons.Outlined.Sync, contentDescription = null)
            Spacer(Modifier.size(6.dp))
            Text("안경 사진·영상 가져오기")
        }
    }
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = 72.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.height(4.dp))
            Text(label)
        }
    }
}

@Composable
private fun TransferRow(state: GlassesDashboardUiState, onAction: (GlassesDashboardAction) -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("가져오는 중 · ${state.transfer.detail}", style = MaterialTheme.typography.bodyMedium)
            val p = state.transfer.progress
            if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (!state.transfer.isFinished) {
                TextButton(onClick = { onAction(GlassesDashboardAction.StopSync) }, shapes = ButtonDefaults.shapes()) { Text("멈추기") }
            }
        }
    }
}

@Composable
private fun AppShelf(apps: List<GrumAppSlot>, onOpenApp: (GrumAppSlot) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Apps, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("앱", style = MaterialTheme.typography.titleMedium)
        }
        apps.forEach { app ->
            Card(
                onClick = { onOpenApp(app) },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(app.title, style = MaterialTheme.typography.titleSmall)
                    Text(app.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** The shelf every install starts with. New apps are added here (and in the host's [onOpenApp]). */
fun defaultGrumApps(): List<GrumAppSlot> = listOf(
    GrumAppSlot("clover", "구름앱 열기", "대화 기록·구름이 방·구름 월드"),
    GrumAppSlot("plugins", "안경 앱 모음", "번역기, 걷기 도우미, 미니앱… 받은 앱을 여기서 켜요"),
    GrumAppSlot("chats", "안경 대화 기록", "안경으로 물어본 것과 답"),
    GrumAppSlot("media", "사진·영상·녹음", "안경에서 가져온 파일"),
    GrumAppSlot("settings", "AI·구름 서버 설정", "구름 서버 주소·열쇠, 음성, 언어"),
)

/** Where a built-in shelf slot opens inside the engine; null for slots the host opens itself. */
fun engineDestinationOf(app: GrumAppSlot): AppDestination? = when (app.id) {
    "plugins" -> AppDestination.PLUGINS
    "chats" -> AppDestination.CHATS
    "media" -> AppDestination.MEDIA
    "settings" -> AppDestination.SETTINGS
    else -> null
}
