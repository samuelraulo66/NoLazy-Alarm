package com.example

import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.delay
import androidx.compose.foundation.horizontalScroll
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntSize
import kotlin.math.cos
import kotlin.math.sin
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.Alarm
import com.example.data.AlarmHistory
import com.example.ui.theme.AccentGreen
import com.example.ui.theme.NoLazyAlarmTheme
import com.example.ui.theme.PrimaryDeepBlue
import com.example.ui.theme.SecondaryOrange
import com.example.viewmodel.AlarmViewModel
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {

    private var alarmViewModel: AlarmViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val viewModel: AlarmViewModel = viewModel()
            alarmViewModel = viewModel

            // Handle incoming alarm intent upon fresh creation
            LaunchedEffect(intent) {
                handleAlarmIntent(intent, viewModel)
            }

            val darkThemeState by viewModel.isDarkMode.collectAsStateWithLifecycle()

            NoLazyAlarmTheme(darkTheme = darkThemeState) {
                AppNavigator(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        alarmViewModel?.let { viewModel ->
            handleAlarmIntent(intent, viewModel)
        }
    }

    private fun handleAlarmIntent(intent: Intent?, viewModel: AlarmViewModel) {
        if (intent != null && intent.getBooleanExtra("TRIGGER_ALARM", false)) {
            val alarmId = intent.getIntExtra("ALARM_ID", -1)
            val hour = intent.getIntExtra("ALARM_HOUR", -1)
            val minute = intent.getIntExtra("ALARM_MINUTE", -1)
            val challenge = intent.getStringExtra("ALARM_CHALLENGE") ?: "RANDOM_PASSWORD"
            val difficulty = intent.getStringExtra("ALARM_DIFFICULTY") ?: "EASY"

            Log.d("MainActivity", "Handling alarm broadcast event direct in UI! Id: $alarmId at $hour:$minute")
            if (alarmId != -1) {
                viewModel.triggerAlarm(alarmId, hour, minute, challenge, difficulty)
            }
        }
    }
}

// Global Navigator holding Splash and Bottom Tab container & Full-screen overlays
@Composable
fun AppNavigator(viewModel: AlarmViewModel) {
    var currentScreen by remember { mutableStateOf("SPLASH") }

    val isRinging by viewModel.isRinging.collectAsStateWithLifecycle()
    val activeAlarm by viewModel.activeAlarm.collectAsStateWithLifecycle()

    val showQuoteDialog by viewModel.showQuoteDialog.collectAsStateWithLifecycle()
    val dismissalQuote by viewModel.dismissalQuote.collectAsStateWithLifecycle()

    // 1. Splash Screen transition timer
    if (currentScreen == "SPLASH") {
        SplashScreen {
            currentScreen = "DASHBOARD"
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            // Main bottom sheet scaffolding container
            MainScaffoldContainer(viewModel = viewModel)

            // Overlap screen if the alarm is currently ringing
            if (isRinging) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .testTag("alarm_fullscreen_trigger")
                ) {
                    AlarmTriggerScreen(viewModel = viewModel)
                }
            }

            // Optional quote dialog after dismissal
            if (showQuoteDialog) {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissQuoteDialog() },
                    icon = { Icon(Icons.Default.EmojiEvents, contentDescription = "Celebration", tint = AccentGreen, modifier = Modifier.size(48.dp)) },
                    title = { Text("Alarm Dismissed!", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground) },
                    text = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "\"$dismissalQuote\"",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                            Text(
                                "You successfully beat the lazy snooze! Keep the streak alive.",
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { viewModel.dismissQuoteDialog() },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Let's Go!")
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.testTag("quote_dismiss_dialog")
                )
            }
        }
    }
}

// ---------------- SPLASH SCREEN ----------------
@Composable
fun SplashScreen(onTimeout: () -> Unit) {
    var startAnimation by remember { mutableStateOf(false) }
    val alphaAnim by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 1500)
    )

    LaunchedEffect(Unit) {
        startAnimation = true
        delay(2000)
        onTimeout()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .testTag("splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(24.dp)
                .graphicsLayer(alpha = alphaAnim)
        ) {
            // New Scalable Vector Logo
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(id = R.drawable.nolazy_logo),
                contentDescription = "Logo",
                modifier = Modifier
                    .size(130.dp)
                    .clip(RoundedCornerShape(32.dp))
            )

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                "NoLazy Alarm",
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                color = Color.White,
                letterSpacing = (-0.5).sp
            )

            Text(
                "Wake Up. No Excuses.",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                modifier = Modifier.padding(top = 8.dp)
            )

            Spacer(modifier = Modifier.height(80.dp))

            // Footer branding
            Text(
                "Developer: Er. Sam",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.5f),
                fontWeight = FontWeight.Medium
            )
            
            Text(
                "Developed By SamGeniX",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.3f),
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

