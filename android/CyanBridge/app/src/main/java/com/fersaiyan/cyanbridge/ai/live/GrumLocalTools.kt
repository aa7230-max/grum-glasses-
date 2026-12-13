package com.fersaiyan.cyanbridge.ai.live

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.fersaiyan.cyanbridge.grum.GrumPhoneCalendar
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * 구름 라이브 tools the app runs itself, on the phone (clover's `glasseslive.js` declares them in the session setup;
 * the phone is what can actually touch apps, the clipboard and the calendar).
 *
 * - `open_phone_app{app_name}`: opens an installed app by its Korean or English name.
 * - `save_samsung_memo{title, content}`: copies the note and hands it to Samsung Notes.
 * - `add_calendar_event{title, at|start}` / `list_calendar_events{days}`: the phone's calendar (needs the owner's
 *   calendar permission; without it the answer says so and nothing is written).
 *
 * Every answer is a small JSON the model reads back: `{"result":"ok", …}` or
 * `{"result":"unavailable","message":"…"}` with a line the model can say as it is. Nothing here throws into the
 * Live session, and nothing here reads or writes a secret.
 */
internal object GrumLocalTools {
    private const val TAG = "GrumLocalTools"
    const val OPEN_PHONE_APP = "open_phone_app"
    const val SAVE_SAMSUNG_MEMO = "save_samsung_memo"
    const val ADD_CALENDAR_EVENT = "add_calendar_event"
    const val LIST_CALENDAR_EVENTS = "list_calendar_events"

    /** Tools this app executes; the rest of the session's tools run on the 구름 server ([GrumLive.SERVER_TOOLS]). */
    val NAMES = setOf(OPEN_PHONE_APP, SAVE_SAMSUNG_MEMO, ADD_CALENDAR_EVENT, LIST_CALENDAR_EVENTS)

    private const val SAMSUNG_NOTES = "com.samsung.android.app.notes"

    fun handle(context: Context, name: String, args: JSONObject): JSONObject? = when (name) {
        OPEN_PHONE_APP -> openApp(context, args)
        SAVE_SAMSUNG_MEMO -> saveSamsungMemo(context, args)
        ADD_CALENDAR_EVENT -> addCalendarEvent(context, args)
        LIST_CALENDAR_EVENTS -> listCalendarEvents(context, args)
        else -> null
    }

    // ---- open_phone_app ------------------------------------------------------------------------------------------

    /** Names the owner says that are a package, or an intent that is not an app icon (dialer, settings, camera). */
    private val aliases: List<Pair<String, String>> = listOf(
        "카카오톡" to "com.kakao.talk", "카톡" to "com.kakao.talk", "kakaotalk" to "com.kakao.talk",
        "유튜브" to "com.google.android.youtube", "youtube" to "com.google.android.youtube",
        "삼성노트" to SAMSUNG_NOTES, "samsungnotes" to SAMSUNG_NOTES, "노트" to SAMSUNG_NOTES,
        "갤러리" to "com.sec.android.gallery3d", "gallery" to "com.sec.android.gallery3d",
        "메시지" to "com.samsung.android.messaging", "문자" to "com.samsung.android.messaging", "messages" to "com.samsung.android.messaging",
        "네이버지도" to "com.nhn.android.nmap", "navermap" to "com.nhn.android.nmap", "지도" to "com.nhn.android.nmap",
        "구글지도" to "com.google.android.apps.maps", "googlemaps" to "com.google.android.apps.maps",
        "네이버" to "com.nhn.android.search", "naver" to "com.nhn.android.search",
        "계산기" to "com.sec.android.app.popupcalculator", "calculator" to "com.sec.android.app.popupcalculator",
        "시계" to "com.sec.android.app.clockpackage", "알람" to "com.sec.android.app.clockpackage", "clock" to "com.sec.android.app.clockpackage",
        "음악" to "com.sec.android.app.music", "music" to "com.sec.android.app.music",
        "인터넷" to "com.sec.android.app.sbrowser", "브라우저" to "com.sec.android.app.sbrowser", "browser" to "com.sec.android.app.sbrowser",
        "구름앱" to "com.seacat.clover", "구름" to "com.seacat.clover", "클로버" to "com.seacat.clover", "clover" to "com.seacat.clover",
        "챗gpt" to "com.openai.chatgpt", "챗지피티" to "com.openai.chatgpt", "chatgpt" to "com.openai.chatgpt",
        "클로드" to "com.anthropic.claude", "claude" to "com.anthropic.claude",
        "인스타그램" to "com.instagram.android", "instagram" to "com.instagram.android",
        "틱톡" to "com.zhiliaoapp.musically", "tiktok" to "com.zhiliaoapp.musically",
        "스포티파이" to "com.spotify.music", "spotify" to "com.spotify.music",
        "텔레그램" to "org.telegram.messenger", "telegram" to "org.telegram.messenger",
        "쿠팡" to "com.coupang.mobile", "coupang" to "com.coupang.mobile",
        "배달의민족" to "com.baemin.user", "baemin" to "com.baemin.user",
    )

