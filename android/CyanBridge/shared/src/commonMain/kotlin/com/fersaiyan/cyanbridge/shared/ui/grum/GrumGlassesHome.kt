@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fersaiyan.cyanbridge.shared.ui.grum

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * 구름이 눈: the last look, the last thing kept, and the continuous talk going on now.
 * [conversation] = she is still listening for follow-ups; [listening] = the microphone is open right now.
 */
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
    val conversation: Boolean = false,
    val listening: Boolean = false,
    val heard: String = "",
    /** "", "look", "solve", "remember" — which action the answer on screen belongs to. */
    val mode: String = "",
    val turns: Int = 0,
    val canSaveWrong: Boolean = false,
    /** JPEG the glasses just took, shown on the live screen next to 구름이's answer. */
    val photo: ByteArray? = null,
    /** 1.0.27: location permission is granted — weather questions can use the phone's own position. */
    val locationAllowed: Boolean = true,
)

/** "헤이 구름" call: the toggle state and what the listener is doing. */
data class GrumWakeUi(
    val enabled: Boolean = false,
    val listening: Boolean = false,
    val lastHeard: String? = null,
    val triggers: Int = 0,
    val message: String? = null,
)

/** 음향 조절: volume, five-band equalizer, 공간감(Virtualizer), 저음(BassBoost). */
data class GrumAudioUi(
    val volume: Int = 0,
    val maxVolume: Int = 15,
    val preset: String = "기본",
    val bands: List<Int> = listOf(50, 50, 50, 50, 50),
    val space: Int = 0,
    val bass: Int = 0,
    val eqAvailable: Boolean = true,
    val spaceAvailable: Boolean = false,
    val bassAvailable: Boolean = false,
    val bandLabels: List<String> = listOf("60", "230", "910", "3.6k", "14k"),
    val error: String? = null,
    val status: String = "",
)

/** One quick vocal / melody memo. */
data class GrumMemoUi(val at: Long, val title: String, val body: String)

/** One line of the chat log (glasses talk + typed messages). */
data class GrumChatMsgUi(val at: Long, val fromUser: Boolean, val text: String, val tag: String = "")

data class GrumChatUi(
    val messages: List<GrumChatMsgUi> = emptyList(),
    val sending: Boolean = false,
    val error: String? = null,
)

/** 음성 암기 퀴즈 (단답카드 한 장씩 읽어 주기). */
data class GrumQuizUi(
    val active: Boolean = false,
    val index: Int = 0,
    val total: Int = 0,
    val subject: String = "",
    val question: String = "",
    val answer: String = "",
    val memo: String = "",
    val revealed: Boolean = false,
    val stage: String = "",
    val done: Int = 0,
)

/** The three media keys the glasses can send to whatever music the phone is playing. */
enum class GrumMusicControl { PLAY_PAUSE, NEXT, PREVIOUS }

/**
 * The app's whole structure — just these seven places (owner 2026-12-18):
 * 홈 · 녹음메모 · 카메라(영상 자료 확인) · 실시간 채팅 · 서버 연결 설정 · 음향 조절 · 추가 어플 계획.
 */
enum class GrumTab(val label: String, val icon: ImageVector) {
    HOME("홈", Icons.Outlined.Home),
    NOTE("녹음메모", Icons.Outlined.Mic),
    CAMERA("카메라", Icons.Outlined.PhotoCamera),
    CHAT("채팅", Icons.Outlined.ChatBubbleOutline),
    SERVER("서버", Icons.Outlined.Cloud),
    AUDIO("음향", Icons.Outlined.GraphicEq),
    APPS("앱", Icons.Outlined.Apps),
}

/** Everything the seven tabs ask the phone to do, in one bundle. */
data class GrumActions(
    val onAction: (GlassesDashboardAction) -> Unit = {},
    // 구름이 눈
    val onLook: () -> Unit = {},
    val onSolve: () -> Unit = {},
    val onRemember: () -> Unit = {},
    val onTalk: () -> Unit = {},
    val onStopTalk: () -> Unit = {},
    val onSaveWrong: () -> Unit = {},
    val onQuiet: (Boolean) -> Unit = {},
    /** 1.0.27: one tap to allow location for weather / everyday questions. */
    val onAllowLocation: () -> Unit = {},
    // 헤이 구름
    val onWake: (Boolean) -> Unit = {},
    // 라이브 / AI
    val onAiChoice: (GrumAiChoice) -> Unit = {},
    // 우리 앱
    val onOpenApp: (GrumAppSlot) -> Unit = {},
    val onOpenEngine: () -> Unit = {},
    val onOpenServer: () -> Unit = {},
    val onOpenGallery: () -> Unit = {},
    // 음향
    val onMusic: (GrumMusicControl) -> Unit = {},
    val onAudioVolume: (Int) -> Unit = {},
    val onAudioPreset: (String) -> Unit = {},
    val onAudioBand: (Int, Int) -> Unit = { _, _ -> },
    val onAudioSpace: (Int) -> Unit = {},
    val onAudioBass: (Int) -> Unit = {},
    // 녹음메모
    val onMemoAdd: (String, String) -> Unit = { _, _ -> },
    // 채팅
    val onChatSend: (String) -> Unit = {},
    val onChatClear: () -> Unit = {},
    val onChatErrorDismiss: () -> Unit = {},
    // 단답카드
    val onQuizStart: (String?) -> Unit = {},
    val onQuizReveal: () -> Unit = {},
    val onQuizNext: () -> Unit = {},
    val onQuizStop: () -> Unit = {},
    // 안경 찾기 목록
    val onScanList: () -> Unit = {},
)

