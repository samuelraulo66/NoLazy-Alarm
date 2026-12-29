package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.scheduler.AlarmScheduler
import com.example.service.AlarmService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.*
import kotlin.random.Random

class AlarmViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: AlarmRepository
    private val scheduler: AlarmScheduler
    private val sharedPrefs = application.getSharedPreferences("NoLazyAlarmPrefs", Context.MODE_PRIVATE)

    // Flow emitters
    val allAlarms: StateFlow<List<Alarm>>
    val allHistory: StateFlow<List<AlarmHistory>>

    // UI state
    private val _activeAlarm = MutableStateFlow<Alarm?>(null)
    val activeAlarm = _activeAlarm.asStateFlow()

    private val _isRinging = MutableStateFlow(false)
    val isRinging = _isRinging.asStateFlow()

    // Challenge screen States
    private val _challengeType = MutableStateFlow("RANDOM_PASSWORD")
    val challengeType = _challengeType.asStateFlow()

    private val _difficulty = MutableStateFlow("EASY")
    val difficulty = _difficulty.asStateFlow()

    private val _challengeDisplay = MutableStateFlow("")
    val challengeDisplay = _challengeDisplay.asStateFlow()

    private val _challengeInput = MutableStateFlow("")
    val challengeInput = _challengeInput.asStateFlow()

    private val _errorMessage = MutableStateFlow("")
    val errorMessage = _errorMessage.asStateFlow()

    // Memory Challenge special states
    private val _isMemoryVisible = MutableStateFlow(false)
    val isMemoryVisible = _isMemoryVisible.asStateFlow()

    private val _memoryCountdown = MutableStateFlow(3)
    val memoryCountdown = _memoryCountdown.asStateFlow()

    // Settings States
    private val _isDarkMode = MutableStateFlow(sharedPrefs.getBoolean("dark_mode", true))
    val isDarkMode = _isDarkMode.asStateFlow()

    private val _snoozeDuration = MutableStateFlow(sharedPrefs.getInt("snooze_duration", 5))
    val snoozeDuration = _snoozeDuration.asStateFlow()

    private val _alarmVolume = MutableStateFlow(sharedPrefs.getFloat("alarm_volume", 0.8f))
    val alarmVolume = _alarmVolume.asStateFlow()

    private val _vibrationEnabled = MutableStateFlow(sharedPrefs.getBoolean("vibration_enabled", true))
    val vibrationEnabled = _vibrationEnabled.asStateFlow()

    private val _defaultDifficulty = MutableStateFlow(sharedPrefs.getString("default_difficulty", "EASY") ?: "EASY")
    val defaultDifficulty = _defaultDifficulty.asStateFlow()

    // Motivation Quote state
    private val _showQuoteDialog = MutableStateFlow(false)
    val showQuoteDialog = _showQuoteDialog.asStateFlow()

    private val _dismissalQuote = MutableStateFlow("")
    val dismissalQuote = _dismissalQuote.asStateFlow()

    // For editing / temporary alarm holds
    private val _editingAlarm = MutableStateFlow<Alarm?>(null)
    val editingAlarm = _editingAlarm.asStateFlow()

    // Streak and stats
    val totalAlarmsCount = MutableStateFlow(0)
    val successfulWakeupsCount = MutableStateFlow(0)
    val missedAlarmsCount = MutableStateFlow(0)
    val successRate = MutableStateFlow(0)
    val currentStreak = MutableStateFlow(0)
    val bestStreak = MutableStateFlow(0)

    private var memoryJob: Job? = null
    private var alarmStartTimestamp: Long = 0

    init {
        val database = AppDatabase.getDatabase(application)
        repository = AlarmRepository(database.alarmDao(), database.alarmHistoryDao())
        scheduler = AlarmScheduler(application)

        allAlarms = repository.allAlarms
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        allHistory = repository.allHistory
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        // Calculate statistics reactively when history changes
        viewModelScope.launch {
            allHistory.collect { historyList ->
                calculateStats(historyList)
            }
        }

        // Periodically refresh states if needed
        viewModelScope.launch {
            allAlarms.collect { alarms ->
                // Look for upcoming scheduled alarm count or auto resets if needed
            }
        }
    }

    // Settings adjustments
    fun setDarkMode(enabled: Boolean) {
        _isDarkMode.value = enabled
        sharedPrefs.edit().putBoolean("dark_mode", enabled).apply()
    }

    fun setSnoozeDuration(minutes: Int) {
        _snoozeDuration.value = minutes
        sharedPrefs.edit().putInt("snooze_duration", minutes).apply()
    }

    fun setAlarmVolume(volume: Float) {
        _alarmVolume.value = volume
        sharedPrefs.edit().putFloat("alarm_volume", volume).apply()
    }

    fun setVibrationEnabled(enabled: Boolean) {
        _vibrationEnabled.value = enabled
        sharedPrefs.edit().putBoolean("vibration_enabled", enabled).apply()
    }

    fun setDefaultDifficulty(diff: String) {
        _defaultDifficulty.value = diff
        sharedPrefs.edit().putString("default_difficulty", diff).apply()
    }

    // Alarm persistence actions
    fun saveAlarm(hour: Int, minute: Int, repeatDays: String, challengeType: String, difficulty: String) {
        viewModelScope.launch {
            val isEdit = _editingAlarm.value != null
            val alarm = if (isEdit) {
                _editingAlarm.value!!.copy(
                    hour = hour,
                    minute = minute,
                    repeatDays = repeatDays,
                    challengeType = challengeType,
                    difficulty = difficulty,
                    isActive = true
                )
            } else {
                Alarm(
                    hour = hour,
                    minute = minute,
                    repeatDays = repeatDays,
                    challengeType = challengeType,
                    difficulty = difficulty,
                    isActive = true
                )
            }

            if (isEdit) {
                // Cancel old schedules first, then update
                scheduler.cancelAlarm(alarm)
                repository.updateAlarm(alarm)
                _editingAlarm.value = null
            } else {
                val newId = repository.insertAlarm(alarm)
                // Assign inserted ID before scheduling
                val savedAlarm = alarm.copy(id = newId.toInt())
                scheduler.scheduleAlarm(savedAlarm)
                return@launch
            }
            scheduler.scheduleAlarm(alarm)
        }
    }

    fun deleteAlarm(alarm: Alarm) {
        viewModelScope.launch {
            scheduler.cancelAlarm(alarm)
            repository.deleteAlarm(alarm)
        }
    }

    fun toggleAlarmActive(alarm: Alarm, active: Boolean) {
        viewModelScope.launch {
            val updated = alarm.copy(isActive = active)
            repository.updateAlarm(updated)
            if (active) {
                scheduler.scheduleAlarm(updated)
            } else {
                scheduler.cancelAlarm(updated)
            }
        }
    }

    fun setEditingAlarm(alarm: Alarm?) {
        _editingAlarm.value = alarm
    }

    // Trigger & Challenge Flow Methods
    fun triggerAlarm(alarmId: Int, hour: Int, minute: Int, challenge: String, diff: String) {
        viewModelScope.launch {
            val alarm = repository.getAlarmById(alarmId) ?: Alarm(id = alarmId, hour = hour, minute = minute, repeatDays = "Once", challengeType = challenge, difficulty = diff)
            _activeAlarm.value = alarm
            _challengeType.value = challenge
            _difficulty.value = diff
            _isRinging.value = true
            _challengeInput.value = ""
            _errorMessage.value = ""
            alarmStartTimestamp = System.currentTimeMillis()

            generateChallenge()
        }
    }

    fun dismissRingingAlarmOffline() {
        // Safe check for testing alarms directly
        _isRinging.value = false
        _activeAlarm.value = null
        AlarmService.stopService(getApplication())
    }

    // Challenge Generator
    fun generateChallenge() {
        _challengeInput.value = ""
        _errorMessage.value = ""
        val diff = _difficulty.value
        val type = _challengeType.value

        when (type) {
            "RANDOM_PASSWORD" -> {
                _challengeDisplay.value = generateRandomPassword(diff, reverse = false)
            }
            "REVERSE_PASSWORD" -> {
                _challengeDisplay.value = generateRandomPassword(diff, reverse = true)
            }
            "MATH" -> {
                _challengeDisplay.value = generateMathEquation(diff)
            }
            "MEMORY" -> {
                _challengeDisplay.value = generateMemorySequence(diff)
                startMemoryTransition()
            }
            "TYPING" -> {
                _challengeDisplay.value = getMotivationalSentence(diff)
            }
        }
    }

    private fun generateRandomPassword(diff: String, reverse: Boolean): String {
        val length = when (diff) {
            "EASY" -> 4
            "MEDIUM" -> 6
            "HARD" -> 8
            else -> 4
        }
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // Avoid easily confused chars O and 1
        return (1..length)
            .map { chars[Random.nextInt(chars.length)] }
            .joinToString("")
    }

    private var mathSol = 0
    private fun generateMathEquation(diff: String): String {
        return when (diff) {
            "EASY" -> {
                val num1 = Random.nextInt(2, 10)
                val num2 = Random.nextInt(2, 10)
                val operator = if (Random.nextBoolean()) "+" else "-"
                mathSol = if (operator == "+") num1 + num2 else num1 - num2
                "$num1 $operator $num2"
            }
            "MEDIUM" -> {
                val op = Random.nextInt(3)
                if (op == 0) { // Addition
                    val num1 = Random.nextInt(15, 60)
                    val num2 = Random.nextInt(15, 60)
                    mathSol = num1 + num2
                    "$num1 + $num2"
                } else if (op == 1) { // Subtraction
                    val num1 = Random.nextInt(30, 80)
                    val num2 = Random.nextInt(10, 30)
                    mathSol = num1 - num2
                    "$num1 - $num2"
                } else { // Multiplication
                    val num1 = Random.nextInt(3, 10)
                    val num2 = Random.nextInt(4, 9)
                    mathSol = num1 * num2
                    "$num1 × $num2"
                }
            }
            "HARD" -> {
                val op = Random.nextInt(3)
                if (op == 0) { // Heavy Add
                    val num1 = Random.nextInt(100, 400)
                    val num2 = Random.nextInt(100, 400)
                    mathSol = num1 + num2
                    "$num1 + $num2"
                } else if (op == 1) { // Heavy Sub
                    val num1 = Random.nextInt(300, 600)
                    val num2 = Random.nextInt(100, 300)
                    mathSol = num1 - num2
                    "$num1 - $num2"
                } else { // Hard Multiplication
                    val num1 = Random.nextInt(11, 20)
                    val num2 = Random.nextInt(6, 15)
                    mathSol = num1 * num2
                    "$num1 × $num2"
                }
            }
            else -> "5 + 5"
        }
    }

    private fun generateMemorySequence(diff: String): String {
        val length = when (diff) {
            "EASY" -> 4
            "MEDIUM" -> 6
            "HARD" -> 8
            else -> 4
        }
        return (1..length).map { Random.nextInt(0, 10).toString() }.joinToString("")
    }

    private fun startMemoryTransition() {
        memoryJob?.cancel()
        _isMemoryVisible.value = true
        _memoryCountdown.value = 3
        memoryJob = viewModelScope.launch {
            while (_memoryCountdown.value > 1) {
                delay(1000)
                _memoryCountdown.value -= 1
            }
            // Count completed
            delay(1000)
            _isMemoryVisible.value = false
        }
    }

    private fun getMotivationalSentence(diff: String): String {
        val lists = when (diff) {
            "EASY" -> listOf(
                "Wake up and shine.",
                "Today is a clean slate.",
                "Conquer the morning.",
                "Rise and grind."
            )
            "MEDIUM" -> listOf(
                "Discipline beats motivation every day.",
                "Action is the foundational key to success.",
                "Sleep is a cousin of death, wake up.",
                "No excuses. Early bird catches the worm."
            )
            "HARD" -> listOf(
                "I will wake up and achieve my core athletic and career goals.",
                "Do not sleep on your potential. The grind never stops.",
                "Success is not final, but wake up and claim your destiny.",
                "The only bad workout or work day is the one you slept through."
            )
            else -> listOf("Wake up and shine.")
        }
        return lists[Random.nextInt(lists.size)]
    }

    // Submit user challenge entry
    fun updateChallengeInput(input: String) {
        _challengeInput.value = input
    }

    fun submitChallengeAnswer() {
        val userVal = _challengeInput.value.trim()
        val displayVal = _challengeDisplay.value
        val type = _challengeType.value
        val alarm = _activeAlarm.value

        var isCorrect = false

        when (type) {
            "RANDOM_PASSWORD" -> {
                isCorrect = userVal.equals(displayVal, ignoreCase = true)
            }
            "REVERSE_PASSWORD" -> {
                val reversed = displayVal.reversed()
                isCorrect = userVal.equals(reversed, ignoreCase = true)
            }
            "MATH" -> {
                val parsedInt = userVal.toIntOrNull()
                isCorrect = parsedInt != null && parsedInt == mathSol
            }
            "MEMORY" -> {
                isCorrect = userVal == displayVal
            }
            "TYPING" -> {
                // Ignore case, punctuation, extra whitespaces to reduce annoying mistypes
                val normalizedUser = userVal.replace(Regex("[^a-zA-Z0-9]"), "").lowercase()
                val normalizedDisplay = displayVal.replace(Regex("[^a-zA-Z0-9]"), "").lowercase()
                isCorrect = normalizedUser == normalizedDisplay
            }
        }

        if (isCorrect) {
            // Dismiss alarm trigger success!
            _isRinging.value = false
            AlarmService.stopService(getApplication())

            // Insert into history
            viewModelScope.launch {
                if (alarm != null) {
                    val finishedAt = System.currentTimeMillis()
                    val history = AlarmHistory(
                        alarmId = alarm.id,
                        triggeredAt = alarmStartTimestamp,
                        dismissedAt = finishedAt,
                        success = true
                    )
                    repository.insertHistory(history)

                    // Reschedule alarm for repeat days if active
                    scheduler.scheduleAlarm(alarm)
                }

                _showQuoteDialog.value = true
                _dismissalQuote.value = getRandomMotivationalQuote()
                _activeAlarm.value = null
            }
        } else {
            _errorMessage.value = "Incorrect. Try again!"
            // Re-generate challenge if memory is active, so they can see a new number
            if (type == "MEMORY") {
                generateChallenge()
            }
        }
    }

    fun dismissQuoteDialog() {
        _showQuoteDialog.value = false
        _dismissalQuote.value = ""
    }

    private fun getRandomMotivationalQuote(): String {
        val quotes = listOf(
            "Success starts with waking up.",
            "Discipline beats motivation.",
            "Every morning is a new opportunity.",
            "Wake Up. No Excuses.",
            "Great things are done when men and mountains meet.",
            "The future belongs to those who prepare for it today.",
            "You did it! Now conquer the rest of your day."
        )
        return quotes[Random.nextInt(quotes.size)]
    }

    // Fast test alarm function to trigger in 5 seconds
    fun testAlarmNow(challenge: String, difficulty: String) {
        viewModelScope.launch {
            // Create a pseudo short test alarm
            val cal = Calendar.getInstance().apply {
                add(Calendar.SECOND, 5)
            }
            
            val testId = 999999
            val testAlarm = Alarm(
                id = testId,
                hour = cal.get(Calendar.HOUR_OF_DAY),
                minute = cal.get(Calendar.MINUTE),
                repeatDays = "Once",
                challengeType = challenge,
                difficulty = difficulty,
                isActive = true
            )
            
            val intent = android.content.Intent(getApplication() as Application, com.example.receiver.AlarmReceiver::class.java).apply {
                putExtra("ALARM_ID", testAlarm.id)
                putExtra("ALARM_HOUR", testAlarm.hour)
                putExtra("ALARM_MINUTE", testAlarm.minute)
                putExtra("ALARM_CHALLENGE", testAlarm.challengeType)
                putExtra("ALARM_DIFFICULTY", testAlarm.difficulty)
            }

            val pendingIntent = android.app.PendingIntent.getBroadcast(
                getApplication() as Application,
                testAlarm.id,
                intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )

            val alarmManager = (getApplication() as Application).getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(
                        android.app.AlarmManager.RTC_WAKEUP,
                        cal.timeInMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        android.app.AlarmManager.RTC_WAKEUP,
                        cal.timeInMillis,
                        pendingIntent
                    )
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                    android.app.AlarmManager.RTC_WAKEUP,
                    cal.timeInMillis,
                    pendingIntent
                )
            }
            Log.d("AlarmViewModel", "Test alarm queued in 5 seconds...")
        }
    }

    // Stats Calculation Panel
    private fun calculateStats(history: List<AlarmHistory>) {
        if (history.isEmpty()) {
            totalAlarmsCount.value = 0
            successfulWakeupsCount.value = 0
            missedAlarmsCount.value = 0
            successRate.value = 0
            currentStreak.value = 0
            bestStreak.value = 0
            return
        }

        val total = history.size
        val successes = history.count { it.success }
        val misses = total - successes

        totalAlarmsCount.value = total
        successfulWakeupsCount.value = successes
        missedAlarmsCount.value = misses
        successRate.value = ((successes.toFloat() / total.toFloat()) * 100).toInt()

        // Calculate streaks (group by days)
        var maxStreak = 0
        var currentSequence = 0
        var runningMax = 0

        // Sort history by date triggered
        val sortedHistory = history.sortedBy { it.triggeredAt }

        // Let's count consecutive daily successes
        val distinctDays = mutableSetOf<String>()
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

        var lastDay: String? = null

        for (h in sortedHistory) {
            if (h.success) {
                val dayStr = sdf.format(Date(h.triggeredAt))
                if (distinctDays.add(dayStr)) {
                    if (lastDay == null) {
                        currentSequence = 1
                    } else {
                        val currCal = Calendar.getInstance().apply { time = sdf.parse(dayStr)!! }
                        val prevCal = Calendar.getInstance().apply { time = sdf.parse(lastDay)!! }
                        prevCal.add(Calendar.DAY_OF_YEAR, 1)

                        if (currCal.get(Calendar.YEAR) == prevCal.get(Calendar.YEAR) &&
                            currCal.get(Calendar.DAY_OF_YEAR) == prevCal.get(Calendar.DAY_OF_YEAR)) {
                            currentSequence += 1
                        } else {
                            // Gap detected, reset sequence
                            currentSequence = 1
                        }
                    }
                    if (currentSequence > runningMax) {
                        runningMax = currentSequence
                    }
                    lastDay = dayStr
                }
            } else {
                // Failed alarms interrupt streaks
                currentSequence = 0
                lastDay = null
            }
        }

        bestStreak.value = runningMax
        
        // Calculate current streak
        val todayStr = sdf.format(Date())
        val yesterdayStr = sdf.format(Date(System.currentTimeMillis() - 86400000))

        if (distinctDays.contains(todayStr) || distinctDays.contains(yesterdayStr)) {
            currentStreak.value = currentSequence
        } else {
            currentStreak.value = 0
        }
    }

    fun clearStats() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }
}
