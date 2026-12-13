@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fersaiyan.cyanbridge.shared.ui.grum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.fersaiyan.cyanbridge.shared.ai.GrumAiChoice

/**
 * 구름 서버 — the one screen the owner needs for 구름이: the server address, the glasses key, one tap to test it, and
 * the current state in plain words (which AI answers, whether Live runs as 구름이, the installed build against the
 * newest one, the phone calendar permission).
 *
 * Nothing is debug material here: no provider radios, no Tasker, no third-party gear, no subscription. The engine's
 * own CyanBridge screens stay behind 엔진 설정 (CLAUDE.md).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrumServerScreen(
    state: GrumServerUiState,
    onBaseUrl: (String) -> Unit,
    onKey: (String) -> Unit,
    onModel: (String) -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    onChooseGrum: () -> Unit,
    onCheckUpdate: () -> Unit,
    onRequestCalendar: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showKey by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text("구름 서버", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SectionCard(title = "구름 서버 연결") {
                    Text(
                        "주소는 /v1 까지만 넣으면 돼요. 열쇠는 구름앱 → 설정 → 안경 → 주소·열쇠 보기에서 확인해요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = state.baseUrl,
                        onValueChange = onBaseUrl,
                        label = { Text("서버 주소") },
                        placeholder = { Text("https://…/v1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("grum_server_url"),
                    )
                    OutlinedTextField(
                        value = state.keyDraft,
                        onValueChange = onKey,
                        label = { Text("안경 열쇠") },
                        placeholder = { Text(if (state.keyStored) "저장돼 있어요 · 바꿀 때만 새로 넣기" else "gk_…") },
                        singleLine = true,
                        visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "가리기" else "보기") }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("grum_server_key"),
                    )
                    OutlinedTextField(
                        value = state.model,
                        onValueChange = onModel,
                        label = { Text("모델") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("grum_server_model"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSave,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text("저장") }
                        FilledTonalButton(
                            onClick = onTest,
                            enabled = !state.testing,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            if (state.testing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.size(8.dp))
                            }
                            Text("연결 테스트")
                        }
                    }
                    if (state.status.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (state.statusOk) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = if (state.statusOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                state.status,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (state.statusOk) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                                modifier = Modifier.semantics { contentDescription = "연결 상태: ${state.status}" },
                            )
                        }
                    }
                }
            }

            item {
                SectionCard(title = "지금 상태") {
                    StatusLine("쓰는 AI", "${state.aiChoice.emoji} ${state.aiChoice.label}")
                    StatusLine("구름이 라이브", if (state.liveReady) "준비됐어요 · 구름이 성격·기억·도구로 답해요" else "서버 열쇠가 있어야 구름이로 답해요")
                    StatusLine("깔린 앱", state.versionLabel.ifBlank { "알 수 없음" })
                    HorizontalDivider()
                    Text(
                        "라이브 도구 · 서버: 기억 찾기 · 일정 보기/등록 · 노트 보기/쓰기 · 공학 계산 · 상태 점검 · 웹 검색",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "라이브 도구 · 폰: 앱 열기 · 삼성 메모 · 폰 캘린더",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.aiChoice != GrumAiChoice.GRUM) {
                        OutlinedButton(
                            onClick = onChooseGrum,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text("지금 이 서버를 구름이로 쓰기") }
                    }
                }
            }

            item {
                SectionCard(title = "업데이트") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.size(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(state.latestBuildLabel.ifBlank { "아직 확인하지 않았어요" }, style = MaterialTheme.typography.bodyMedium)
                            if (state.updateNote.isNotBlank()) {
                                Text(
                                    state.updateNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        TextButton(onClick = onCheckUpdate, enabled = !state.checkingUpdate) {
                            if (state.checkingUpdate) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text("확인")
                        }
                    }
                    Text(
                        "폰에서 업데이트: 무선 디버깅을 켜고 터미널에 bash ~/grum-update.sh (시험판은 BRANCH=dev/… 앞에 붙여요).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "삼성 기기는 직접 설치를 '악성 앱 의심'으로 막아서 ADB 설치만 돼요. 막히면 설정 → 배터리·개발자 옵션의 무선 디버깅을 껐다 켜고 다시 붙여 주세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                SectionCard(title = "폰 권한") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("캘린더", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                if (state.calendarAllowed) "허용됨 · 일정을 폰 캘린더에도 넣을 수 있어요" else "허용하면 안경이 폰 캘린더 일정을 읽고 넣을 수 있어요",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!state.calendarAllowed) {
                            OutlinedButton(onClick = onRequestCalendar, shapes = ButtonDefaults.shapes()) { Text("허용") }
                        }
                    }
                    HorizontalDivider()
                    Text(
                        "마이크·카메라·블루투스 권한은 첫 화면에서 안경을 연결할 때 한 번에 물어봐요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The 구름 서버 card's state; [statusOk] colours the last test's line. */
data class GrumServerUiState(
    val baseUrl: String = "",
    /** What is typed in the key field; empty when nothing new is being entered. */
    val keyDraft: String = "",
    val keyStored: Boolean = false,
    val model: String = "grum",
    val aiChoice: GrumAiChoice = GrumAiChoice.GRUM,
    val liveReady: Boolean = false,
    val status: String = "",
    val statusOk: Boolean = false,
    val testing: Boolean = false,
    val versionLabel: String = "",
    val latestBuildLabel: String = "",
    val updateNote: String = "",
    val checkingUpdate: Boolean = false,
    val calendarAllowed: Boolean = false,
)

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** 2-3 lines on the settings screen's first card: where the server is and whether it works. */
@Composable
fun GrumServerSummaryCard(
    state: GrumServerUiState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onOpen,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = modifier.fillMaxWidth().heightIn(min = 88.dp).testTag("grum_server_card"),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.size(8.dp))
                Text("구름 서버 연결", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onOpen) { Text("열기") }
            }
            Text(
                when {
                    state.liveReady -> "구름이로 답하고 있어요 · ${state.model}"
                    state.keyStored -> "열쇠는 저장돼 있지만 구름이로 연결되지 않았어요"
                    else -> "서버 주소·열쇠를 넣으면 구름이가 성격·기억·도구로 답해요"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (state.baseUrl.isNotBlank()) {
                Text(
                    state.baseUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                )
            }
        }
    }
}
