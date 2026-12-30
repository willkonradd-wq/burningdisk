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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.burningdisk.app.data.PendingPatch
import com.burningdisk.app.data.SettingsStore
import com.burningdisk.app.game.GameActivity
import com.burningdisk.app.game.DsGameActivity
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.data.Library
import com.burningdisk.app.ui.settings.SettingsScreen
import com.burningdisk.app.ui.saves.SavesScreen
import com.burningdisk.app.ui.discover.DiscoverScreen
import com.burningdisk.app.ui.home.HomeScreen
import com.burningdisk.app.ui.patch.PatchScreen
import com.burningdisk.app.ui.theme.BurningDiskTheme
import com.burningdisk.app.ui.vault.BaseRomScreen

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        // A DS game runs in its own process and may have updated play time, saves or settings.
        Library.get(this).reload()
        SettingsStore.get(this).reload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settingsStore = SettingsStore.get(this)
        settingsStore.state.value.menuOrientation.apply(this)
        setContent {
            val settings by settingsStore.state.collectAsState()
            LaunchedEffect(settings.menuOrientation) { settings.menuOrientation.apply(this@MainActivity) }
            BurningDiskTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            onPlay = { game ->
                                startActivity(
                                    Intent(this@MainActivity, if (game.system == GameSystem.NDS) DsGameActivity::class.java else GameActivity::class.java)
                                        .putExtra(GameActivity.EXTRA_GAME_ID, game.id),
                                )
                            },
                            onDiscover = { nav.navigate("discover") },
                            onPatch = { nav.navigate("patch") },
                            onBaseRoms = { nav.navigate("bases") },
                            onSettings = { nav.navigate("settings") },
                            onPatchFile = { uri ->
                                PendingPatch.set(uri)
                                nav.navigate("patch")
                            },
                            onSaves = { nav.navigate("saves") },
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
                    composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
                    composable("saves") { SavesScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}