    /** What the owner names but no launcher icon shows. */
    private fun specialIntent(asked: String): Intent? = when (normalize(asked)) {
        "전화", "phone", "dialer", "다이얼" -> Intent(Intent.ACTION_DIAL)
        "설정", "settings" -> Intent(Settings.ACTION_SETTINGS)
        "카메라", "camera" -> Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        "스토어", "플레이스토어", "playstore" -> Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://search?q=구름"))
        else -> null
    }

    private fun normalize(raw: String): String = raw.trim().lowercase(Locale.ROOT)
        .removeSuffix("앱")
        .replace(Regex("[\\s\\-_·.,()\\[\\]{}/]"), "")

    private fun openApp(context: Context, args: JSONObject): JSONObject {
        val asked = args.optString("app_name").ifBlank { args.optString("app") }.ifBlank { args.optString("name") }.trim()
        if (asked.isEmpty()) return answer("unavailable", "어떤 앱을 열지 못 들었어요. 앱 이름을 다시 말해 주세요.")
        val wanted = normalize(asked)
        val pm = context.packageManager

        val launched = runCatching {
            // A stored name first: it answers with the owner's own icon label.
            val apps = launcherApps(pm, context.packageName)
            val byLabel = apps.firstOrNull { normalize(it.first) == wanted }
                ?: apps.firstOrNull { normalize(it.first).startsWith(wanted) }
                ?: apps.filter { it.first.length >= 2 && wanted.contains(normalize(it.first)) }
                    .minByOrNull { it.first.length }
                ?: apps.firstOrNull { asked.length >= 3 && normalize(it.first).contains(wanted) }
            val pkg = byLabel?.second
                ?: aliases.firstOrNull { normalize(it.first) == wanted || normalize(it.first).startsWith(wanted) }?.second
                ?: aliases.firstOrNull { asked.length >= 2 && wanted.contains(normalize(it.first)) }?.second
                ?: apps.firstOrNull { it.second.lowercase(Locale.ROOT).contains(wanted) }?.second
            if (pkg != null) {
                val launch = pm.getLaunchIntentForPackage(pkg) ?: return@runCatching null
                context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return@runCatching JSONObject()
                    .put("result", "ok")
                    .put("app", labelOf(pm, pkg) ?: pkg)
                    .put("package", pkg)
                    .put("message", "앱을 열었어요. 열린 화면을 짧게 확인해 주세요.")
            }
            val special = specialIntent(asked) ?: return@runCatching null
            context.startActivity(special.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            JSONObject().put("result", "ok").put("app", asked).put("message", "열었어요.")
        }.getOrElse { error ->
            Log.w(TAG, "open_phone_app failed: ${error.javaClass.simpleName}")
            null
        }
        return launched ?: answer("unavailable", "폰에서 '$asked' 앱을 찾지 못했어요. 앱 이름을 조금 더 정확히 말해 주세요.")
    }

    /** Every app with a launcher icon, as (label, package), excluding this app. */
    private fun launcherApps(pm: PackageManager, selfPackage: String): List<Pair<String, String>> = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == selfPackage) return@mapNotNull null
                val label = runCatching { info.loadLabel(pm).toString() }.getOrNull() ?: return@mapNotNull null
                label to pkg
            }
            .distinctBy { it.second }
            .sortedBy { it.first.length }
    }.getOrDefault(emptyList())

    private fun labelOf(pm: PackageManager, pkg: String): String? = runCatching {
        pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
    }.getOrNull()

    // ---- save_samsung_memo ---------------------------------------------------------------------------------------

    private fun saveSamsungMemo(context: Context, args: JSONObject): JSONObject {
        val title = args.optString("title").trim().take(120)
        val content = args.optString("content").ifBlank { args.optString("body") }.trim().take(3000)
        if (title.isEmpty() && content.isEmpty()) return answer("unavailable", "메모에 적을 내용을 못 들었어요. 다시 말해 주세요.")
        val text = listOf(title, content).filter { it.isNotBlank() }.joinToString("\n\n")

        // The clipboard always gets it: Samsung Notes' compose intent is not public, so the text has to be ready to
        // paste even when no app takes the share.
        val copied = runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(title.ifBlank { "구름 안경 메모" }, text))
            true
        }.getOrDefault(false)

        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
            clipData = ClipData.newPlainText(title.ifBlank { "구름 안경 메모" }, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val toNotes = Intent(share).setPackage(SAMSUNG_NOTES)
        val handed = runCatching {
            if (context.packageManager.resolveActivity(toNotes, 0) != null) {
                context.startActivity(toNotes)
                "notes"
            } else null
        }.getOrNull() ?: runCatching {
            // Notes installed but no share target: open it so the copied text can be pasted.
            val launch = context.packageManager.getLaunchIntentForPackage(SAMSUNG_NOTES) ?: return@runCatching null
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "opened"
        }.getOrNull()

        return when {
            handed == "notes" -> JSONObject().put("result", "ok")
                .put("message", "삼성 노트로 보냈어요. 클립보드에도 복사해 뒀어요.")
            handed == "opened" -> JSONObject().put("result", "ok")
                .put("message", "클립보드에 복사하고 삼성 노트를 열었어요. 붙여넣으면 돼요.")
            copied -> JSONObject().put("result", "ok")
                .put("message", "삼성 노트를 열지 못해 클립보드에만 복사했어요. 어디든 붙여넣을 수 있어요.")
            else -> answer("unavailable", "메모를 넘기지 못했어요. 폰에서 직접 적어 주세요.")
        }
    }

    // ---- calendar ------------------------------------------------------------------------------------------------

    private fun addCalendarEvent(context: Context, args: JSONObject): JSONObject {
        if (!GrumPhoneCalendar.hasPermission(context)) {
            return answer("unavailable", "폰 캘린더 권한이 없어요. 구름 안경의 구름 서버 화면에서 '캘린더 권한'을 허용해 주세요.")
        }
        val title = args.optString("title").trim().take(200)
        if (title.isEmpty()) return answer("unavailable", "일정 제목을 못 들었어요. 다시 말해 주세요.")
        val atMs = when {
            args.has("start") && args.optLong("start", 0L) > 0L -> args.optLong("start")
            else -> parseWhen(args.optString("at").ifBlank { args.optString("when") })
        } ?: return answer("unavailable", "언제인지 못 알아들었어요. \"내일 오후 3시\"처럼 다시 말해 주세요.")
        if (atMs < System.currentTimeMillis() - 60_000L) return answer("unavailable", "지난 시각이라 등록하지 않았어요.")
        val id = GrumPhoneCalendar.add(context, title, atMs)
            ?: return answer("unavailable", "폰 캘린더에 쓰지 못했어요. 캘린더 앱에 쓸 수 있는 달력이 있는지 확인해 주세요.")
        return JSONObject().put("result", "ok").put("event_id", id).put("start", atMs)
            .put("message", "폰 캘린더에 '${title}'을(를) 넣었어요.")
    }

    private fun listCalendarEvents(context: Context, args: JSONObject): JSONObject {
        if (!GrumPhoneCalendar.hasPermission(context)) {
            return answer("unavailable", "폰 캘린더 권한이 없어요. 구름 안경의 구름 서버 화면에서 '캘린더 권한'을 허용해 주세요.")
        }
        val days = args.optInt("days", 7).coerceIn(1, 60)
        val events = GrumPhoneCalendar.upcoming(context, days)
        if (events.isEmpty()) return JSONObject().put("result", "ok").put("events", org.json.JSONArray()).put("message", "앞으로 ${days}일 안에 일정이 없어요.")
        val out = org.json.JSONArray()
        events.forEach { e ->
            out.put(
                JSONObject().put("title", e.title)
                    .put("start", e.beginMs)
                    .put("calendar", e.calendar),
            )
        }
        return JSONObject().put("result", "ok").put("events", out)
    }

    /** "2026-12-14 15:00", "12/14 15:00", "내일 오후 3시", "모레 오전 9시 30분" → epoch millis, or null. */
    internal fun parseWhen(raw: String, now: LocalDateTime = LocalDateTime.now()): Long? {
        val text = raw.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return null
        if (text.matches(Regex("\\d{11,14}"))) return text.toLongOrNull()
        var date = now.toLocalDate()
        val full = Regex("(\\d{4})\\s*[-./년]\\s*(\\d{1,2})\\s*[-./월]\\s*(\\d{1,2})").find(text)
        val mon = Regex("(?<!\\d)(\\d{1,2})\\s*[-./월]\\s*(\\d{1,2})\\s*일?").find(text)
        if (full != null) {
            date = runCatching {
                LocalDate.of(full.groupValues[1].toInt(), full.groupValues[2].toInt(), full.groupValues[3].toInt())
            }.getOrNull() ?: date
        } else if (mon != null) {
            val year = if (mon.groupValues[1].toInt() < now.monthValue) now.year + 1 else now.year
            date = runCatching {
                LocalDate.of(year, mon.groupValues[1].toInt(), mon.groupValues[2].toInt())
            }.getOrNull() ?: date
        } else if ("모레" in text) {
            date = date.plusDays(2)
        } else if ("내일" in text) {
            date = date.plusDays(1)
        }
        val time = Regex("(\\d{1,2})\\s*[:시]\\s*(\\d{1,2})?").find(text) ?: return null
        var hour = time.groupValues[1].toInt()
        val minute = time.groupValues[2].toIntOrNull() ?: 0
        val afternoon = "오후" in text || Regex("pm", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val morning = "오전" in text || Regex("am", RegexOption.IGNORE_CASE).containsMatchIn(text)
        if (afternoon && hour < 12) hour += 12
        if (morning && hour == 12) hour = 0
        if (hour > 23 || minute > 59) return null
        return runCatching {
            LocalDateTime.of(date, LocalTime.of(hour, minute)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun answer(result: String, message: String): JSONObject =
        JSONObject().put("result", result).put("message", message)

    /** A short toast for the screen when the app is in front (the speech already says it when it is not). */
    fun toast(context: Context, text: String) {
        runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
    }
}
