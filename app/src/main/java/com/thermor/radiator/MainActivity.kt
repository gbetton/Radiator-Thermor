package com.thermor.radiator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.thermor.radiator.feature.login.LoginRoute
import com.thermor.radiator.ui.theme.EmbersBackground
import com.thermor.radiator.ui.theme.RadiatorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the system bars keep light icons even in the system light theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
        )
        setContent {
            RadiatorTheme {
                EmbersBackground(modifier = Modifier.fillMaxSize()) {
                    // Transparent so the embers background shows behind every screen.
                    Scaffold(containerColor = Color.Transparent) { innerPadding ->
                        LoginRoute(modifier = Modifier.padding(innerPadding))
                    }
                }
            }
        }
    }
}
