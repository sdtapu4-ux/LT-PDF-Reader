package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.datastore.AppPreferences
import com.example.design.AnimatedSplashOverlay
import com.example.feature.compare.ComparePdfScreen
import com.example.feature.compressor.CompressorScreen
import com.example.feature.converter.ConverterScreen
import com.example.feature.creator.CreatePdfScreen
import com.example.feature.editor.PdfEditorScreen
import com.example.feature.forms.FormsScreen
import com.example.feature.home.HomeScreen
import com.example.feature.home.HomeViewModel
import com.example.feature.library.FolderDiscoverySetupScreen
import com.example.feature.mergesplit.MergeSplitScreen
import com.example.feature.ocr.OcrToolsScreen
import com.example.feature.organizer.OrganizePdfScreen
import com.example.feature.reader.PdfReaderScreen
import com.example.feature.reader.PdfReaderViewModel
import com.example.feature.scanner.ScannerScreen
import com.example.feature.security.SecurityScreen
import com.example.feature.settings.SettingsScreen
import com.example.feature.signature.SignatureScreen
import com.example.navigation.LtRoute
import com.example.ui.theme.LtPdfTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as LtPdfApplication).container
        val externalPdfUri: Uri? = if (intent?.action == Intent.ACTION_VIEW) intent.data else null

        setContent {
            val prefsOrNull by appContainer.preferences.preferences.collectAsStateWithLifecycle(
                initialValue = null
            )
            val prefs = prefsOrNull ?: AppPreferences()
            var showSplash by remember { mutableStateOf(true) }

            LaunchedEffect(Unit) {
                delay(750L)
                showSplash = false
            }

            LtPdfTheme(
                darkTheme = prefs.darkTheme,
                dynamicColor = prefs.dynamicColor,
                animationProfile = prefs.animationProfile
            ) {
                val navController = rememberNavController()
                val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.factory(appContainer))

                LaunchedEffect(externalPdfUri) {
                    if (externalPdfUri != null) {
                        navController.navigate(LtRoute.Reader(externalPdfUri.toString()))
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (prefsOrNull != null && !prefs.hasCompletedFirstRunSetup && externalPdfUri == null) {
                        FolderDiscoverySetupScreen(
                            container = appContainer,
                            homeViewModel = homeViewModel,
                            darkTheme = prefs.darkTheme,
                            isFirstRun = true,
                            onContinueToLibrary = { homeViewModel.completeFirstRunSetup() },
                            onBack = { homeViewModel.completeFirstRunSetup() }
                        )
                    } else {
                        NavHost(
                            navController = navController,
                            startDestination = LtRoute.Home
                        ) {
                            composable<LtRoute.Home> {
                                HomeScreen(
                                    container = appContainer,
                                    viewModel = homeViewModel,
                                    darkTheme = prefs.darkTheme,
                                    onNavigate = { route -> navController.navigate(route) }
                                )
                            }
                            composable<LtRoute.FolderSetup> {
                                FolderDiscoverySetupScreen(
                                    container = appContainer,
                                    homeViewModel = homeViewModel,
                                    darkTheme = prefs.darkTheme,
                                    isFirstRun = false,
                                    onContinueToLibrary = { navController.popBackStack() },
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable<LtRoute.Reader> { backStackEntry ->
                                val route = backStackEntry.toRoute<LtRoute.Reader>()
                                val readerVm: PdfReaderViewModel = viewModel(
                                    factory = PdfReaderViewModel.factory(appContainer)
                                )
                                PdfReaderScreen(
                                    initialUriString = route.uriString,
                                    container = appContainer,
                                    viewModel = readerVm,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.CreatePdf> {
                                CreatePdfScreen(
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.Editor> { backStackEntry ->
                                val route = backStackEntry.toRoute<LtRoute.Editor>()
                                PdfEditorScreen(
                                    initialUriString = route.uriString,
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.Scanner> {
                                ScannerScreen(
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.MergeSplit> { backStackEntry ->
                                val route = backStackEntry.toRoute<LtRoute.MergeSplit>()
                                MergeSplitScreen(
                                    initialMode = route.mode,
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.Organize> { backStackEntry ->
                                val route = backStackEntry.toRoute<LtRoute.Organize>()
                                OrganizePdfScreen(
                                    initialUriString = route.uriString,
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.Converter> {
                                ConverterScreen(
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.Security> { backStackEntry ->
                                val route = backStackEntry.toRoute<LtRoute.Security>()
                                SecurityScreen(
                                    initialUriString = route.uriString,
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable<LtRoute.Signature> { backStackEntry ->
                                val route = backStackEntry.toRoute<LtRoute.Signature>()
                                SignatureScreen(
                                    initialUriString = route.uriString,
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.Compressor> { backStackEntry ->
                                val route = backStackEntry.toRoute<LtRoute.Compressor>()
                                CompressorScreen(
                                    initialUriString = route.uriString,
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable<LtRoute.OcrTools> {
                                OcrToolsScreen(
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.Forms> { backStackEntry ->
                                val route = backStackEntry.toRoute<LtRoute.Forms>()
                                FormsScreen(
                                    initialUriString = route.uriString,
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onNavigate = { dest -> navController.navigate(dest) }
                                )
                            }
                            composable<LtRoute.Compare> {
                                ComparePdfScreen(
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable<LtRoute.Settings> {
                                SettingsScreen(
                                    container = appContainer,
                                    darkTheme = prefs.darkTheme,
                                    onBack = { navController.popBackStack() },
                                    onManageFolders = { navController.navigate(LtRoute.FolderSetup) }
                                )
                            }
                        }
                    }

                    AnimatedSplashOverlay(visible = showSplash)
                }
            }
        }
    }
}
