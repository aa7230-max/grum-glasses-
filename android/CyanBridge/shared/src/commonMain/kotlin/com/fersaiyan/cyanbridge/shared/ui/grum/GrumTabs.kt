@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fersaiyan.cyanbridge.shared.ui.grum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VolumeUp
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fersaiyan.cyanbridge.shared.ai.GrumAiChoice
import com.fersaiyan.cyanbridge.shared.glasses.GlassesDashboardAction
import com.fersaiyan.cyanbridge.shared.glasses.GlassesDashboardUiState
import kotlin.math.roundToInt

// ---- shared pieces ------------------------------------------------------------------------------------------

@Composable
private fun TabTitle(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GrumCard(title: String? = null, icon: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) {
                        icon()
                        Spacer(Modifier.size(8.dp))
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            content()
        }
    }
}

// ---- 2. 녹음메모 -----------------------------------------------------------------------------------------------

@Composable
fun GrumVoiceNoteTab(
    state: GlassesDashboardUiState,
    link: GrumLinkUi,
    memos: List<GrumMemoUi>,
    actions: GrumActions,
) {
    val connected = link.status == GrumLinkStatus.CONNECTED
    var draft by remember { mutableStateOf("") }
    GrumTabColumn {
        TabTitle("녹음메모", "안경으로 녹음하고, 보컬·악상 아이디어는 바로 적어 둬요")
        GrumCard(title = "녹음", icon = { Icon(Icons.Outlined.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            Button(
                onClick = { actions.onAction(GlassesDashboardAction.StartAudioRecording) },
                enabled = connected,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).semantics {
                    contentDescription = if (state.isAudioRecording) "녹음 멈춤" else "안경으로 녹음 시작"
                },
            ) {
                Icon(if (state.isAudioRecording) Icons.Outlined.Stop else Icons.Outlined.Mic, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(if (state.isAudioRecording) "녹음 멈춤" else "안경으로 녹음", fontWeight = FontWeight.Bold)
            }
            Text(
                when {
                    !connected -> "안경을 먼저 연결해 주세요."
                    state.isAudioRecording -> "녹음 중이에요. 멈추면 안경에 저장돼요."
                    else -> "누르면 안경 마이크로 녹음을 시작해요. 한 번 더 누르면 멈춰요."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        GrumCard(title = "보컬·악상 메모", icon = { Icon(Icons.Outlined.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            Text(
                "떠오른 가사·멜로디·발성 포인트를 적어 두면 구름이 노트('보컬·악상 메모')에 함께 남겨요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("메모 내용") },
                placeholder = { Text("예) 후렴 첫 음은 횡격막 유지, 입천장 열고") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 5,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        if (draft.isNotBlank()) {
                            actions.onMemoAdd("악상", draft)
                            draft = ""
                        }
                    },
                    enabled = draft.isNotBlank(),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text("악상 메모 저장") }
                FilledTonalButton(
                    onClick = {
                        if (draft.isNotBlank()) {
                            actions.onMemoAdd("보컬", draft)
                            draft = ""
                        }
                    },
                    enabled = draft.isNotBlank(),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text("보컬 메모 저장") }
            }
        }
        if (memos.isNotEmpty()) {
            GrumCard(title = "최근 메모 ${memos.size}개") {
                memos.take(20).forEach { memo ->
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(memo.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(memo.body, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

// ---- 3. 카메라 · 영상 자료 확인 창 ------------------------------------------------------------------------------

@Composable
fun GrumCameraTab(
    state: GlassesDashboardUiState,
    link: GrumLinkUi,
    actions: GrumActions,
) {
    val connected = link.status == GrumLinkStatus.CONNECTED
    GrumTabColumn {
        TabTitle("카메라 · 영상 자료", "안경으로 찍고, 가져오고, 모아 둔 자료를 확인해요")
        GrumCard(title = "안경 카메라", icon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(
                    onClick = { actions.onAction(GlassesDashboardAction.CapturePhoto) },
                    enabled = connected,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.height(4.dp))
                        Text("사진")
                    }
                }
                FilledTonalButton(
                    onClick = { actions.onAction(GlassesDashboardAction.ToggleVideo) },
                    enabled = connected,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (state.isVideoRecording) Icons.Outlined.Stop else Icons.Outlined.Videocam, contentDescription = null)
                        Spacer(Modifier.height(4.dp))
                        Text(if (state.isVideoRecording) "영상 멈춤" else "영상")
                    }
                }
            }
            Text(
                if (connected) "사진·영상은 안경에 저장돼요. 아래 '가져오기'로 폰으로 옮겨요."
                else "안경을 먼저 연결해 주세요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        GrumCard(title = "가져오기 · 자료 확인", icon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            OutlinedButton(
                onClick = { actions.onAction(GlassesDashboardAction.StartSync) },
                enabled = connected && !state.transfer.isVisible,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Icon(Icons.Outlined.Sync, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("안경 사진·영상 가져오기")
            }
            if (state.transfer.isVisible) {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("가져오는 중 · ${state.transfer.detail}", style = MaterialTheme.typography.bodyMedium)
                        val p = state.transfer.progress
                        if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        if (!state.transfer.isFinished) {
                            TextButton(onClick = { actions.onAction(GlassesDashboardAction.StopSync) }, shapes = ButtonDefaults.shapes()) { Text("멈추기") }
                        }
                    }
                }
            }
            Button(
                onClick = actions.onOpenGallery,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("가져온 사진·영상·녹음 보기", fontWeight = FontWeight.Bold)
            }
            Text(
                "안경에서 가져온 사진·영상·녹음을 갤러리 화면으로 열어요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

// ---- 4. 실시간 채팅창 -------------------------------------------------------------------------------------------

@Composable
fun GrumChatTab(chat: GrumChatUi, actions: GrumActions) {
    var draft by remember { mutableStateOf("") }
    val scroll = rememberScrollState()
    LaunchedEffect(chat.messages.size, chat.sending) {
        runCatching { scroll.animateScrollTo(scroll.maxValue) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("실시간 채팅", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "안경으로 나눈 대화와 여기서 보내는 말이 한 줄로 쌓여요",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (chat.messages.isNotEmpty()) {
                TextButton(onClick = actions.onChatClear, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                    Spacer(Modifier.size(4.dp))
                    Text("지우기")
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (chat.messages.isEmpty()) {
                Text(
                    "아직 대화가 없어요. 아래에 말을 적어 보내거나, 홈에서 '계속 보며 대화'를 눌러 보세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            chat.messages.forEach { msg ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start,
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (msg.fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(0.88f),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            if (msg.tag.isNotBlank()) {
                                Text(
                                    msg.tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (msg.fromUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (chat.sending) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text("구름이가 답하는 중…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            chat.error?.let { err ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.errorContainer) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(err, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = actions.onChatErrorDismiss, shapes = ButtonDefaults.shapes()) { Text("닫기") }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("구름이에게 말 걸기") },
                modifier = Modifier.weight(1f),
                maxLines = 4,
            )
            Button(
                onClick = {
                    if (draft.isNotBlank() && !chat.sending) {
                        actions.onChatSend(draft)
                        draft = ""
                    }
                },
                enabled = draft.isNotBlank() && !chat.sending,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier.heightIn(min = 56.dp).semantics { contentDescription = "보내기" },
            ) {
                Icon(Icons.Outlined.Send, contentDescription = null)
            }
        }
    }
}

// ---- 5. 서버 연결 설정칸 ----------------------------------------------------------------------------------------

@Composable
fun GrumServerTab(
    link: GrumLinkUi,
    grumLiveReady: Boolean,
    aiChoice: GrumAiChoice,
    actions: GrumActions,
) {
    GrumTabColumn {
        TabTitle("서버 연결 설정", "구름 서버 주소·열쇠, 안경 연결, 진단 설정")
        GrumCard(title = "지금 상태", icon = { Icon(Icons.Outlined.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            InfoRow("안경 연결", if (link.status == GrumLinkStatus.CONNECTED) "연결됨" + (link.deviceName?.let { " · $it" } ?: "") else "끊김")
            InfoRow("구름 서버", if (grumLiveReady) "열쇠 있음 · 준비됨" else "열쇠 없음 · 주소·열쇠를 넣어 주세요")
            InfoRow("답하는 AI", aiChoice.label)
        }
        Button(
            onClick = actions.onOpenServer,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
        ) {
            Icon(Icons.Outlined.Cloud, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("구름 서버 설정 열기", fontWeight = FontWeight.Bold)
        }
        GrumCard(title = "안경 연결") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { actions.onAction(GlassesDashboardAction.Reconnect) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Outlined.Bluetooth, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("다시 연결")
                }
                FilledTonalButton(
                    onClick = { actions.onAction(GlassesDashboardAction.Scan) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text("안경 찾기") }
            }
        }
        OutlinedButton(
            onClick = actions.onOpenEngine,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Icon(Icons.Outlined.Tune, contentDescription = null)
            Spacer(Modifier.size(6.dp))
            Text("구름 안경 진단 · 연결 설정")
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.35f))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.65f))
    }
}

// ---- 6. 음향 조절 칸 --------------------------------------------------------------------------------------------

@Composable
fun GrumAudioTab(audio: GrumAudioUi, actions: GrumActions) {
    GrumTabColumn {
        TabTitle("음향 조절", "안경으로 나오는 소리를 맞춰요 · 음악 · 볼륨 · 이퀄라이저 · 공간감 · 저음")

        GrumCard(title = "음악", icon = { Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            Text("폰에서 듣던 음악이 안경으로 나와요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioIconButton(Icons.Outlined.SkipPrevious, "이전 곡", Modifier.weight(1f)) { actions.onMusic(GrumMusicControl.PREVIOUS) }
                AudioIconButton(Icons.Outlined.PlayArrow, "재생·멈춤", Modifier.weight(1f)) { actions.onMusic(GrumMusicControl.PLAY_PAUSE) }
                AudioIconButton(Icons.Outlined.SkipNext, "다음 곡", Modifier.weight(1f)) { actions.onMusic(GrumMusicControl.NEXT) }
            }
        }

        GrumCard(title = "볼륨", icon = { Icon(Icons.Outlined.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${audio.volume} / ${audio.maxVolume}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(0.22f))
                Slider(
                    value = audio.volume.toFloat(),
                    onValueChange = { actions.onAudioVolume(it.roundToInt()) },
                    valueRange = 0f..audio.maxVolume.coerceAtLeast(1).toFloat(),
                    modifier = Modifier.weight(0.78f).semantics { contentDescription = "미디어 볼륨" },
                )
            }
        }

        GrumCard(title = "소리 들어보기", icon = { Icon(Icons.Outlined.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            Button(
                onClick = actions.onAudioPreview,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text("▶ 저음 · 중음 · 고음 들어보기", fontWeight = FontWeight.Bold) }
            Text(
                audio.status.ifBlank { "슬라이더를 놓으면 자동으로 들려 줘요" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        GrumCard(title = "이퀄라이저 프리셋", icon = { Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            val presets = listOf("기본", "보컬 선명", "공간감 넓게", "저음 탄탄")
            presets.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { name ->
                        val chosen = audio.preset == name
                        if (chosen) {
                            Button(
                                onClick = { actions.onAudioPreset(name); actions.onAudioPreview() },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                            ) { Text(name, fontWeight = FontWeight.Bold) }
                        } else {
                            FilledTonalButton(
                                onClick = { actions.onAudioPreset(name); actions.onAudioPreview() },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                            ) { Text(name) }
                        }
                    }
                }
            }
            Text(
                if (audio.preset == "직접 조절") "지금은 직접 조절한 값이에요" else "지금 프리셋: ${audio.preset}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        GrumCard(title = "5밴드 이퀄라이저 (직접 조절)", icon = { Icon(Icons.Outlined.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            if (!audio.eqAvailable) {
                Text(
                    "이 폰은 출력 이퀄라이저 효과를 열지 못했어요. 프리셋·볼륨은 그대로 쓸 수 있어요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            val labels = audio.bandLabels.ifEmpty { listOf("60", "230", "910", "3.6k", "14k") }
            for (i in 0 until 5) {
                val value = audio.bands.getOrElse(i) { 50 }
                val level = value - 50
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        labels.getOrElse(i) { "${i + 1}" } + "Hz",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(0.22f),
                    )
                    Slider(
                        value = value.toFloat(),
                        onValueChange = { actions.onAudioBand(i, it.roundToInt()) },
                        onValueChangeFinished = actions.onAudioPreview,
                        valueRange = 0f..100f,
                        enabled = audio.eqAvailable,
                        modifier = Modifier.weight(0.62f).semantics { contentDescription = "${labels.getOrElse(i) { "" }}Hz 밴드" },
                    )
                    Text(
                        if (level > 0) "+$level" else "$level",
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.16f),
                    )
                }
            }
            Text("50 = 0 dB (원래 소리) · 위로 올리면 키우고 아래로 내리면 줄여요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        GrumCard(title = "공간감 · 저음", icon = { Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            Text("공간감 (Virtualizer) ${audio.space}", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = audio.space.toFloat(),
                onValueChange = { actions.onAudioSpace(it.roundToInt()) },
                valueRange = 0f..100f,
                enabled = audio.spaceAvailable,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "공간감" },
            )
            if (!audio.spaceAvailable) {
                Text("이 폰은 공간감 효과를 지원하지 않아요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("저음 탄탄 (BassBoost) ${audio.bass}", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = audio.bass.toFloat(),
                onValueChange = { actions.onAudioBass(it.roundToInt()) },
                onValueChangeFinished = actions.onAudioPreview,
                valueRange = 0f..100f,
                enabled = audio.bassAvailable,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "저음" },
            )
            if (!audio.bassAvailable) {
                Text("이 폰은 저음 강조 효과를 지원하지 않아요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        audio.error?.let { err ->
            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AudioIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.heightIn(min = 56.dp).semantics { contentDescription = label },
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

// ---- 7. 추가 어플 계획칸 (단답카드 + 우리 앱) ---------------------------------------------------------------------

@Composable
fun GrumAppsTab(
    quiz: GrumQuizUi,
    apps: List<GrumAppSlot>,
    eye: GrumEyeUi,
    actions: GrumActions,
) {
    GrumTabColumn {
        TabTitle("추가 어플 · 단답카드", "단답카드로 문제 풀고 암기하고, 우리 앱을 하나씩 더해요")

        GrumCard(title = "단답카드 · 음성 암기 퀴즈", icon = { Icon(Icons.Outlined.Quiz, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            Text(
                "문제집(전기·위험물 실기)을 한 장씩 읽어 주고 정답·암기 메모를 이어서 들려줘요. 눈으로 본 문제는 구름이가 사진으로 풀어 줘요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!quiz.active) {
                Button(
                    onClick = { actions.onQuizStart(null) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("음성 암기 퀴즈 시작", fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = actions.onSolve,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                ) {
                    Icon(Icons.Outlined.Visibility, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("단답카드 문제 풀기 (안경으로 문제 찍기)")
                }
                if (quiz.done > 0 && quiz.stage.isNotBlank()) {
                    Text(quiz.stage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            } else {
                Text(
                    "${quiz.index + 1} / ${quiz.total}" + if (quiz.subject.isNotBlank()) " · ${quiz.subject}" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                LinearProgressIndicator(
                    progress = { if (quiz.total > 0) (quiz.index + 1).toFloat() / quiz.total else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("문제", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(quiz.question, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                    }
                }
                if (quiz.revealed) {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("정답", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(quiz.answer, style = MaterialTheme.typography.bodyMedium)
                            if (quiz.memo.isNotBlank()) {
                                Text("암기: ${quiz.memo}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Text(quiz.stage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = actions.onQuizReveal,
                        enabled = !quiz.revealed,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    ) { Text("정답 보기·듣기") }
                    FilledTonalButton(
                        onClick = actions.onQuizNext,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    ) { Text("다음 문제") }
                }
                OutlinedButton(
                    onClick = actions.onQuizStop,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("퀴즈 멈추기") }
            }
            if (eye.mode == "solve" && eye.answer != null) {
                Text("안경으로 푼 마지막 문제의 풀이가 홈에 있어요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        GrumCard(title = "우리 앱", icon = { Icon(Icons.Outlined.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) {
            apps.forEach { app ->
                Card(
                    onClick = { actions.onOpenApp(app) },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(app.title, style = MaterialTheme.typography.titleSmall)
                        Text(app.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(
                "앞으로 여기에 우리가 만드는 앱(문제집·퀴즈·메모·연습 등)을 하나씩 추가해요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}
