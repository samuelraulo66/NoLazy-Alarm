package com.example.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.Alarm
import com.example.receiver.AlarmReceiver
import java.util.Calendar

class AlarmScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun scheduleAlarm(alarm: Alarm) {
        if (!alarm.isActive) return

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("ALARM_ID", alarm.id)
            putExtra("ALARM_HOUR", alarm.hour)
            putExtra("ALARM_MINUTE", alarm.minute)
            putExtra("ALARM_CHALLENGE", alarm.challengeType)
            putExtra("ALARM_DIFFICULTY", alarm.difficulty)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Calculate trigger time
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, alarm.hour)
            set(Calendar.MINUTE, alarm.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            // If the time is in the past, schedule for tomorrow
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        // Handle repeat logic - find next active day if repeat days are enabled
        val nextTriggerTime = getNextTriggerTimeForRepeat(calendar.timeInMillis, alarm.repeatDays)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        nextTriggerTime,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        nextTriggerTime,
                        pendingIntent
                    )
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextTriggerTime,
                    pendingIntent
                )
            }
            Log.d("AlarmScheduler", "Alarm scheduled successfully for id: ${alarm.id} at ${Calendar.getInstance().apply { timeInMillis = nextTriggerTime }.time}")
        } catch (e: Exception) {
            Log.e("AlarmScheduler", "Failed to schedule alarm", e)
        }
    }

    fun cancelAlarm(alarm: Alarm) {
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
        Log.d("AlarmScheduler", "Alarm cancelled for id: ${alarm.id}")
    }

    private fun getNextTriggerTimeForRepeat(baseTime: Long, repeatDays: String): Long {
        if (repeatDays.isEmpty() || repeatDays == "Once" || repeatDays == "None") {
            return baseTime
        }

        // Days check
        val targetCalendar = Calendar.getInstance().apply { timeInMillis = baseTime }
        val todayCalendar = Calendar.getInstance()

        // Days mapping
        val activeDaysSet = repeatDays.split(",").map { it.trim() }.toSet()
        if (activeDaysSet.isEmpty()) return baseTime

        // Try standard active combinations (Daily, Weekdays, Weekends) or check day by day
        val dayNames = mapOf(
            Calendar.SUNDAY to "Sun",
            Calendar.MONDAY to "Mon",
            Calendar.TUESDAY to "Tue",
            Calendar.WEDNESDAY to "Wed",
            Calendar.THURSDAY to "Thu",
            Calendar.FRIDAY to "Fri",
            Calendar.SATURDAY to "Sat"
        )

        // Loop forward up to 8 days to find the next active day of week matching our list
        for (i in 0..7) {
            val checkTime = targetCalendar.timeInMillis
            val dayOfWeek = targetCalendar.get(Calendar.DAY_OF_WEEK)
            val dayName = dayNames[dayOfWeek] ?: ""

            val matches = when {
                activeDaysSet.contains("Daily") -> true
                activeDaysSet.contains("Weekdays") && dayOfWeek in listOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY) -> true
                activeDaysSet.contains("Weekends") && dayOfWeek in listOf(Calendar.SATURDAY, Calendar.SUNDAY) -> true
                activeDaysSet.contains(dayName) -> true
                else -> false
            }

            if (matches && checkTime > todayCalendar.timeInMillis) {
                return checkTime
            }
            targetCalendar.add(Calendar.DAY_OF_YEAR, 1)
        }

        return baseTime
    }
}
