package com.fersaiyan.cyanbridge.grum

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.TimeZone

/**
 * The phone's own calendar, for the glasses tools (`add_calendar_event`, `list_calendar_events`) and for anything else
 * in 구름 안경 that has to read or write an event.
 *
 * It writes through [CalendarContract] with the owner's own calendar app doing the ringing, the same way
 * `RemindMeCalendar` does for Remind Me. The permission pair ([Manifest.permission.READ_CALENDAR],
 * [Manifest.permission.WRITE_CALENDAR]) is declared in the manifest and asked for in the 구름 서버 screen; without it
 * every call here answers "권한이 없어요" instead of failing silently (owner 2026-12-13: 기기 캘린더를 읽고 쓸 수 있게).
 */
internal object GrumPhoneCalendar {
    private const val TAG = "GrumPhoneCalendar"
    private const val EVENT_MINUTES = 30L

    data class Event(val title: String, val beginMs: Long, val calendar: String)

    fun hasPermission(context: Context): Boolean =
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    /** The owner's Google calendar first (his real schedule), else any calendar he may write to. */
    fun writableCalendarId(context: Context): Long? {
        if (!hasPermission(context)) return null
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
        )
        val selection = "${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        val found = runCatching {
            context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, projection, selection, args, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(Triple(c.getLong(0), c.getString(1).orEmpty().lowercase(), c.getString(2).orEmpty()))
                    }
                }
            }.orEmpty()
        }.onFailure { Log.w(TAG, "Calendars not readable", it) }.getOrDefault(emptyList()) ?: emptyList()
        if (found.isEmpty()) return null
        val google = found.firstOrNull { it.second.contains("gmail.com") || it.second.contains("google") }
        return (google ?: found.first()).first
    }

    /** Adds an event with an alert at its start. Null when it could not be added. */
    fun add(context: Context, title: String, atMs: Long, minutes: Long = EVENT_MINUTES): Long? {
        val calendarId = writableCalendarId(context) ?: return null
        return runCatching {
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, title.take(200))
                put(CalendarContract.Events.DTSTART, atMs)
                put(CalendarContract.Events.DTEND, atMs + minutes * 60_000L)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(CalendarContract.Events.HAS_ALARM, 1)
            }
            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) ?: return null
            val eventId = ContentUris.parseId(uri)
            context.contentResolver.insert(
                CalendarContract.Reminders.CONTENT_URI,
                ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, 0)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                },
            )
            eventId
        }.onFailure { Log.w(TAG, "Event not added", it) }.getOrNull()
    }

    /** The next [days] days of events, soonest first, at most [limit]. Empty without permission. */
    fun upcoming(context: Context, days: Int, limit: Int = 10): List<Event> {
        if (!hasPermission(context)) return emptyList()
        val now = System.currentTimeMillis()
        val end = now + days.coerceIn(1, 60) * 86_400_000L
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, now)
        ContentUris.appendId(builder, end)
        val projection = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
        return runCatching {
            context.contentResolver.query(builder.build(), projection, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
                buildList {
                    while (c.moveToNext() && size < limit) {
                        add(Event(c.getString(0).orEmpty(), c.getLong(1), c.getString(2).orEmpty()))
                    }
                }
            }.orEmpty()
        }.onFailure { Log.w(TAG, "Events not readable", it) }.getOrDefault(emptyList()) ?: emptyList()
    }
}
