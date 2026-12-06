package com.piyushdoorwar.ahaarly

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.piyushdoorwar.ahaarly.ui.health.HealthViewModel
import com.piyushdoorwar.ahaarly.ui.home.HomeScreen
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme
import com.piyushdoorwar.ahaarly.ui.update.UpdateViewModel

class MainActivity : ComponentActivity() {
    private val updates: UpdateViewModel by viewModels()
    private val health: HealthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AhaarlyTheme {
                HomeScreen(updates = updates, health = health, openIntent = ::startActivity)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updates.onResume()
        health.refresh()
    }
}
