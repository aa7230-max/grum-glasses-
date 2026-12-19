@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fersaiyan.cyanbridge.shared.ui.grum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 구름이랑 라이브 — the glasses' full-screen live view of the continuous eye talk (the same live
 * 구름 talk the clover app runs full-screen): the glasses camera frame goes to 구름이, her answer
 * streams in and is spoken, and the microphone keeps listening for the next thing the owner says.
 */
@Composable
fun GrumLiveScreen(
    eye: GrumEyeUi,
    link: GrumLinkUi,
    onStop: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** "지금 보기": take a fresh photo and let 구름이 look at it (the talk goes on). */
    onLook: () -> Unit = {},
    onLiveToggle: () -> Unit = {},
    /** Draws the JPEG bytes (platform decoder); null keeps the screen without a preview. */
    photoImage: (@Composable (ByteArray, Modifier) -> Unit)? = null,
    /** The glasses' live video, drawn instead of the last photo while it runs; null when there is none. */
    liveVideo: (@Composable (Modifier) -> Unit)? = null,
    /** One line about the live video ("안경 영상 연결 중…"). */
    liveStatus: String = "",
) {
    val connected = link.status == GrumLinkStatus.CONNECTED
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("구름이 라이브", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !connected -> "안경 연결을 확인해 주세요"
                            link.deviceName != null -> "안경 · ${link.deviceName}"
                            else -> "안경 카메라와 마이크로 보고 듣고 있어요"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onClose, shapes = ButtonDefaults.shapes()) { Text("닫기") }
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val shot = eye.photo
                    if (liveVideo != null) {
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            liveVideo(Modifier.fillMaxWidth().heightIn(max = 300.dp).padding(4.dp))
                        }
                        Text("안경이 지금 보는 화면 (라이브)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    } else if (shot != null && photoImage != null) {
                        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            photoImage(shot, Modifier.fillMaxWidth().heightIn(max = 260.dp).padding(4.dp))
                        }
                        Text("안경이 방금 찍은 사진", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (liveStatus.isNotBlank()) Text(liveStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
                            Text("☁️", fontSize = 62.sp)
                        }
                    }
                    Text(
                        when {
                            eye.listening -> "듣고 있어요 · 말해 주세요"
                            eye.busy || eye.conversation -> eye.stage.ifBlank { "구름이가 보고 있어요…" }
                            eye.error != null -> "구름이가 보지 못했어요"
                            eye.answer != null -> "대화를 마쳤어요"
                            else -> eye.stage.ifBlank { "구름이가 보고 들어요" }
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    if (eye.busy || eye.conversation) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp))
                    }
                    if (eye.heard.isNotBlank()) {
                        Text(
                            "들었어요: \"${eye.heard}\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                        )
                    }
                    eye.error?.let { message ->
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            eye.answer?.let { reply ->
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "구름이" + if (eye.turns > 1) " · ${eye.turns}번째 답" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        GrumAnswerText(reply, MaterialTheme.typography.bodyLarge, expandedByDefault = eye.mode == "solve")
                    }
                }
            }

            if (eye.conversation) {
                OutlinedButton(
                    onClick = onLiveToggle,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(if (liveStatus.isBlank()) "안경 영상 켜기 (실험)" else "안경 영상 끄기") }
                OutlinedButton(
                    onClick = onLook,
                    enabled = !eye.busy,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text("지금 보기 (사진 찍어서 보여주기)", style = MaterialTheme.typography.titleMedium) }
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                ) { Text("대화 끝내기", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            } else {
                Button(
                    onClick = onClose,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text("돌아가기", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            }
            Text(
                "'헤이 구름'이라고 부르면 말로만 대화해요 · '이거 보여?'라고 하거나 버튼을 누르면 사진을 찍어 같이 봐요 · '그만'이라고 하면 끝나요",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The answer, folded to a few lines until the owner taps it open (long answers used to fill the screen). */
@Composable
internal fun GrumAnswerText(reply: String, style: TextStyle, expandedByDefault: Boolean = false) {
    var open by remember(reply.take(24), expandedByDefault) { mutableStateOf(expandedByDefault) }
    val long = reply.length > 90
    Text(
        reply,
        style = style,
        maxLines = if (open || !long) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
    )
    if (long) {
        TextButton(onClick = { open = !open }, shapes = ButtonDefaults.shapes()) { Text(if (open) "접기" else "펼치기") }
    }
}
