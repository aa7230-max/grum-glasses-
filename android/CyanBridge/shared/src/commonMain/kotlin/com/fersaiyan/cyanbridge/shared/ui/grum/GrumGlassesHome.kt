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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothDisabled
import androidx.compose.material.icons.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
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
import androidx.compose.material3.Switch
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

/** 구름이 눈: the last look, the last thing kept, and whether she is only listening (조용한 동행). */
data class GrumEyeUi(
    val busy: Boolean = false,
    /** What is happening right now ("안경으로 사진 찍는 중…"), empty when idle. */
    val stage: String = "",
    /** 구름이's last answer about what the glasses saw. */
    val answer: String? = null,
    /** The note the last look left in her memory, when it did. */
    val savedTitle: String? = null,
    val error: String? = null,
    val quiet: Boolean = false,
)

/** The three media keys the glasses can send to whatever music the phone is playing. */
enum class GrumMusicControl { PLAY_PAUSE, NEXT, PREVIOUS }

/**
 * 구름 안경 home: the whole app as the owner sees it — 구름이 눈 (look, remember, 조용한 동행), the glasses link,
 * 구름이랑 라이브, and the four things the glasses themselves do (사진·영상·녹음·음악). CyanBridge's engine stays
 * underneath for diagnostics only, behind "엔진 설정"; its third-party dashboards, plugins and ads are not on this
 * screen (owner 2026-12-18: "타사 잔재·광고성 메뉴는 걷어내고 우리가 만든 것만").
 */