/**
 * 구름 안경 — the whole app as the owner sees it. Seven tabs only: 홈, 녹음메모, 카메라, 채팅, 서버, 음향, 앱.
 * CyanBridge's own screens stay underneath for diagnostics only, behind "엔진 설정" on the home header; its
 * third-party dashboards, plugins and onboarding are not part of this app (owner 2026-12-18: "이번에 다 없애줘").
 */
@Composable
fun GrumGlassesHome(
    state: GlassesDashboardUiState,
    grumLiveReady: Boolean,
    apps: List<GrumAppSlot>,
    link: GrumLinkUi = GrumLinkUi.from(state),
    aiChoice: GrumAiChoice = GrumAiChoice.GRUM,
    eye: GrumEyeUi = GrumEyeUi(),
    wake: GrumWakeUi = GrumWakeUi(),
    audio: GrumAudioUi = GrumAudioUi(),
    memos: List<GrumMemoUi> = emptyList(),
    chat: GrumChatUi = GrumChatUi(),
    quiz: GrumQuizUi = GrumQuizUi(),
    actions: GrumActions = GrumActions(),
    initialTab: GrumTab = GrumTab.HOME,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    GrumTab.HOME -> HomeTab(state, link, grumLiveReady, aiChoice, eye, wake, actions)
                    GrumTab.NOTE -> GrumVoiceNoteTab(state, link, memos, actions)
                    GrumTab.CAMERA -> GrumCameraTab(state, link, actions)
                    GrumTab.CHAT -> GrumChatTab(chat, actions)
                    GrumTab.SERVER -> GrumServerTab(link, grumLiveReady, aiChoice, actions)
                    GrumTab.AUDIO -> GrumAudioTab(audio, actions)
                    GrumTab.APPS -> GrumAppsTab(quiz, apps, eye, actions)
                }
            }
            GrumBottomNav(tab) { tab = it }
        }
    }
}

@Composable
private fun GrumBottomNav(selected: GrumTab, onSelect: (GrumTab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            GrumTab.entries.forEach { item ->
                val chosen = item == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clickable { onSelect(item) }
                        .semantics { contentDescription = item.label + if (chosen) " 선택됨" else "" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            tint = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp).size(22.dp),
                        )
                    }
                    Text(
                        item.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                        color = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Every tab scrolls the same way: a column with generous spacing. */
@Composable
fun GrumTabColumn(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) { content() }
}

// ---- 1. 홈 ------------------------------------------------------------------------------------------------------

@Composable
private fun HomeTab(
    state: GlassesDashboardUiState,
    link: GrumLinkUi,
    grumLiveReady: Boolean,
    aiChoice: GrumAiChoice,
    eye: GrumEyeUi,
    wake: GrumWakeUi,
    actions: GrumActions,
) {
    val connected = link.status == GrumLinkStatus.CONNECTED
    GrumTabColumn {
        Header(actions.onOpenEngine)
        StatusCard(link, state, actions.onAction, actions.onScanList)
        EyeSection(eye, connected, actions)
        if (!eye.locationAllowed) LocationCard(actions.onAllowLocation)
        WakeCard(wake, eye, actions.onWake)
        LiveButton(connected, grumLiveReady, aiChoice) { actions.onAction(GlassesDashboardAction.StartGeminiLive) }
        AiChoices(aiChoice, actions.onAiChoice)
        Spacer(Modifier.height(12.dp))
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
                            GrumLinkStatus.SCANNING -> "안경을 찾고 있어요. 안경 전원을 확인해 주세요."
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
            }
        }
    }
}

/**
 * 구름이 눈: one tap to look, continuous talk (계속 보며 대화), problem solving (문제 풀기), keep it (본 것 기억하기).
 */
