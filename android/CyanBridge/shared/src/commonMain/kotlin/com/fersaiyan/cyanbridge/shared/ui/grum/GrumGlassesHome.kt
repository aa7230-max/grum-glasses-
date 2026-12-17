@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fersaiyan.cyanbridge.shared.ui.grum

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.BluetoothSearching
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
import com.fersaiyan.cyanbridge.shared.ai.GrumAiChoice
import com.fersaiyan.cyanbridge.shared.glasses.GlassesDashboardAction
import com.fersaiyan.cyanbridge.shared.glasses.GlassesDashboardUiState
import com.fersaiyan.cyanbridge.shared.navigation.AppDestination

/** One extra app on the home screen's app shelf (구름앱, a plugin, an app the user added later). */
data class GrumAppSlot(
    val id: String,
    val title: String,
    val subtitle: String,
)

/** The link the home screen reports, from the app's real BLE/HeyCyan link rather than from a label alone. */
enum class GrumLinkStatus { CONNECTED, CONNECTING, SCANNING, DISCONNECTED }

/**
 * What the status card shows. [deviceName], [batteryPercent] and [note] are the real values the app has; a null one
 * is simply not shown, never guessed (owner 2026-12-13: "내 안경 연결 되어있는지 정확히 스캔하고").
 */
data class GrumLinkUi(
    val status: GrumLinkStatus = GrumLinkStatus.DISCONNECTED,
    val deviceName: String? = null,
    val batteryPercent: Int? = null,
    /** Why the last attempt failed (scan found nothing, connect timed out). */
    val note: String? = null,
) {
    companion object {
        /** Fallback from the engine's own status label, for hosts that do not track the link themselves. */
        fun from(state: GlassesDashboardUiState): GrumLinkUi {
            val label = state.connectionLabel.trim().trimEnd('.', '…')
            val status = when {
                label.startsWith("Connected") -> GrumLinkStatus.CONNECTED
                label.startsWith("Connecting") -> GrumLinkStatus.CONNECTING
                else -> GrumLinkStatus.DISCONNECTED
            }
            val name = label.substringAfter("Connected - ", "").trim().takeIf { it.isNotEmpty() }
            return GrumLinkUi(
                status = status,
                deviceName = name,
                batteryPercent = state.batteryPercent.takeIf { state.showBattery },
            )
        }
    }
}

/**
 * 구름 안경 home: the whole app as the user sees it. CyanBridge's engine (connection, Live, capture, sync,
 * plugins) stays underneath; its original dashboard is one tap away behind "엔진 설정".
 *
 * The home is also the only AI switch: three chips pick 구름이, 제미나이 or 스카이 기본, and everything below
 * (the Live button, button questions) follows that choice.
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
    aiChoice: GrumAiChoice = GrumAiChoice.GRUM,
    onAiChoice: (GrumAiChoice) -> Unit = {},
    link: GrumLinkUi = GrumLinkUi.from(state),
    /** "목록에서 직접 고르기": the full device list, for a unit the quick scan could not find. */
    onScanList: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val connected = link.status == GrumLinkStatus.CONNECTED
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
        StatusCard(link, state, onAction, onScanList)
        AiChoices(aiChoice, onAiChoice)
        LiveButton(connected, grumLiveReady, aiChoice) { onAction(GlassesDashboardAction.StartGeminiLive) }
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

/**
 * The link, exactly as the app has it: 연결됨 (with the real battery when the glasses reported one), 연결하는 중,
 * 스캔 중, or 끊김 with the two ways back (reconnect the saved glasses, or scan for them).
 */
