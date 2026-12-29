package com.pppppu92.locshare

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pppppu92.locshare.ui.MainViewModel
import com.pppppu92.locshare.ui.MainScreen
import com.pppppu92.locshare.ui.MapScreen
import com.pppppu92.locshare.ui.SettingsScreen
import com.pppppu92.locshare.ui.focusFrame
import com.pppppu92.locshare.ui.theme.LocShareTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onUserInteraction() {
        super.onUserInteraction()
        // リモコン・画面操作を ViewModel に記録する（TV の自動更新の一時停止に使う）
        viewModel.onUserInteraction()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk 35 では edge-to-edge が強制されるため、全 API レベルで挙動を揃える
        enableEdgeToEdge()

        // Google TV / Android TV では閲覧専用とし、地図を開いたまま使う
        val isTv = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

        setContent {
            LocShareTheme {
                val navController = rememberNavController()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            // TV では監視タブを隠す（閲覧専用）
                            if (!isTv) {
                                NavigationBarItem(
                                    icon = { Icon(Icons.Default.Home, contentDescription = "メイン") },
                                    label = { Text("メイン") },
                                    selected = currentRoute == "main",
                                    modifier = Modifier.focusFrame(MaterialTheme.shapes.large),
                                    onClick = {
                                        navController.navigate("main") {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                )
                            }
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.Place, contentDescription = "地図") },
                                label = { Text("地図") },
                                selected = currentRoute == "map",
                                modifier = Modifier.focusFrame(MaterialTheme.shapes.large),
                                onClick = {
                                    navController.navigate("map") {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.Settings, contentDescription = "設定") },
                                label = { Text("設定") },
                                selected = currentRoute == "settings",
                                modifier = Modifier.focusFrame(MaterialTheme.shapes.large),
                                onClick = {
                                    navController.navigate("settings") {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = if (isTv) "map" else "main",
                        // 内側の Scaffold（メイン・設定画面）がシステムバーの余白を二重に取らないようにする
                        modifier = Modifier
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                    ) {
                        composable("main") {
                            MainScreen(viewModel = viewModel)
                        }
                        composable("map") {
                            MapScreen(viewModel = viewModel, isTv = isTv)
                        }
                        composable("settings") {
                            SettingsScreen(viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}