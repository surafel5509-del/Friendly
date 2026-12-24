package app.friendly

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.friendly.ui.activity.ActivityScreen
import app.friendly.ui.connect.ConnectScreen
import app.friendly.ui.devices.DevicesScreen
import app.friendly.ui.home.HomeScreen
import app.friendly.ui.onboarding.OnboardingScreen
import app.friendly.ui.settings.SettingsScreen

@Composable
fun FriendlyApp(viewModel: AppViewModel) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    if (!preferences.onboardingComplete) {
        OnboardingScreen(onComplete = viewModel::completeOnboarding)
        return
    }
    val navController = rememberNavController()
    val backEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backEntry?.destination?.route
    Scaffold(bottomBar = {
        app.friendly.ui.navigation.FriendlyBottomBar(currentRoute) { route ->
            navController.navigate(route) {
                popUpTo("home") { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = androidx.compose.ui.Modifier.padding(padding)
        ) {
            composable("home") { HomeScreen(onNavigate = { route -> navController.navigate(route) }) }
            composable("connect") { ConnectScreen() }
            composable("devices") { DevicesScreen() }
            composable("activity") { ActivityScreen() }
            composable("settings") { SettingsScreen(onNavigate = { route -> navController.navigate(route) }) }
        }
    }
}
