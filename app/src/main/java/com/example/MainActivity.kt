package com.example

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.AddDeviceScreen
import com.example.ui.screens.DeviceDetailScreen
import com.example.ui.screens.DeviceListScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodels.AddDeviceViewModel
import com.example.ui.viewmodels.DeviceDetailViewModel
import com.example.ui.viewmodels.DeviceListViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                AppNavigation()
            }
        }
    }
}

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val application = context.applicationContext as Application

    NavHost(
        navController = navController,
        startDestination = "device_list",
        modifier = Modifier.fillMaxSize()
    ) {
        composable("device_list") {
            val listViewModel: DeviceListViewModel = viewModel()
            DeviceListScreen(
                viewModel = listViewModel,
                onAddDeviceClick = {
                    navController.navigate("add_device")
                },
                onScanQrClick = {
                    navController.navigate("add_device?tab=qr")
                },
                onDeviceClick = { deviceId ->
                    navController.navigate("device_detail/$deviceId")
                }
            )
        }

        composable(
            route = "add_device?tab={tab}",
            arguments = listOf(
                navArgument("tab") {
                    type = NavType.StringType
                    defaultValue = "manual"
                }
            )
        ) { backStackEntry ->
            val tab = backStackEntry.arguments?.getString("tab") ?: "manual"
            val addViewModel: AddDeviceViewModel = viewModel()
            if (tab == "qr") {
                addViewModel.currentTab.value = com.example.ui.viewmodels.AddDeviceTab.QR_SCAN
            }
            AddDeviceScreen(
                viewModel = addViewModel,
                onNavigateBack = {
                    navController.popBackStack()
                },
                onDevicePaired = { deviceId ->
                    navController.popBackStack()
                    navController.navigate("device_detail/$deviceId")
                }
            )
        }

        composable(
            route = "device_detail/{deviceId}",
            arguments = listOf(
                navArgument("deviceId") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val deviceId = backStackEntry.arguments?.getString("deviceId") ?: ""
            val detailViewModel: DeviceDetailViewModel = viewModel(
                key = deviceId,
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return DeviceDetailViewModel(application, deviceId) as T
                    }
                }
            )

            DeviceDetailScreen(
                viewModel = detailViewModel,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
