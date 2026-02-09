package com.noveltts.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.noveltts.ui.HomeScreen
import com.noveltts.ui.PlayerScreen
import com.noveltts.ui.SettingsScreen
import com.noveltts.ui.viewmodel.HomeViewModel
import com.noveltts.ui.viewmodel.PlayerViewModel
import com.noveltts.ui.viewmodel.SettingsViewModel
import java.net.URLDecoder
import java.net.URLEncoder

object Routes {
    const val HOME = "home"
    const val PLAYER = "player?url={url}"
    const val SETTINGS = "settings"

    fun playerRoute(url: String): String {
        val encoded = URLEncoder.encode(url, "UTF-8")
        return "player?url=$encoded"
    }
}

@Composable
fun NavGraph(
    navController: NavHostController,
    initialUrl: String? = null,
    playerViewModel: PlayerViewModel
) {
    val startDestination = if (!initialUrl.isNullOrBlank()) {
        Routes.playerRoute(initialUrl)
    } else {
        Routes.HOME
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Routes.HOME) {
            val homeViewModel: HomeViewModel = viewModel()
            HomeScreen(
                viewModel = homeViewModel,
                onChapterClick = { url ->
                    navController.navigate(Routes.playerRoute(url))
                },
                onSettingsClick = {
                    navController.navigate(Routes.SETTINGS)
                }
            )
        }

        composable(
            route = "player?url={url}",
            arguments = listOf(
                navArgument("url") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            val encodedUrl = backStackEntry.arguments?.getString("url") ?: ""
            val url = URLDecoder.decode(encodedUrl, "UTF-8")

            if (url.isNotBlank()) {
                playerViewModel.loadUrl(url)
            }

            PlayerScreen(
                viewModel = playerViewModel,
                onBack = {
                    if (navController.previousBackStackEntry != null) {
                        navController.popBackStack()
                    } else {
                        navController.navigate(Routes.HOME) {
                            popUpTo(0) { inclusive = true }
                        }
                    }
                }
            )
        }

        composable(Routes.SETTINGS) {
            val settingsViewModel: SettingsViewModel = viewModel()
            SettingsScreen(
                viewModel = settingsViewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
