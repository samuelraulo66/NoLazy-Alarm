package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.service.AlarmService
import com.example.MainActivity

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getIntExtra("ALARM_ID", -1)
        val hour = intent.getIntExtra("ALARM_HOUR", 0)
        val minute = intent.getIntExtra("ALARM_MINUTE", 0)
        val challenge = intent.getStringExtra("ALARM_CHALLENGE") ?: "RANDOM_PASSWORD"
        val difficulty = intent.getStringExtra("ALARM_DIFFICULTY") ?: "EASY"

        Log.d("AlarmReceiver", "Alarm broadcast received! Id: $alarmId")

        if (alarmId != -1) {
            // Start the foreground ringer and vibrator service
            val serviceIntent = Intent(context, AlarmService::class.java).apply {
                putExtra("ALARM_ID", alarmId)
                putExtra("ALARM_HOUR", hour)
                putExtra("ALARM_MINUTE", minute)
                putExtra("ALARM_CHALLENGE", challenge)
                putExtra("ALARM_DIFFICULTY", difficulty)
            }
            
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }
            } catch (e: Exception) {
                Log.e("AlarmReceiver", "Failed to start AlarmService foreground", e)
            }

            // Also, directly bring the Main Activity to foreground to show the challenge
            val activityIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("TRIGGER_ALARM", true)
                putExtra("ALARM_ID", alarmId)
                putExtra("ALARM_HOUR", hour)
                putExtra("ALARM_MINUTE", minute)
                putExtra("ALARM_CHALLENGE", challenge)
                putExtra("ALARM_DIFFICULTY", difficulty)
            }
            context.startActivity(activityIntent)
        }
    }
}
