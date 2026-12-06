package com.piyushdoorwar.ahaarly

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.piyushdoorwar.ahaarly.ui.home.HomeScreen
import com.piyushdoorwar.ahaarly.ui.theme.AhaarlyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AhaarlyTheme {
                HomeScreen()
            }
        }
    }
}
