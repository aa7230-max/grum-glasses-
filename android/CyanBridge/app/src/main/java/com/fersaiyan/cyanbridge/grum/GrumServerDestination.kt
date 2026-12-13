package com.fersaiyan.cyanbridge.grum

import android.Manifest
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.fersaiyan.cyanbridge.ai.live.GrumLive
import com.fersaiyan.cyanbridge.localmodels.remote.RemoteOpenAiPrefs
import com.fersaiyan.cyanbridge.shared.ai.GrumAiChoice
import com.fersaiyan.cyanbridge.shared.ui.grum.GrumServerScreen
import com.fersaiyan.cyanbridge.shared.ui.grum.GrumServerUiState
import com.fersaiyan.cyanbridge.ui.nav.NavScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * 구름 서버 화면 (구름 안경): the server address, the glasses key, a one-tap connection test, the current state, the
 * update check against the newest successful APK build, and the phone-calendar permission.
 *
 * The key is write-only here: it is read from the encrypted store only to test the connection, and the field never
 * shows what is stored. Nothing is logged — not the key, not the address's answer body.
 */
class GrumServerDestination : NavScreen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()

            var baseUrl by remember { mutableStateOf(RemoteOpenAiPrefs.getBaseUrl(context)) }
            var model by remember { mutableStateOf(RemoteOpenAiPrefs.getModel(context).ifBlank { DEFAULT_MODEL }) }
            var keyDraft by remember { mutableStateOf("") }
            var keyStored by remember { mutableStateOf(RemoteOpenAiPrefs.getApiKey(context).isNotBlank()) }
            var status by remember { mutableStateOf("") }
            var statusOk by remember { mutableStateOf(false) }
            var testing by remember { mutableStateOf(false) }
            var aiChoice by remember { mutableStateOf(GrumAiMode.choice(context)) }
            var liveReady by remember { mutableStateOf(GrumLive.active(context)) }
            var calendarAllowed by remember { mutableStateOf(GrumPhoneCalendar.hasPermission(context)) }
            var latestBuild by remember { mutableStateOf("") }
            var updateNote by remember { mutableStateOf("") }
            var checkingUpdate by remember { mutableStateOf(false) }
            var versionLabel by remember { mutableStateOf(installedLabel()) }

            val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                // Read again: a partly-granted request is not enough for the calendar provider.
                calendarAllowed = GrumPhoneCalendar.hasPermission(context)
            }

            fun save() {
                val clean = normalizeBase(baseUrl)
                RemoteOpenAiPrefs.setBaseUrl(context, clean)
                RemoteOpenAiPrefs.setModel(context, model.trim().ifBlank { DEFAULT_MODEL })
                if (keyDraft.isNotBlank()) {
                    RemoteOpenAiPrefs.setApiKey(context, keyDraft)
                    keyDraft = ""
                    keyStored = RemoteOpenAiPrefs.getApiKey(context).isNotBlank()
                }
                baseUrl = clean
                liveReady = GrumLive.active(context)
                status = "저장했어요. '연결 테스트'로 확인해 보세요."
                statusOk = true
            }

            GrumServerScreen(
                state = GrumServerUiState(
                    baseUrl = baseUrl,
                    keyDraft = keyDraft,
                    keyStored = keyStored,
                    model = model,
                    aiChoice = aiChoice,
                    liveReady = liveReady,
                    status = status,
                    statusOk = statusOk,
                    testing = testing,
                    versionLabel = versionLabel,
                    latestBuildLabel = latestBuild,
                    updateNote = updateNote,
                    checkingUpdate = checkingUpdate,
                    calendarAllowed = calendarAllowed,
                ),
                onBaseUrl = { baseUrl = it },
                onKey = { keyDraft = it },
                onModel = { model = it },
                onSave = ::save,
                onTest = {
                    if (testing) return@GrumServerScreen
                    testing = true
                    status = ""
                    val askedBase = normalizeBase(baseUrl)
                    val key = keyDraft.ifBlank { RemoteOpenAiPrefs.getApiKey(context) }
                    scope.launch {
                        val result = testConnection(askedBase, key)
                        testing = false
                        statusOk = result.first
                        status = result.second
                        if (result.first) {
                            liveReady = GrumLive.active(context)
                            versionLabel = installedLabel()
                        }
                    }
                },
                onChooseGrum = {
                    GrumAiMode.setChoice(context, GrumAiChoice.GRUM)
                    aiChoice = GrumAiMode.choice(context)
                    liveReady = GrumLive.active(context)
                    status = if (liveReady) "이제 구름이가 답해요." else "주소·열쇠를 먼저 저장해 주세요."
                    statusOk = liveReady
                },
                onCheckUpdate = {
                    if (checkingUpdate) return@GrumServerScreen
                    checkingUpdate = true
                    scope.launch {
                        val latest = latestBuild()
                        checkingUpdate = false
                        if (latest == null) {
                            updateNote = "확인하지 못했어요. 인터넷을 확인하고 다시 눌러 주세요."
                            return@launch
                        }
                        latestBuild = latest.first
                        updateNote = updateAdvice(latest.second)
                        versionLabel = installedLabel()
                    }
                },
                onRequestCalendar = {
                    askCalendar.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                },
                onBack = ::finish,
            )
        }
    }

    private fun normalizeBase(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val root = com.fersaiyan.cyanbridge.shared.ai.OpenAiCompatible.serverBaseUrl(trimmed)
        return if (root.endsWith("/v1")) root else "$root/v1"
    }

    /** (ok, 한 줄) — a 401 is the key, a timeout is the address or the network; nothing else is guessed. */
    private suspend fun testConnection(base: String, key: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (base.isEmpty()) return@withContext false to "서버 주소를 먼저 넣어 주세요."
        if (key.isBlank()) return@withContext false to "안경 열쇠를 넣어 주세요. 구름앱 → 설정에서 확인할 수 있어요."
        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url("$base/models")
            .header("Authorization", "Bearer $key")
            .header("Accept", "application/json")
            .get()
            .build()
        try {
            client.newCall(request).execute().use { res ->
                val text = res.body?.string().orEmpty()
                when {
                    res.isSuccessful -> {
                        val id = runCatching {
                            JSONObject(text).optJSONArray("data")?.optJSONObject(0)?.optString("id")
                        }.getOrNull().orEmpty().ifBlank { DEFAULT_MODEL }
                        RemoteOpenAiPrefs.setBaseUrl(this@GrumServerDestination, base)
                        true to "연결됐어요 · 모델 $id"
                    }
                    res.code == 401 || res.code == 403 -> false to "열쇠가 맞지 않아요 (${res.code}). 주소·열쇠 보기에서 다시 확인해 주세요."
                    res.code == 404 -> false to "주소에 /v1 이 맞는지 확인해 주세요 (404)."
                    res.code == 429 -> false to "잠시 뒤에 다시 해 보세요 (429)."
                    else -> false to "서버가 ${res.code} 로 답했어요."
                }
            }
        } catch (e: Exception) {
            false to "서버에 닿지 못했어요. 주소와 인터넷을 확인해 주세요."
        }
    }

    /** The newest successful `Build Grum Glasses APK` run on main as (line, epoch ms), or null when unreadable. */
    private suspend fun latestBuild(): Pair<String, Long>? = withContext(Dispatchers.IO) {
        val client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
        val request = Request.Builder()
            .url("https://api.github.com/repos/aa7230-max/grum-glasses-/actions/workflows/build-apk.yml/runs?branch=main&status=success&per_page=1")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "grum-glasses-app")
            .get()
            .build()
        runCatching {
            client.newCall(request).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val runs = JSONObject(res.body?.string().orEmpty()).optJSONArray("workflow_runs") ?: return@use null
                val run = runs.optJSONObject(0) ?: return@use null
                val number = run.optInt("run_number", 0)
                val at = run.optString("updated_at").ifBlank { run.optString("created_at") }
                val atMs = runCatching { Instant.parse(at).toEpochMilli() }.getOrDefault(0L)
                "최신 빌드 #$number · ${shortTime(at)}" to atMs
            }
        }.getOrNull()
    }

    private fun updateAdvice(latestAtMs: Long): String {
        val installedAt = installedAtMs()
        if (installedAt <= 0L || latestAtMs <= 0L) return "폰에 깔린 앱과 직접 비교해 주세요."
        return if (latestAtMs > installedAt + 60_000L) {
            "폰에 깔린 앱보다 새 빌드가 있어요. bash ~/grum-update.sh 로 받으면 돼요."
        } else {
            "폰에 깔린 앱이 최신이에요."
        }
    }
    private fun installedAtMs(): Long = runCatching {
        packageManager.getPackageInfo(packageName, 0).lastUpdateTime
    }.getOrDefault(0L)

    private fun installedLabel(): String = runCatching {
        val info = packageManager.getPackageInfo(packageName, 0)
        "v${info.versionName} (${info.versionCode}) · ${shortTime(Instant.ofEpochMilli(info.lastUpdateTime).toString())}"
    }.getOrDefault("")

    private fun shortTime(iso: String): String = runCatching {
        val instant = Instant.parse(iso)
        DateTimeFormatter.ofPattern("M/d HH:mm").withZone(ZoneId.systemDefault()).format(instant)
    }.getOrDefault(iso.take(16))

    private companion object {
        const val DEFAULT_MODEL = "grum"
    }
}
