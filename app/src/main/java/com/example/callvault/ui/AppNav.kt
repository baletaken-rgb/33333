package com.example.callvault.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.callvault.CallVaultApp
import com.example.callvault.R
import com.example.callvault.domain.model.SessionPhase
import com.example.callvault.ui.screens.LiveScreen
import com.example.callvault.ui.screens.RecordingsScreen
import com.example.callvault.ui.screens.SettingsScreen
import com.example.callvault.ui.theme.LocalSemanticColors

private enum class Dest(val route: String, @StringRes val label: Int, val icon: ImageVector) {
    Recordings("recordings", R.string.nav_recordings, Icons.Default.GraphicEq),
    Live("live", R.string.nav_live, Icons.Default.Mic),
    Settings("settings", R.string.nav_settings, Icons.Default.Settings),
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    val container = (LocalContext.current.applicationContext as CallVaultApp).container
    val session by container.sessionHolder.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Dest.entries.forEach { d ->
                    NavigationBarItem(
                        selected = current == d.route,
                        onClick = { nav.navigate(d.route) { popUpTo(Dest.Recordings.route); launchSingleTop = true } },
                        icon = {
                            if (d == Dest.Live && session.phase != SessionPhase.IDLE)
                                BadgedBox({ Badge(containerColor = LocalSemanticColors.current.recording) }) { androidx.compose.material3.Icon(d.icon, null) }
                            else androidx.compose.material3.Icon(d.icon, null)
                        },
                        label = { Text(stringResource(d.label)) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, Dest.Recordings.route, Modifier.padding(padding)) {
            composable(Dest.Recordings.route) { RecordingsScreen(onGoLive = { nav.navigate(Dest.Live.route) { launchSingleTop = true } }) }
            composable(Dest.Live.route) { LiveScreen() }
            composable(Dest.Settings.route) { SettingsScreen() }
        }
    }
}
