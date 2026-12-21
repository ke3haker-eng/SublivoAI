package com.sublivo.ai.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sublivo.ai.data.model.AppLanguage
import com.sublivo.ai.ui.components.MascotCoachOverlay
import com.sublivo.ai.ui.screens.HomeScreen
import com.sublivo.ai.ui.screens.LanguagePacksScreen
import com.sublivo.ai.ui.screens.LiveSubtitlesScreen
import com.sublivo.ai.ui.screens.SettingsScreen
import com.sublivo.ai.ui.screens.VideoPlayerScreen
import com.sublivo.ai.ui.theme.SublivoTheme
import com.sublivo.ai.viewmodel.SettingsViewModel

sealed class SublivoRoute(val route: String, val labelAr: String, val labelEn: String, val icon: ImageVector) {
    data object Home : SublivoRoute("home", "الرئيسية", "Home", Icons.Default.Home)
    data object Live : SublivoRoute("live", "مباشر", "Live", Icons.Default.GraphicEq)
    data object Player : SublivoRoute("player", "فيديو", "Video", Icons.Default.PlayCircle)
    data object Packs : SublivoRoute("packs", "الحزم", "Packs", Icons.Default.CloudDownload)
    data object Settings : SublivoRoute("settings", "الإعدادات", "Settings", Icons.Default.Settings)

    companion object {
        val items = listOf(Home, Live, Player, Packs, Settings)
    }
}

@Composable
fun SublivoApp(initialRoute: String? = null, settingsViewModel: SettingsViewModel = hiltViewModel()) {
    val prefs by settingsViewModel.preferences.collectAsState()
    val isRtl = prefs.appLanguage == AppLanguage.ARABIC
    val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val navController = rememberNavController()

    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        SublivoTheme(themeMode = prefs.themeMode) {
            Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                bottomBar = {
                    val backStack by navController.currentBackStackEntryAsState()
                    val dest = backStack?.destination
                    NavigationBar {
                        SublivoRoute.items.forEach { item ->
                            val selected = dest?.hierarchy?.any { it.route == item.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(item.icon, contentDescription = if (isRtl) item.labelAr else item.labelEn) },
                                label = { Text(if (isRtl) item.labelAr else item.labelEn) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = if (initialRoute in listOf("home", "live", "player", "packs", "settings")) initialRoute!! else SublivoRoute.Home.route,
                    modifier = Modifier.padding(innerPadding)
                ) {
                    composable(SublivoRoute.Home.route) {
                        HomeScreen(
                            onOpenLive = { navController.navigate(SublivoRoute.Live.route) },
                            onOpenPacks = { navController.navigate(SublivoRoute.Packs.route) },
                            onOpenSettings = { navController.navigate(SublivoRoute.Settings.route) }
                        )
                    }
                    composable(SublivoRoute.Live.route) { LiveSubtitlesScreen() }
                    composable(SublivoRoute.Player.route) { VideoPlayerScreen() }
                    composable(SublivoRoute.Packs.route) { LanguagePacksScreen() }
                    composable(SublivoRoute.Settings.route) { SettingsScreen() }
                }
            }
            if (!prefs.mascotGuideSeen) {
                MascotCoachOverlay(
                    isArabic = isRtl,
                    skin = prefs.mascotSkin,
                    onFinish = { settingsViewModel.setMascotGuideSeen(true) }
                )
            }
            }
        }
    }
}
