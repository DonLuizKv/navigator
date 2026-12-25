package com.luizk.navigator

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.luizk.navigator.data.ThemeMode
import com.luizk.navigator.ui.browser.BrowserScreen
import com.luizk.navigator.ui.browser.BrowserViewModel
import com.luizk.navigator.ui.home.HomeScreen
import com.luizk.navigator.ui.home.HomeViewModel
import com.luizk.navigator.ui.insights.InsightsScreen
import com.luizk.navigator.ui.insights.InsightsViewModel
import com.luizk.navigator.ui.permissions.PermissionsScreen
import com.luizk.navigator.ui.results.ResultsScreen
import com.luizk.navigator.ui.results.ResultsViewModel
import com.luizk.navigator.ui.settings.SettingsScreen
import com.luizk.navigator.ui.settings.SettingsViewModel
import com.luizk.navigator.ui.theme.NavigatorTheme
import com.luizk.navigator.ui.trash.TrashScreen
import com.luizk.navigator.ui.trash.TrashViewModel
import com.luizk.navigator.ui.theme.isNocheActive
import com.luizk.navigator.update.UpdateState
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object PermissionsRoute
@Serializable data object ResultsRoute
@Serializable data object SettingsRoute
@Serializable data class BrowserRoute(val path: String? = null)
@Serializable data object TrashRoute
@Serializable data object InsightsRoute

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = this.container

        // Una consulta de actualizaciones por proceso; no bloquea ni molesta si falla.
        if (container.updates.state.value == UpdateState.Idle) container.updates.check()

        setContent {
            val mode by container.settings.themeMode.collectAsStateWithLifecycle(ThemeMode.SISTEMA)
            val noche = isNocheActive(mode)

            LaunchedEffect(noche) {
                val style = if (noche) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            NavigatorTheme(noche = noche) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    NavigatorNavHost(container)
                }
            }
        }
    }
}

@Composable
private fun NavigatorNavHost(container: AppContainer) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                viewModel = viewModel { HomeViewModel(container) },
                onOpenResults = { nav.navigate(ResultsRoute) { launchSingleTop = true } },
                onOpenPermissions = { nav.navigate(PermissionsRoute) { launchSingleTop = true } },
                onOpenSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
                onOpenBrowser = { nav.navigate(BrowserRoute()) },
                onOpenTrash = { nav.navigate(TrashRoute) { launchSingleTop = true } },
                onOpenInsights = { nav.navigate(InsightsRoute) { launchSingleTop = true } },
            )
        }
        composable<InsightsRoute> {
            InsightsScreen(
                viewModel = viewModel { InsightsViewModel(container) },
                onBack = { nav.popBackStack() },
                onOpenFolder = { path -> nav.navigate(BrowserRoute(path)) },
                onOpenPermissions = { nav.navigate(PermissionsRoute) { launchSingleTop = true } },
            )
        }
        composable<TrashRoute> {
            TrashScreen(
                viewModel = viewModel { TrashViewModel(container) },
                onBack = { nav.popBackStack() },
            )
        }
        composable<BrowserRoute> { entry ->
            val route = entry.toRoute<BrowserRoute>()
            BrowserScreen(
                viewModel = viewModel { BrowserViewModel(container, route.path) },
                onBack = { nav.popBackStack() },
            )
        }
        composable<PermissionsRoute> {
            PermissionsScreen(onBack = { nav.popBackStack() })
        }
        composable<ResultsRoute> {
            ResultsScreen(
                viewModel = viewModel { ResultsViewModel(container) },
                onBack = { nav.popBackStack() },
                onOpenInBrowser = { path -> nav.navigate(BrowserRoute(path)) },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(
                viewModel = viewModel { SettingsViewModel(container) },
                onBack = { nav.popBackStack() },
            )
        }
    }
}
