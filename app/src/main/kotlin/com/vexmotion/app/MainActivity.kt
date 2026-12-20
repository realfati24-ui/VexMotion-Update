package com.vexmotion.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vexmotion.app.dashboard.DashboardScreen
import com.vexmotion.editor.EditorScreen
import com.vexmotion.uicomponents.VexTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VexTheme {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "dashboard") {
                    composable("dashboard") {
                        DashboardScreen(onOpen = { id -> nav.navigate("editor/$id") })
                    }
                    composable(
                        "editor/{projectId}",
                        arguments = listOf(navArgument("projectId") { type = NavType.StringType }),
                    ) {
                        EditorScreen(onBack = { nav.popBackStack() })
                    }
                }
            }
        }
    }
}
