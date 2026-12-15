package com.bluey.companion

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bluey.companion.ui.BlueyCompanionScreen
import com.bluey.companion.ui.theme.BlueyTheme
import com.bluey.companion.viewmodel.CompanionViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            BlueyTheme {
                val viewModel: CompanionViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                BlueyCompanionScreen(viewModel = viewModel, uiState = uiState)
            }
        }
    }
}