package com.piyushdoorwar.ahaarly

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.DefaultNavTransitions
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.piyushdoorwar.ahaarly.ui.day.DayScreen
import com.piyushdoorwar.ahaarly.ui.day.DayViewModel
import com.piyushdoorwar.ahaarly.ui.day.FoodLogScreen
import com.piyushdoorwar.ahaarly.ui.foods.FoodEditorChatScreen
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodsScreen
import com.piyushdoorwar.ahaarly.ui.foods.MyFoodsViewModel
import com.piyushdoorwar.ahaarly.ui.privacy.PrivacyActivity
import com.piyushdoorwar.ahaarly.ui.settings.ProfileScreen
import com.piyushdoorwar.ahaarly.ui.settings.AiSetupScreen
import com.piyushdoorwar.ahaarly.ui.settings.SettingsScreen
import com.piyushdoorwar.ahaarly.ui.settings.SettingsViewModel
import com.piyushdoorwar.ahaarly.ui.settings.UsageScreen
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val updates: UpdateViewModel by viewModels()
    private val day: DayViewModel by viewModels()
    private val settings: SettingsViewModel by viewModels()
    private val foods: MyFoodsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    day.refreshDate(active = true)
                    delay(1000L * (60 - java.time.ZonedDateTime.now().second))
                }
            }
        }
        setContent {
            AhaarlyTheme {
                val nav = rememberNavController()
                NavHost(
                    nav,
                    startDestination = "day",
                    predictivePopEnterTransition = { edge ->
                        if (initialState.destination.route in settingsBackRoutes) EnterTransition.None
                        else DefaultNavTransitions.predictivePopEnterTransition(this, edge)
                    },
                    predictivePopExitTransition = { edge ->
                        if (initialState.destination.route in settingsBackRoutes) {
                            slideOutHorizontally(tween(200, easing = LinearEasing)) { -it }
                        } else DefaultNavTransitions.predictivePopExitTransition(this, edge)
                    },
                ) {
                    composable("day") {
                        val preferences by settings.settings.collectAsStateWithLifecycle()
                        val key by settings.key.collectAsStateWithLifecycle()
                        DayScreen(
                            day, updates,
                            openSettings = { nav.navigate("settings") },
                            openProfile = { nav.navigate("profile") },
                            openAiSetup = { nav.navigate("ai_setup") },
                            openFoods = { nav.navigate("my_foods") },
                            openFoodLog = { nav.navigate("food_log") },
                            openIntent = ::startActivity,
                            retentionDays = preferences?.photoDays ?: 30,
                            needsApiKey = !key.busy && key.ending == null,
                            profileName = preferences?.profileName.orEmpty(),
                            profilePhoto = preferences?.profilePhoto?.let(settings::profilePhoto),
                        )
                    }
                    composable("food_log") { FoodLogScreen(day) { nav.popBackStack() } }
                    composable("my_foods") {
                        MyFoodsScreen(foods, { nav.popBackStack() }) { ref ->
                            foods.start(ref)
                            nav.navigate("food_editor_chat")
                        }
                    }
                    composable("food_editor_chat") {
                        FoodEditorChatScreen(foods, { nav.popBackStack() }, { nav.navigate("ai_setup") })
                    }
                    composable("settings") {
                        SettingsScreen(
                            settings, updates,
                            onBack = { nav.popBackStack() },
                            onAiSetup = { nav.navigate("ai_setup") },
                            onPrivacy = { startActivity(Intent(this@MainActivity, PrivacyActivity::class.java)) },
                            onUsage = { nav.navigate("usage") },
                            openIntent = ::startActivity,
                        )
                    }
                    composable("ai_setup") {
                        AiSetupScreen(settings) { nav.popBackStack() }
                    }
                    composable("usage") { UsageScreen(settings) { nav.popBackStack() } }
                    composable("profile") { ProfileScreen(settings) { nav.popBackStack() } }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updates.onResume()
        settings.refreshPermissions()
    }

    override fun onPause() {
        day.refreshDate(active = false)
        super.onPause()
    }
}

private val settingsBackRoutes = setOf("settings", "ai_setup")
