package com.burningdisk.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.navArgument
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.burningdisk.app.game.GameActivity
import com.burningdisk.app.ui.discover.DiscoverScreen
import com.burningdisk.app.ui.home.HomeScreen
import com.burningdisk.app.ui.patch.PatchScreen
import com.burningdisk.app.ui.theme.BurningDiskTheme
import com.burningdisk.app.ui.vault.BaseRomScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BurningDiskTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            onPlay = { game ->
                                startActivity(
                                    Intent(this@MainActivity, GameActivity::class.java)
                                        .putExtra(GameActivity.EXTRA_GAME_ID, game.id),
                                )
                            },
                            onDiscover = { nav.navigate("discover") },
                            onPatch = { nav.navigate("patch") },
                            onBaseRoms = { nav.navigate("bases") },
                        )
                    }
                    composable("discover") {
                        DiscoverScreen(
                            onBack = { nav.popBackStack() },
                            onPatch = { hack -> nav.navigate("patch?hack=${hack.id}") },
                        )
                    }
                    composable(
                        "patch?hack={hack}",
                        arguments = listOf(navArgument("hack") { type = NavType.StringType; nullable = true; defaultValue = null }),
                    ) { entry ->
                        PatchScreen(
                            catalogId = entry.arguments?.getString("hack"),
                            onBack = { nav.popBackStack() },
                            onDone = { nav.popBackStack("home", inclusive = false) },
                        )
                    }
                    composable("bases") { BaseRomScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}