@Composable
private fun StatusCard(
    link: GrumLinkUi,
    state: GlassesDashboardUiState,
    onAction: (GlassesDashboardAction) -> Unit,
    onScanList: () -> Unit,
) {
    val connected = link.status == GrumLinkStatus.CONNECTED
    val busy = link.status == GrumLinkStatus.CONNECTING || link.status == GrumLinkStatus.SCANNING
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    when (link.status) {
                        GrumLinkStatus.CONNECTED -> Icons.Outlined.Bluetooth
                        GrumLinkStatus.SCANNING -> Icons.Outlined.BluetoothSearching
                        else -> Icons.Outlined.BluetoothDisabled
                    },
                    contentDescription = null,
                    tint = when (link.status) {
                        GrumLinkStatus.CONNECTED -> MaterialTheme.colorScheme.primary
                        GrumLinkStatus.CONNECTING, GrumLinkStatus.SCANNING -> MaterialTheme.colorScheme.tertiary
                        GrumLinkStatus.DISCONNECTED -> MaterialTheme.colorScheme.error
                    },
                )
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (link.status) {
                            GrumLinkStatus.CONNECTED -> "안경 연결됨"
                            GrumLinkStatus.CONNECTING -> "연결하는 중…"
                            GrumLinkStatus.SCANNING -> "안경 찾는 중…"
                            GrumLinkStatus.DISCONNECTED -> "안경 연결 끊김"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        when (link.status) {
                            GrumLinkStatus.CONNECTED -> listOfNotNull(
                                link.batteryPercent?.let { "배터리 $it%" },
                                link.deviceName ?: state.deviceClassLabel,
                            ).joinToString(" · ")
                            GrumLinkStatus.CONNECTING -> "안경에 붙고 있어요. 잠시만요."
                            GrumLinkStatus.SCANNING -> "안경(HeyCyan 계열)을 찾고 있어요. 안경 전원을 확인해 주세요."
                            GrumLinkStatus.DISCONNECTED -> link.note
                                ?: "눌러서 다시 연결하거나, 안경을 새로 찾아보세요."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (link.status == GrumLinkStatus.DISCONNECTED || link.note != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { onAction(GlassesDashboardAction.Reconnect) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("다시 연결") }
                    OutlinedButton(
                        onClick = { onAction(GlassesDashboardAction.Scan) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("안경 찾기") }
                }
                TextButton(
                    onClick = onScanList,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) { Text("목록에서 직접 고르기") }
            }
        }
    }
}

/** The three AIs, one tap each. The chosen one stays chosen after a restart (AssistantPrefs.GrumAi.choice). */
@Composable
private fun AiChoices(selected: GrumAiChoice, onChoice: (GrumAiChoice) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("AI 고르기", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GrumAiChoice.entries.forEach { choice ->
                AiChoiceCard(choice, chosen = choice == selected, modifier = Modifier.weight(1f)) { onChoice(choice) }
            }
        }
        Text(
            selected.hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AiChoiceCard(choice: GrumAiChoice, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = 76.dp).semantics {
            contentDescription = "${choice.label} 선택" + if (chosen) " (지금 쓰는 AI)" else ""
        },
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        ),
        border = if (chosen) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(choice.emoji, style = MaterialTheme.typography.titleLarge)
            Text(
                choice.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LiveButton(connected: Boolean, grumLiveReady: Boolean, aiChoice: GrumAiChoice, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = connected,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp)
            .semantics { contentDescription = "${aiChoice.liveButtonLabel} 시작" },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(6.dp))
            Text(aiChoice.liveButtonLabel, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                when {
                    !connected -> "안경을 먼저 연결해 주세요"
                    aiChoice == GrumAiChoice.GRUM && grumLiveReady -> "말하고, 보여 주고, 같이 찾아봐요"
                    aiChoice == GrumAiChoice.GRUM -> "구름 서버 열쇠가 없어 기본 Gemini로 연결돼요"
                    aiChoice == GrumAiChoice.GEMINI -> "제미나이와 바로 말해요"
                    else -> "라이브는 제미나이로 붙어요 · 버튼 질문은 폰 안 모델"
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

/**
 * The shelf every install starts with. Only what the owner asked to keep (2026-12-13: "다른 광고나 불필요한건 다
 * 삭제"): the 구름 app, the glasses' own conversation history, the files it brought in, and the AI/server settings.
 * New apps are added here (and in the host's [onOpenApp]).
 */
fun defaultGrumApps(): List<GrumAppSlot> = listOf(
    GrumAppSlot("grum-server", "구름 서버", "주소·열쇠·연결 테스트·업데이트"),
    GrumAppSlot("clover", "구름앱 열기", "대화 기록·구름이 방·구름 월드"),
    GrumAppSlot("chats", "안경 대화 기록", "안경으로 물어본 것과 답"),
    GrumAppSlot("media", "사진·영상·녹음", "안경에서 가져온 파일"),
    GrumAppSlot("settings", "AI·구름 서버 설정", "구름 서버, 언어, 엔진 설정"),
)

/** Where a built-in shelf slot opens inside the engine; null for slots the host opens itself. */
fun engineDestinationOf(app: GrumAppSlot): AppDestination? = when (app.id) {
    "plugins" -> AppDestination.PLUGINS
    "chats" -> AppDestination.CHATS
    "media" -> AppDestination.MEDIA
    "settings" -> AppDestination.SETTINGS
    else -> null
}
