package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.ui.screens.LoomChatApp
import com.example.ui.state.ChatViewModel
import com.example.ui.theme.LoomChatTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val viewModel: ChatViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            LoomChatTheme(
                themeMode = settings.themeMode,
                fontScale = settings.fontScale.multiplier
            ) {
                LoomChatApp(viewModel = viewModel)
            }
        }
    }
}
