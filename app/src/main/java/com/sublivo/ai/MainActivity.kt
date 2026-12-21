package com.sublivo.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.sublivo.ai.ui.navigation.SublivoApp
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val initialRoute = intent?.getStringExtra("open_route")
        enableEdgeToEdge()
        setContent {
            SublivoApp(initialRoute = initialRoute)
        }
    }
}
