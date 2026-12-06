package com.piyushdoorwar.thali

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.piyushdoorwar.thali.ui.home.HomeScreen
import com.piyushdoorwar.thali.ui.theme.ThaliTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ThaliTheme {
                HomeScreen()
            }
        }
    }
}
