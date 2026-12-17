package com.example.callvault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.callvault.domain.model.AppSettings
import com.example.callvault.ui.AppNav
import com.example.callvault.ui.theme.CallVaultTheme

class MainActivity : ComponentActivity() {
    private val container get() = (application as CallVaultApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(AppSettings())
            CallVaultTheme(settings.themeMode, settings.dynamicColor) { AppNav() }
        }
    }

    override fun onResume() {
        super.onResume()
        container.callTracker.start()   // no-op until READ_PHONE_STATE is granted
    }
}