@Composable
private fun EyeSection(
    eye: GrumEyeUi,
    connected: Boolean,
    actions: GrumActions,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Visibility, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("구름이 눈", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "안경 카메라로 본 것을 구름이가 같이 보고, 이어서 대화해요",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 계속 보며 대화 — look, answer, keep listening; a new question re-shoots when needed.
            Button(
                onClick = if (eye.conversation) actions.onStopTalk else actions.onTalk,
                enabled = connected && (!eye.busy || eye.conversation),
                colors = if (eye.conversation) ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                ) else ButtonDefaults.buttonColors(),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 92.dp)
                    .semantics { contentDescription = if (eye.conversation) "계속 보며 대화 멈추기" else "계속 보며 대화 시작" },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (eye.conversation) "대화 멈추기" else "계속 보며 대화",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when {
                            eye.conversation && eye.listening -> "듣고 있어요 · 후속 질문을 말해 주세요"
                            eye.conversation -> "구름이가 이어서 듣고 있어요 · '그만'이라고 하면 끝나요"
                            connected -> "안경으로 보고 → 답 → 이어서 질문까지 · '다시 봐줘'면 새로 찍어요"
                            else -> "안경을 먼저 연결해 주세요"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = actions.onSolve,
                    enabled = connected && !eye.busy && !eye.conversation,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text("문제 풀기", fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = actions.onLook,
                    enabled = connected && !eye.busy && !eye.conversation,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text("한 번 보기")
                }
                FilledTonalButton(
                    onClick = actions.onRemember,
                    enabled = connected && !eye.busy && !eye.conversation,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text("기억하기")
                }
            }

            if (eye.busy || eye.stage.isNotBlank() || eye.listening) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (eye.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        eye.stage.ifBlank { if (eye.listening) "듣고 있어요…" else "구름이가 보고 있어요…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (eye.heard.isNotBlank()) {
                Text(
                    "들었어요: \"${eye.heard}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            eye.error?.let { message ->
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            eye.answer?.let { reply ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            when (eye.mode) {
                                "solve" -> "구름이의 문제 풀이"
                                "remember" -> "구름이의 정리"
                                else -> "구름이의 답"
                            } + if (eye.turns > 1) " · ${eye.turns}번째" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        GrumAnswerText(reply, MaterialTheme.typography.bodyMedium, expandedByDefault = eye.mode == "solve")
                    }
                }
            }
            if (eye.canSaveWrong && eye.answer != null) {
                OutlinedButton(
                    onClick = actions.onSaveWrong,
                    shapes = ButtonDefaults.shapes(),
                    enabled = !eye.busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("오답 메모에 남기기") }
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
                    onCheckedChange = actions.onQuiet,
                    modifier = Modifier.semantics { contentDescription = "조용한 동행 모드" },
                )
            }
        }
    }
}

/**
 * 1.0.27: one tap to let the app use the phone's location — weather and everyday questions get answered at once,
 * and the glasses link is untouched (the system dialog does not stop the BLE service).
 */
@Composable
private fun LocationCard(onAllow: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("위치를 허용하고 날씨 물어보기", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "\"오늘 날씨 어때?\" 같은 질문에 바로 답해요 · 안경 연결에는 영향 없어요",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
            FilledTonalButton(
                onClick = onAllow,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("위치 허용하기") }
        }
    }
}

/** "헤이 구름" — the phone mic listens for the owner's call and she answers right away. */
@Composable
private fun WakeCard(wake: GrumWakeUi, eye: GrumEyeUi, onWake: (Boolean) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("헤이 구름", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "\"헤이 구름\" · \"구름아\"라고 부르면 대답하고 눈을 떠요",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = wake.enabled,
                    onCheckedChange = onWake,
                    modifier = Modifier.semantics { contentDescription = "헤이 구름 호출어" },
                )
            }
            if (wake.enabled) {
                Text(
                    when {
                        eye.conversation -> "대화 중이에요 — 대화가 끝나면 다시 듣기 시작해요"
                        wake.listening -> "듣고 있어요 · 부르면 바로 대답해요"
                        else -> "잠시 쉬는 중 · 곧 다시 들어요"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            wake.message?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (wake.triggers > 0) {
                Text("불린 횟수 ${wake.triggers}번", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            .heightIn(min = 104.dp)
            .semantics { contentDescription = "${aiChoice.liveButtonLabel} 시작" },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(4.dp))
            Text(aiChoice.liveButtonLabel, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                when {
                    !connected -> "안경을 먼저 연결해 주세요"
                    aiChoice == GrumAiChoice.GRUM && grumLiveReady -> "말하고, 보여 주고, 같이 찾아봐요"
                    aiChoice == GrumAiChoice.GRUM -> "구름 서버 열쇠를 먼저 넣어 주세요"
                    else -> "제미나이와 바로 말해요"
                },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The shelf the app starts with: only the owner's own things. The 구름 app, the glasses' own conversation history,
 * the files it brought in, and the 구름 server settings. New apps are added here (and in the host's onOpenApp).
 */
fun defaultGrumApps(): List<GrumAppSlot> = listOf(
    GrumAppSlot("clover", "구름앱 열기", "대화 기록·구름이 방·구름 월드"),
    GrumAppSlot("grum-server", "구름 서버 설정", "주소·열쇠·연결 테스트·업데이트"),
)

/** Where a built-in shelf slot opens; null for slots the host opens itself (구름앱, 구름 서버 설정). */
fun engineDestinationOf(app: GrumAppSlot): AppDestination? = when (app.id) {
    "plugins" -> AppDestination.PLUGINS
    "settings" -> AppDestination.SETTINGS
    else -> null
}