@Composable
fun GrumGlassesHome(
    state: GlassesDashboardUiState,
    onAction: (GlassesDashboardAction) -> Unit,
    grumLiveReady: Boolean,
    apps: List<GrumAppSlot>,
    onOpenApp: (GrumAppSlot) -> Unit,
    onOpenEngine: () -> Unit,
    aiChoice: GrumAiChoice = GrumAiChoice.GRUM,
    onAiChoice: (GrumAiChoice) -> Unit = {},
    link: GrumLinkUi = GrumLinkUi.from(state),
    /** "목록에서 직접 고르기": the full device list, for a unit the quick scan could not find. */
    onScanList: () -> Unit = {},
    eye: GrumEyeUi = GrumEyeUi(),
    /** 원터치 시야 질문: one frame, 구름이 answers. */
    onLook: () -> Unit = {},
    /** 본 것 기억하기: one frame, kept in her memory. */
    onRemember: () -> Unit = {},
    onQuiet: (Boolean) -> Unit = {},
    onMusic: (GrumMusicControl) -> Unit = {},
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
            EyeSection(eye, connected, onLook, onRemember, onQuiet)
            LiveButton(connected, grumLiveReady, aiChoice) { onAction(GlassesDashboardAction.StartGeminiLive) }
            MusicCard(onMusic)
            QuickActions(state, connected, onAction)
            if (state.transfer.isVisible) TransferRow(state, onAction)
            AiChoices(aiChoice, onAiChoice)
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
        Column(Modifier.weight(1f)) {
            Text("구름 안경", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "구름이의 눈",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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

/**
 * 구름이 눈: the three things that make the glasses her eye — one tap to ask about what is in front of him, one tap
 * to keep it, and 조용한 동행 so she only looks when called.
 */
@Composable
private fun EyeSection(
    eye: GrumEyeUi,
    connected: Boolean,
    onLook: () -> Unit,
    onRemember: () -> Unit,
    onQuiet: (Boolean) -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Visibility,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("구름이 눈", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "안경 카메라로 본 것을 구름이가 같이 봐요",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Button(
                onClick = onLook,
                enabled = connected && !eye.busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp)
                    .semantics { contentDescription = "지금 눈으로 보기, 구름이에게 물어보기" },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("지금 눈으로 보기", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        if (connected) "한 장 찍어서 구름이에게 물어봐요 · 답은 안경으로 들려요"
                        else "안경을 먼저 연결해 주세요",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (eye.busy || eye.stage.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (eye.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        eye.stage.ifBlank { "구름이가 보고 있어요…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FilledTonalButton(
                onClick = onRemember,
                enabled = connected && !eye.busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Icon(Icons.Outlined.Bookmark, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("본 것 기억하기")
            }
            eye.error?.let { message ->
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            eye.answer?.let { reply ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "구름이의 답",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(reply, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            eye.savedTitle?.let { title ->
                Text(
                    "기억에 남겼어요 · $title",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("조용한 동행", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "평소엔 조용히 있다가, 부르거나 안경 버튼을 누를 때만 눈 떠서 대답해요",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = eye.quiet,
                    onCheckedChange = onQuiet,
                    modifier = Modifier.semantics { contentDescription = "조용한 동행 모드" },
                )
            }
        }
    }
}

/** The two AIs, one tap each. The chosen one stays chosen after a restart (AssistantPrefs.GrumAi.choice). */
@Composable
private fun AiChoices(selected: GrumAiChoice, onChoice: (GrumAiChoice) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("답하는 AI", style = MaterialTheme.typography.titleMedium)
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
                    else -> "제미나이와 바로 말해요"
                },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 음악 재생: the phone's player keeps playing, the glasses hear it; these are the standard media keys. */
@Composable
private fun MusicCard(onMusic: (GrumMusicControl) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MusicNote, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("음악", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "폰에서 듣던 음악이 안경으로 나와요",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MusicButton(Icons.Outlined.SkipPrevious, "이전 곡", Modifier.weight(1f)) {
                    onMusic(GrumMusicControl.PREVIOUS)
                }
                MusicButton(Icons.Outlined.PlayArrow, "재생·멈춤", Modifier.weight(1f)) {
                    onMusic(GrumMusicControl.PLAY_PAUSE)
                }
                MusicButton(Icons.Outlined.SkipNext, "다음 곡", Modifier.weight(1f)) {
                    onMusic(GrumMusicControl.NEXT)
                }
            }
        }
    }
}

@Composable
private fun MusicButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = 56.dp).semantics { contentDescription = label },
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.size(6.dp))
        Text(label)
    }
}

@Composable
private fun QuickActions(
    state: GlassesDashboardUiState,
    connected: Boolean,
    onAction: (GlassesDashboardAction) -> Unit,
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
            QuickTile(Icons.Outlined.Mic, if (state.isAudioRecording) "녹음 중" else "녹음", connected, Modifier.weight(1f)) {
                onAction(GlassesDashboardAction.StartAudioRecording)
            }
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
            Text("우리 앱", style = MaterialTheme.typography.titleMedium)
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
 * The shelf every install starts with: only the owner's own things (2026-12-18: "다른 앱은 우리가 만들어서 넣는거로만").
 * The 구름 app, the glasses' own conversation history, the files it brought in, and the 구름 server settings.
 * New apps are added here (and in the host's [onOpenApp]).
 */
fun defaultGrumApps(): List<GrumAppSlot> = listOf(
    GrumAppSlot("clover", "구름앱 열기", "대화 기록·구름이 방·구름 월드"),
    GrumAppSlot("chats", "안경 대화 기록", "안경으로 물어본 것과 답"),
    GrumAppSlot("media", "사진·영상·녹음", "안경에서 가져온 파일"),
    GrumAppSlot("grum-server", "구름 서버 설정", "주소·열쇠·연결 테스트·업데이트"),
)

/** Where a built-in shelf slot opens inside the engine; null for slots the host opens itself. */
fun engineDestinationOf(app: GrumAppSlot): AppDestination? = when (app.id) {
    "plugins" -> AppDestination.PLUGINS
    "chats" -> AppDestination.CHATS
    "media" -> AppDestination.MEDIA
    "settings" -> AppDestination.SETTINGS
    else -> null
}