// ---------------- MAIN CONTAINER & NAV TABS ----------------
@Composable
fun MainScaffoldContainer(viewModel: AlarmViewModel) {
    var currentTab by remember { mutableStateOf("HOME") }
    var showCreateDialog by remember { mutableStateOf(false) }

    val editingAlarm by viewModel.editingAlarm.collectAsStateWithLifecycle()

    // Monitor editing alarms from VM to prompt Dialog opening
    LaunchedEffect(editingAlarm) {
        if (editingAlarm != null) {
            showCreateDialog = true
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                windowInsets = WindowInsets.navigationBars
            ) {
                val tabs = listOf(
                    Triple("HOME", Icons.Default.Dashboard, Icons.Outlined.Dashboard),
                    Triple("HISTORY", Icons.Default.History, Icons.Outlined.History),
                    Triple("ACHIEVEMENTS", Icons.Default.EmojiEvents, Icons.Outlined.EmojiEvents),
                    Triple("SETTINGS", Icons.Default.Settings, Icons.Outlined.Settings)
                )

                tabs.forEach { (tabId, filledIcon, outlinedIcon) ->
                    val isSelected = currentTab == tabId
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { currentTab = tabId },
                        icon = {
                            Icon(
                                imageVector = if (isSelected) filledIcon else outlinedIcon,
                                contentDescription = tabId,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        label = {
                            Text(
                                text = tabId.lowercase().replaceFirstChar { it.uppercase() },
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 11.sp
                            )
                        },
                        modifier = Modifier.testTag("nav_tab_$tabId")
                    )
                }
            }
        },
        floatingActionButton = {
            if (currentTab == "HOME") {
                FloatingActionButton(
                    onClick = {
                        viewModel.setEditingAlarm(null) // Safe, means creation
                        showCreateDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .testTag("add_alarm_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Alarm", modifier = Modifier.size(28.dp))
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (currentTab) {
                "HOME" -> HomeScreen(viewModel = viewModel)
                "HISTORY" -> HistoryScreen(viewModel = viewModel)
                "ACHIEVEMENTS" -> AchievementsScreen(viewModel = viewModel)
                "SETTINGS" -> SettingsScreen(viewModel = viewModel)
            }

            // Create or Edit alarm dialog
            if (showCreateDialog) {
                AlarmCreateEditDialog(
                    viewModel = viewModel,
                    alarm = editingAlarm,
                    onDismiss = {
                        showCreateDialog = false
                        viewModel.setEditingAlarm(null)
                    }
                )
            }
        }
    }
}

// ---------------- DASHBOARD: HOME SCREEN ----------------
@Composable
fun HomeScreen(viewModel: AlarmViewModel) {
    val alarms by viewModel.allAlarms.collectAsStateWithLifecycle()
    val streak by viewModel.currentStreak.collectAsStateWithLifecycle()
    val bestStreak by viewModel.bestStreak.collectAsStateWithLifecycle()
    val successRate by viewModel.successRate.collectAsStateWithLifecycle()
    val totalAlarms by viewModel.totalAlarmsCount.collectAsStateWithLifecycle()
    val successfulWakeups by viewModel.successfulWakeupsCount.collectAsStateWithLifecycle()
    val missedAlarms by viewModel.missedAlarmsCount.collectAsStateWithLifecycle()

    // Find the next active alarm object
    val nextActiveAlarm = remember(alarms) {
        val active = alarms.filter { it.isActive }
        if (active.isEmpty()) {
            null
        } else {
            val c = Calendar.getInstance()
            val currentMinutes = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
            
            active.sortedWith(compareBy {
                val alarmMinutes = it.hour * 60 + it.minute
                if (alarmMinutes <= currentMinutes) {
                    alarmMinutes + 24 * 60 // tomorrow
                } else {
                    alarmMinutes
                }
            }).firstOrNull()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("home_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 80.dp)
    ) {
        // Aesthetic Header Section
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "NoLazy Alarm",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "Wake Up. No Excuses.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Streak Badge Pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(SecondaryOrange.copy(alpha = 0.1f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "🔥",
                            fontSize = 14.sp
                        )
                        Text(
                            text = "$streak Days",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = SecondaryOrange
                        )
                    }
                }
            }
        }

        // NEXT SCHEDULED ALARM card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF2563EB), Color(0xFF1D4ED8))
                        )
                    )
                    .padding(20.dp)
            ) {
                Column {
                    Text(
                        "NEXT SCHEDULED ALARM",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.8f),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )

                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (nextActiveAlarm != null) {
                            val displayHour = if (nextActiveAlarm.hour == 0 || nextActiveAlarm.hour == 12) 12 else nextActiveAlarm.hour % 12
                            val amPm = if (nextActiveAlarm.hour < 12) "AM" else "PM"
                            val timeText = String.format("%02d:%02d", displayHour, nextActiveAlarm.minute)

                            Text(
                                timeText,
                                fontSize = 48.sp,
                                fontWeight = FontWeight.Light,
                                color = Color.White,
                                letterSpacing = (-1.5).sp
                            )
                            Text(
                                amPm,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        } else {
                            Text(
                                "--:--",
                                fontSize = 48.sp,
                                fontWeight = FontWeight.Light,
                                color = Color.White.copy(alpha = 0.5f),
                                letterSpacing = (-1.5).sp
                            )
                            Text(
                                "AM",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.5f),
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val firstTag = nextActiveAlarm?.let {
                            it.challengeType.lowercase().replace("_", " ").replaceFirstChar { it.uppercase() } + " Challenge"
                        } ?: "No Active Challenges"

                        val secondTag = nextActiveAlarm?.let {
                            if (it.repeatDays.isEmpty() || it.repeatDays == "Once") "Once" else it.repeatDays.replace(",", ", ")
                        } ?: "Standby"

                        // Custom glassy capsules
                        listOf(firstTag, secondTag).forEach { text ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(Color.White.copy(alpha = 0.2f))
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = 0.15f),
                                        RoundedCornerShape(50.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = text.uppercase(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    letterSpacing = 0.5.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Stats Cards Grid
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. Current Streak Card
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(105.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "CURRENT STREAK",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                letterSpacing = 1.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "🔥 $streak",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    color = SecondaryOrange
                                )
                                Text(
                                    "Days",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "Best: $bestStreak days",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                    }

                    // 2. Success Rate Card
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(105.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "SUCCESS RATE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                letterSpacing = 1.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "📈 $successRate%",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    color = AccentGreen
                                )
                            }
                            // Green Success indicator loading row
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(if (successRate > 0) successRate / 100f else 0.01f)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(AccentGreen)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 3. Successful Wakeups Card
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(95.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "SUCCESSFUL WAKEUPS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                letterSpacing = 1.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "☀️ $successfulWakeups",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    "times",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "Woken Up",
                                fontSize = 10.sp,
                                color = AccentGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // 4. Total/Missed Card
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(95.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "TOTAL WAKEUPS / MISSED",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                letterSpacing = 0.6.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Σ $totalAlarms",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Divider(modifier = Modifier.height(14.dp).width(1.dp), color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                                Text(
                                    "❌ $missedAlarms",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Text(
                                "Missed Alarms",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Header Section
        item {
            Text(
                "UPCOMING ALARMS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                letterSpacing = 1.5.sp,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp)
            )
        }

        if (alarms.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.AlarmOff,
                            contentDescription = "No Alarms",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            "No alarms created yet.",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Tap the '+' FAB below to create your very first wake-up challenge!",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        } else {
            items(alarms, key = { it.id }) { alarm ->
                AlarmItemRow(
                    alarm = alarm,
                    onToggleActive = { active -> viewModel.toggleAlarmActive(alarm, active) },
                    onEdit = { viewModel.setEditingAlarm(alarm) },
                    onDelete = { viewModel.deleteAlarm(alarm) }
                )
            }
        }

        // Developer sign-off signature at bottom of feed
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Developed By SamGeniX".uppercase(),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

// ---------------- INDIVIDUAL ALARM LIST ITEM CARD ----------------
@Composable
fun AlarmItemRow(
    alarm: Alarm,
    onToggleActive: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val displayHour = if (alarm.hour == 0 || alarm.hour == 12) 12 else alarm.hour % 12
    val amPm = if (alarm.hour < 12) "AM" else "PM"
    val timeLabel = String.format("%02d:%02d", displayHour, alarm.minute)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("alarm_item_${alarm.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (alarm.isActive) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
        ),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Time display and toggle switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        timeLabel,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (alarm.isActive) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        amPm,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (alarm.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                    )
                }

                // Power toggle switch
                Switch(
                    checked = alarm.isActive,
                    onCheckedChange = { onToggleActive(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("alarm_switch_${alarm.id}")
                )
            }

            // Row 2: Metadata tags (repeating days and cognitive challenge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Repeat,
                    contentDescription = "Days",
                    modifier = Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    alarm.repeatDays,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                
                Spacer(modifier = Modifier.width(4.dp))
                
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f))
                        .border(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        alarm.challengeType.lowercase().replace("_", " ").replaceFirstChar { it.uppercase() },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                
                if (alarm.difficulty.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.1f))
                            .border(0.5.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            alarm.difficulty,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }

            Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f), thickness = 1.dp)

            // Row 3: Command action buttons (Edit and Delete)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Edit Outlined Button
                OutlinedButton(
                    onClick = { onEdit() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                // Delete Outlined Button (Red alert scheme)
                OutlinedButton(
                    onClick = { onDelete() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.2f)),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// ---------------- CREATE & EDIT MODAL PRESETS ----------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmCreateEditDialog(
    viewModel: AlarmViewModel,
    alarm: Alarm?,
    onDismiss: () -> Unit
) {
    var hour by remember { mutableStateOf(alarm?.hour ?: 7) }
    var minute by remember { mutableStateOf(alarm?.minute ?: 0) }
    var challengeType by remember { mutableStateOf(alarm?.challengeType ?: "RANDOM_PASSWORD") }
    var difficulty by remember { mutableStateOf(alarm?.difficulty ?: "EASY") }
    
    // Day Selection map
    val defaultDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val selectedDays = remember {
        mutableStateMapOf<String, Boolean>().apply {
            defaultDays.forEach { day ->
                val contains = alarm?.repeatDays?.contains(day) ?: false
                put(day, contains)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(text = if (alarm != null) "Edit Wake-up Alarm" else "Create Wake-up Alarm", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Premium Analog Clock Time Setup
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Time Setup", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    CircularTimePicker(
                        selectedHour24 = hour,
                        selectedMinute = minute,
                        onTimeChange = { h, m ->
                            hour = h
                            minute = m
                        }
                    )
                }

                // Repeat Days Custom Picker
                Column {
                    Text("Repeat Operations", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(6.dp))
                    
                    // Quick Preset Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { defaultDays.forEach { selectedDays[it] = true } },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), contentColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Daily", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                defaultDays.forEach {
                                    val isWeekday = it != "Sat" && it != "Sun"
                                    selectedDays[it] = isWeekday
                                }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), contentColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Weekdays", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                defaultDays.forEach {
                                    val isWeekend = it == "Sat" || it == "Sun"
                                    selectedDays[it] = isWeekend
                                }
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), contentColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Weekends", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Individual week picker icons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        defaultDays.forEach { dayName ->
                            val active = selectedDays[dayName] ?: false
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { selectedDays[dayName] = !active }
                                    .testTag("day_button_$dayName"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    dayName.first().toString(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Challenge Selection
                Column {
                    Text("Cognitive Wakeup Challenge", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(4.dp))
                    
                    val challenges = listOf(
                        "RANDOM_PASSWORD" to "Random Password",
                        "REVERSE_PASSWORD" to "Reverse Password",
                        "MATH" to "Math Equations",
                        "MEMORY" to "Flash number sequence",
                        "TYPING" to "Typing Quote"
                    )

                    challenges.forEach { (typeId, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { challengeType = typeId }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = (challengeType == typeId),
                                onClick = { challengeType = typeId }
                            )
                            Text(label, modifier = Modifier.padding(start = 8.dp), fontSize = 14.sp)
                        }
                    }
                }

                // Challenge Difficulty Selector
                Column {
                    Text("Challenge Difficulty", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("EASY", "MEDIUM", "HARD").forEach { diffLevel ->
                            val isSelected = difficulty == diffLevel
                            Button(
                                onClick = { difficulty = diffLevel },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            ) {
                                Text(diffLevel, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val daysList = selectedDays.filter { it.value }.map { it.key }
                    val finalDaysStr = if (daysList.isEmpty()) "Once" else daysList.joinToString(",")
                    
                    viewModel.saveAlarm(
                        hour = hour,
                        minute = minute,
                        repeatDays = finalDaysStr,
                        challengeType = challengeType,
                        difficulty = difficulty
                    )
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Save Alarm")
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss() }) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.testTag("alarm_creation_dialog")
    )
}

// ---------------- DASHBOARD: HISTORY SCREEN ----------------
@Composable
fun HistoryScreen(viewModel: AlarmViewModel) {
    val histories by viewModel.allHistory.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("history_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Alarm History",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Track your cognitive victories over snooze.",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (histories.isNotEmpty()) {
                IconButton(onClick = { viewModel.clearStats() }) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear All", tint = MaterialTheme.colorScheme.error)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (histories.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.HistoryToggleOff, contentDescription = "Empty History", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("No alarm records yet.", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text("When an alarm triggers and you complete a challenge, it logs here.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(histories) { h ->
                    HistoryItemRow(history = h)
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Developed By SamGeniX".uppercase(),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            letterSpacing = 2.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryItemRow(history: AlarmHistory) {
    val dateFormatter = remember { SimpleDateFormat("MMM dd, yyyy  h:mm a", Locale.getDefault()) }
    val elapsedMinutes = remember {
        val ms = history.dismissedAt - history.triggeredAt
        val seconds = ms / 1000
        val mins = seconds / 60
        val secs = seconds % 60
        String.format("%d min %02d sec", mins, secs)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (history.success) AccentGreen.copy(alpha = 0.15f) else MaterialTheme.colorScheme.error.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (history.success) Icons.Default.Check else Icons.Default.Close,
                        contentDescription = "Status",
                        tint = if (history.success) AccentGreen else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
                
                Column {
                    Text(
                        dateFormatter.format(Date(history.triggeredAt)),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        if (history.success) "Time taken: $elapsedMinutes" else "Missed alarm completely",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (history.success) AccentGreen.copy(alpha = 0.2f) else MaterialTheme.colorScheme.error.copy(alpha = 0.2f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (history.success) "SUCCESS" else "MISSED",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = if (history.success) AccentGreen else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

// ---------------- DASHBOARD: ACHIEVEMENTS SCREEN ----------------
@Composable
fun AchievementsScreen(viewModel: AlarmViewModel) {
    val histories by viewModel.allHistory.collectAsStateWithLifecycle()
    val bestStreak by viewModel.bestStreak.collectAsStateWithLifecycle()

    val totalWins = remember(histories) { histories.count { it.success } }

    val badges = listOf(
        BadgeDef(
            name = "Early Bird",
            desc = "Successfully wake up and silence your first challenge alarm.",
            requirement = "1 alarm success",
            isLocked = totalWins < 1,
            icon = Icons.Default.WbSunny,
            color = Color(0xFFFCD34D) // Sun gold
        ),
        BadgeDef(
            name = "Morning Warrior",
            desc = "Dismiss alarms successfully 5 times.",
            requirement = "5 alarm successes",
            isLocked = totalWins < 5,
            icon = Icons.Default.Shield,
            color = Color(0xFFA5F3FC) // Sky cyan
        ),
        BadgeDef(
            name = "7-Day Streak",
            desc = "Show immense discipline with a 7-day consecution streak.",
            requirement = "7 consecutive days count",
            isLocked = bestStreak < 7,
            icon = Icons.Default.CalendarMonth,
            color = Color(0xFFFBCFE8) // Pink
        ),
        BadgeDef(
            name = "30-Day Streak",
            desc = "Rule the month with flawless consecutive 30-day wakeup records.",
            requirement = "30 consecutive days count",
            isLocked = bestStreak < 30,
            icon = Icons.Default.WorkspacePremium,
            color = Color(0xFFFED7AA) // Orange gold
        ),
        BadgeDef(
            name = "No Snooze Master",
            desc = "Demonstrate outstanding speed by clearing an alarm challenge in under 12 seconds.",
            requirement = "Complete within 12 seconds",
            isLocked = !histories.any { it.success && (it.dismissedAt - it.triggeredAt) < 12000 },
            icon = Icons.Default.FlashOn,
            color = Color(0xFFBBF7D0) // Bright light green
        ),
        BadgeDef(
            name = "Consistency King",
            desc = "Maintain an active streak to complete at least 15 wakeups overall.",
            requirement = "15 total successes",
            isLocked = totalWins < 15,
            icon = Icons.Default.Star,
            color = Color(0xFFDDD6FE) // Lavender
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("achievements_screen")
    ) {
        Column {
            Text(
                text = "My Badges",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Unlock prestigious titles by waking up with discipline.",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(badges) { b ->
                BadgeRow(badge = b)
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Developed By SamGeniX".uppercase(),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        letterSpacing = 2.sp
                    )
                }
            }
        }
    }
}

data class BadgeDef(
    val name: String,
    val desc: String,
    val requirement: String,
    val isLocked: Boolean,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val color: Color
)

@Composable
fun BadgeRow(badge: BadgeDef) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (badge.isLocked) MaterialTheme.colorScheme.surface.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Badge avatar
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(if (badge.isLocked) Color.Gray.copy(alpha = 0.15f) else badge.color.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = badge.icon,
                    contentDescription = badge.name,
                    tint = if (badge.isLocked) Color.Gray else badge.color,
                    modifier = Modifier.size(28.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        badge.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (badge.isLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (badge.isLocked) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = "Locked",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = "Unlocked",
                            tint = AccentGreen,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    badge.desc,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    "Target: ${badge.requirement}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (badge.isLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

// ---------------- DASHBOARD: SETTINGS SCREEN ----------------
@Composable
fun SettingsScreen(viewModel: AlarmViewModel) {
    val darkThemeState by viewModel.isDarkMode.collectAsStateWithLifecycle()
    val snoozeMinutes by viewModel.snoozeDuration.collectAsStateWithLifecycle()
    val defaultDifficulty by viewModel.defaultDifficulty.collectAsStateWithLifecycle()
    val vibrationEnabled by viewModel.vibrationEnabled.collectAsStateWithLifecycle()

    var activeTestChallengeType by remember { mutableStateOf("RANDOM_PASSWORD") }
    var activeTestDifficulty by remember { mutableStateOf("EASY") }
    var isTestingQueued by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(id = R.drawable.nolazy_logo),
                contentDescription = "Preferences Branded Logo",
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            )

            Column {
                Text(
                    text = "Preferences",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Tailor NoLazy Alarm behavior to your needs.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Card 1: Display Mode
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Appearance", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (darkThemeState) Icons.Default.DarkMode else Icons.Default.LightMode,
                            contentDescription = "Theme",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Dark Display Theme", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Switch(
                        checked = darkThemeState,
                        onCheckedChange = { viewModel.setDarkMode(it) }
                    )
                }
            }
        }

        // Card 2: Configuration
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Alarm Customizations", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                
                // Snooze duration slider / stepper
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Snooze Interval", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("$snoozeMinutes Minutes", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = snoozeMinutes.toFloat(),
                        onValueChange = { viewModel.setSnoozeDuration(it.toInt()) },
                        valueRange = 1f..30f,
                        steps = 29
                    )
                }

                Divider(color = MaterialTheme.colorScheme.surfaceVariant)

                // Vibration Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (vibrationEnabled) Icons.Default.Vibration else Icons.Default.PhoneAndroid,
                            contentDescription = "Vibrations",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Continuous Vibration", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Switch(
                        checked = vibrationEnabled,
                        onCheckedChange = { viewModel.setVibrationEnabled(it) }
                    )
                }

                Divider(color = MaterialTheme.colorScheme.surfaceVariant)

                // Default Challenge Difficulty Selection
                Column {
                    Text("Fallback Difficulty Level", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("EASY", "MEDIUM", "HARD").forEach { level ->
                            val active = defaultDifficulty == level
                            Button(
                                onClick = { viewModel.setDefaultDifficulty(level) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            ) {
                                Text(level, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Card 3: Real Instant Alarm Testing Tool
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Alarm Testing Sandbox", fontWeight = FontWeight.Black, fontSize = 15.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    "Test any challenge immediately. Tap the trigger button below, turn off your screens if you wish, and in 5 seconds NoLazy Alarm will ring!",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )

                // Challenge selector for testing
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Select Quiz:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.width(90.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("RANDOM_PASSWORD", "REVERSE_PASSWORD", "MATH", "MEMORY", "TYPING").forEach { t ->
                                val active = activeTestChallengeType == t
                                AssistChip(
                                    onClick = { activeTestChallengeType = t },
                                    label = { Text(t.replace("_", " "), fontSize = 10.sp) },
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        labelColor = if (active) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Difficulty: ", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.width(90.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("EASY", "MEDIUM", "HARD").forEach { d ->
                            val active = activeTestDifficulty == d
                            AssistChip(
                                onClick = { activeTestDifficulty = d },
                                label = { Text(d, fontSize = 10.sp) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    labelColor = if (active) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        viewModel.testAlarmNow(activeTestChallengeType, activeTestDifficulty)
                        isTestingQueued = true
                    },
                    modifier = Modifier.fillMaxWidth().testTag("trigger_test_alarm_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = SecondaryOrange)
                ) {
                    Icon(Icons.Default.FlashOn, contentDescription = "Test")
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isTestingQueued) "Ringing in 5s! Turn screen off..." else "Trigger Test Alarm (5s Delay)", fontWeight = FontWeight.Bold)
                }
                
                if (isTestingQueued) {
                    LaunchedEffect(Unit) {
                        delay(6000)
                        isTestingQueued = false
                    }
                }
            }
        }

        // Card 4: Dev Panel Footer / Branded About Page Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(id = R.drawable.nolazy_logo),
                    contentDescription = "About Logo",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                )
                
                Spacer(modifier = Modifier.height(12.dp))
                
                Text(
                    text = "NoLazy Alarm",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Wake Up. No Excuses.",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = "Version 1.0 (Play Store Premium)",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
                
                Spacer(modifier = Modifier.height(16.dp))
                
                Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                
                Spacer(modifier = Modifier.height(12.dp))
                
                Text(
                    text = "Developer: Er. Sam",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Developed By SamGeniX",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 2.dp)
                )
                
                Spacer(modifier = Modifier.height(12.dp))
                
                TextButton(onClick = { viewModel.clearStats() }) {
                    Text("Clear App Statistics & Reset Streak Data", color = MaterialTheme.colorScheme.error, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        
        Spacer(modifier = Modifier.height(80.dp))
    }
}

// ---------------- ALARM TRIGGER SCREEN (WAKING CHALLENGE) ----------------
@Composable
fun AlarmTriggerScreen(viewModel: AlarmViewModel) {
    val displayVal by viewModel.challengeDisplay.collectAsStateWithLifecycle()
    val userInput by viewModel.challengeInput.collectAsStateWithLifecycle()
    val errorStr by viewModel.errorMessage.collectAsStateWithLifecycle()
    val currentType by viewModel.challengeType.collectAsStateWithLifecycle()
    val currentDiff by viewModel.difficulty.collectAsStateWithLifecycle()

    // Memory states
    val isMemoryVisible by viewModel.isMemoryVisible.collectAsStateWithLifecycle()
    val countdown by viewModel.memoryCountdown.collectAsStateWithLifecycle()

    // Real-time ticking Clock with auto-updating seconds counts
    var currentTimeString by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            val cal = java.util.Calendar.getInstance()
            val hourFormat = if (cal.get(java.util.Calendar.HOUR_OF_DAY) % 12 == 0) 12 else cal.get(java.util.Calendar.HOUR_OF_DAY) % 12
            val minFormat = cal.get(java.util.Calendar.MINUTE)
            val secFormat = cal.get(java.util.Calendar.SECOND)
            val amPmFormat = if (cal.get(java.util.Calendar.HOUR_OF_DAY) < 12) "AM" else "PM"
            currentTimeString = String.format("%02d:%02d:%02d %s", hourFormat, minFormat, secFormat, amPmFormat)
            delay(1000)
        }
    }

    // Custom Motivational Quotes
    val quoteState by viewModel.dismissalQuote.collectAsStateWithLifecycle()
    val displayQuote = if (quoteState.isNotEmpty()) quoteState else "Discipline beats motivation. Wake up with purpose!"

    // Disable system back interactions
    BackHandler(enabled = true) {
        // Do absolutely nothing to enforce solving!
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A), // Premium Dark Space Grey
                        Color(0xFF1E293B)  // Premium Slate Carbon
                    )
                )
            )
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Upper Segment: Waking headers & Real-Time ticking seconds clock
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Default.NotificationImportant,
                    contentDescription = "Alert",
                    tint = SecondaryOrange,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    "CHALLENGE IS ACTIVE",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    color = SecondaryOrange,
                    letterSpacing = 1.5.sp
                )
            }

            // Real-time ticking Clock with seconds counts
            Text(
                text = currentTimeString,
                fontSize = 38.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                letterSpacing = 0.5.sp
            )

            // Glassmorphic Motivational Quote container
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.04f)),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.08f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "“",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = SecondaryOrange,
                        modifier = Modifier.align(Alignment.Top)
                    )
                    Text(
                        text = displayQuote,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.85f),
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Middle Segment: Active Challenge Game Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.07f)),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Challenge Badge Header
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Psychology,
                            contentDescription = "Brain",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            (currentType.replace("_", " ") + " - " + currentDiff).uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 1.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Displaying the dynamic challenge prompt
                when (currentType) {
                    "RANDOM_PASSWORD" -> {
                        Text(
                            text = displayVal,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 2.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Type the exact security code above.",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                    "REVERSE_PASSWORD" -> {
                        Text(
                            text = displayVal,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 2.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Type the code above in REVERSE order.",
                            fontSize = 12.sp,
                            color = SecondaryOrange,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    "MATH" -> {
                        Text(
                            text = displayVal,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Solve the math calculation correctly.",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                    "MEMORY" -> {
                        if (isMemoryVisible) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = displayVal,
                                    fontSize = 40.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White,
                                    letterSpacing = 2.sp
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.HourglassEmpty, contentDescription = "Timer", tint = SecondaryOrange, modifier = Modifier.size(16.dp))
                                    Text(
                                        "Memorize this code: $countdown...",
                                        fontSize = 13.sp,
                                        color = SecondaryOrange,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.VisibilityOff,
                                    contentDescription = "Hidden",
                                    tint = Color.White.copy(alpha = 0.5f),
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    "Enter the number you just saw.",
                                    fontSize = 14.sp,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    "TYPING" -> {
                        Text(
                            text = displayVal,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            lineHeight = 24.sp,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Type the motivation sentence exactly as shown.",
                            fontSize = 11.sp,
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Answer entry textfield
                OutlinedTextField(
                    value = userInput,
                    onValueChange = { viewModel.updateChallengeInput(it) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("challenge_answer_input"),
                    placeholder = { Text("Enter response...", color = Color.White.copy(alpha = 0.4f)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp)
                )

                if (errorStr.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Error, contentDescription = "Error", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Text(
                            text = errorStr,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Bottom Segment: Interaction Submit button & fallback resets
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { viewModel.submitChallengeAnswer() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("submit_challenge_button"),
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("SUBMIT AND WAKE UP", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Regenerate Question button
                Button(
                    onClick = { viewModel.generateChallenge() },
                    modifier = Modifier.weight(1.5f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Regenerate", tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Prompt", color = Color.White, fontSize = 12.sp)
                }

                // Emergency override
                Button(
                    onClick = { viewModel.dismissRingingAlarmOffline() },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Emergency", color = Color.White, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            
            Text(
                "Developed By SamGeniX",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.3f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ---------------- CIRCULAR MD3 ANALOG CLOCK PICKER ----------------
@Composable
fun CircularTimePicker(
    selectedHour24: Int,
    selectedMinute: Int,
    onTimeChange: (Int, Int) -> Unit
) {
    var isHourMode by remember { mutableStateOf(true) }
    
    // Parse hour12 and PM status
    val hour12 = if (selectedHour24 % 12 == 0) 12 else selectedHour24 % 12
    val isPm = selectedHour24 >= 12
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Mode Header Selector
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        ) {
            // Hour Card
            Card(
                onClick = { isHourMode = true },
                colors = CardDefaults.cardColors(
                    containerColor = if (isHourMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                ),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (isHourMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                )
            ) {
                Text(
                    text = String.format("%02d", hour12),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isHourMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }

            Text(
                ":",
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp)
            )

            // Minute Card
            Card(
                onClick = { isHourMode = false },
                colors = CardDefaults.cardColors(
                    containerColor = if (!isHourMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                ),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (!isHourMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                )
            ) {
                Text(
                    text = String.format("%02d", selectedMinute),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (!isHourMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }

            Spacer(modifier = Modifier.width(20.dp))

            // AM/PM selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("AM", "PM").forEach { label ->
                    val active = (label == "AM" && !isPm) || (label == "PM" && isPm)
                    Card(
                        onClick = {
                            val targetPm = (label == "PM")
                            if (targetPm != isPm) {
                                val currentHour12 = hour12
                                val newHour24 = if (targetPm) {
                                    if (currentHour12 == 12) 12 else currentHour12 + 12
                                } else {
                                    if (currentHour12 == 12) 0 else currentHour12
                                }
                                onTimeChange(newHour24, selectedMinute)
                            }
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        ),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Circular Dial Canvas Wrapper
        val density = LocalDensity.current
        val primaryColor = MaterialTheme.colorScheme.primary
        val outlineColor = MaterialTheme.colorScheme.outline
        val onSurfaceColor = MaterialTheme.colorScheme.onSurface
        val onSurfaceVariantColor = MaterialTheme.colorScheme.onSurfaceVariant
        
        val paintTextNormal = remember {
            android.graphics.Paint().apply {
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = android.graphics.Typeface.DEFAULT
                color = android.graphics.Color.parseColor("#94A3B8") // slate-400
            }
        }
        val paintTextSelected = remember {
            android.graphics.Paint().apply {
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                color = android.graphics.Color.WHITE
            }
        }

        Box(
            modifier = Modifier
                .size(230.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), CircleShape)
                .pointerInput(isHourMode, isPm, hour12, selectedMinute) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        handleClockTouch(
                            position = down.position,
                            size = this.size,
                            isHourMode = isHourMode,
                            isPm = isPm,
                            currentHour12 = hour12,
                            currentMin = selectedMinute,
                            onTimeChange = onTimeChange,
                            onSwitchMode = { isHourMode = false }
                        )
                        while (true) {
                            val event = awaitPointerEvent()
                            val anyPressed = event.changes.any { it.pressed }
                            if (!anyPressed) break
                            val pos = event.changes.firstOrNull { it.pressed }?.position
                            if (pos != null) {
                                handleClockTouch(
                                    position = pos,
                                    size = this.size,
                                    isHourMode = isHourMode,
                                    isPm = isPm,
                                    currentHour12 = hour12,
                                    currentMin = selectedMinute,
                                    onTimeChange = onTimeChange,
                                    onSwitchMode = {}
                                )
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val dialR = size.width / 2f
                val cardR = dialR - 32.dp.toPx() // Numeral layout radius

                paintTextNormal.textSize = 14.sp.toPx()
                paintTextSelected.textSize = 14.sp.toPx()

                // Calculate selector hand angle
                val angleDeg = if (isHourMode) {
                    (hour12 * 30 - 90).toDouble()
                } else {
                    (selectedMinute * 6 - 90).toDouble()
                }
                val angleRad = Math.toRadians(angleDeg)
                val targetX = cx + cardR * cos(angleRad).toFloat()
                val targetY = cy + cardR * sin(angleRad).toFloat()

                // 1. Draw Selector Hand
                // Pivot center point
                drawCircle(
                    color = primaryColor,
                    radius = 6.dp.toPx(),
                    center = Offset(cx, cy)
                )
                // Hand line
                drawLine(
                    color = primaryColor,
                    start = Offset(cx, cy),
                    end = Offset(targetX, targetY),
                    strokeWidth = 3.dp.toPx()
                )
                // Selection indicator circular background
                drawCircle(
                    color = primaryColor,
                    radius = 20.dp.toPx(),
                    center = Offset(targetX, targetY)
                )

                // 2. Draw Numerals
                if (isHourMode) {
                    for (h in 1..12) {
                        val hAngleDeg = h * 30 - 90
                        val hAngleRad = Math.toRadians(hAngleDeg.toDouble())
                        val numX = cx + cardR * cos(hAngleRad).toFloat()
                        val numY = cy + cardR * sin(hAngleRad).toFloat()

                        val isSel = (h == hour12)
                        // Adjust Y offset of baseline text to center it perfectly
                        val textY = numY - ((paintTextNormal.descent() + paintTextNormal.ascent()) / 2)

                        drawContext.canvas.nativeCanvas.drawText(
                            h.toString(),
                            numX,
                            textY,
                            if (isSel) paintTextSelected else paintTextNormal
                        )
                    }
                } else {
                    for (m in 0..55 step 5) {
                        val mAngleDeg = m * 6 - 90
                        val mAngleRad = Math.toRadians(mAngleDeg.toDouble())
                        val numX = cx + cardR * cos(mAngleRad).toFloat()
                        val numY = cy + cardR * sin(mAngleRad).toFloat()

                        val isSel = (m == (selectedMinute / 5) * 5)
                        val textY = numY - ((paintTextNormal.descent() + paintTextNormal.ascent()) / 2)

                        drawContext.canvas.nativeCanvas.drawText(
                            String.format("%02d", m),
                            numX,
                            textY,
                            if (isSel) paintTextSelected else paintTextNormal
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Quick Alarm Presets Grid
        Text(
            "QUICK TIME PRESETS",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
        ) {
            listOf(
                listOf(Triple(5, 0, "AM"), Triple(6, 0, "AM"), Triple(6, 30, "AM")),
                listOf(Triple(7, 0, "AM"), Triple(8, 0, "AM"), Triple(9, 0, "AM"))
            ).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowPresets.forEach { (h12, m, ap) ->
                        val isTargetPm = (ap == "PM")
                        val h24 = if (isTargetPm) {
                            if (h12 == 12) 12 else h12 + 12
                        } else {
                            if (h12 == 12) 0 else h12
                        }
                        
                        OutlinedButton(
                            onClick = {
                                onTimeChange(h24, m)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                                contentColor = MaterialTheme.colorScheme.primary
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            contentPadding = PaddingValues(vertical = 10.dp)
                        ) {
                            Text(
                                text = String.format("%d:%02d %s", h12, m, ap),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun handleClockTouch(
    position: Offset,
    size: IntSize,
    isHourMode: Boolean,
    isPm: Boolean,
    currentHour12: Int,
    currentMin: Int,
    onTimeChange: (Int, Int) -> Unit,
    onSwitchMode: () -> Unit
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val dx = position.x - cx
    val dy = position.y - cy
    
    var angleDeg = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())) + 90.0
    if (angleDeg < 0) angleDeg += 360.0

    if (isHourMode) {
        val calculatedHour12 = ((angleDeg + 15) / 30).toInt().let { if (it == 0) 12 else it }
        val newHour24 = if (isPm) {
            if (calculatedHour12 == 12) 12 else calculatedHour12 + 12
        } else {
            if (calculatedHour12 == 12) 0 else calculatedHour12
        }
        onTimeChange(newHour24, currentMin)
        onSwitchMode()
    } else {
        val calculatedMin = ((angleDeg + 3) / 6).toInt() % 60
        onTimeChange(if (isPm) (if (currentHour12 == 12) 12 else currentHour12 + 12) else (if (currentHour12 == 12) 0 else currentHour12), calculatedMin)
    }
}

