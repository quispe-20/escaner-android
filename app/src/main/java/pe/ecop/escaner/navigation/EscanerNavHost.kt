package pe.ecop.escaner.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import pe.ecop.escaner.ui.documents.DocumentsScreen
import pe.ecop.escaner.ui.documents.TrashScreen
import pe.ecop.escaner.ui.home.HomeScreen
import pe.ecop.escaner.ui.scan.ScanScreen
import pe.ecop.escaner.ui.settings.SettingsScreen
import pe.ecop.escaner.ui.tools.ToolsScreen

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("inicio", "Inicio", Icons.Outlined.Home),
    DOCUMENTS("documentos", "Documentos", Icons.Outlined.Folder),
    SCAN("escanear", "Escanear", Icons.Filled.DocumentScanner),
    TOOLS("herramientas", "Herramientas", Icons.Outlined.Handyman),
    SETTINGS("configuracion", "Configuración", Icons.Outlined.Settings),
}

const val TRASH_ROUTE = "papelera"

@Composable
fun EscanerNavHost(navController: NavHostController = rememberNavController()) {
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination

    Scaffold(
        // Cada pantalla gestiona su barra superior; aquí solo se reserva la barra inferior.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    val selected = current?.hierarchy?.any { it.route == tab.route } == true
                    val isScan = tab == Tab.SCAN
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navController.navigateToTab(tab) },
                        icon = {
                            if (isScan) {
                                // El botón Escanear se destaca siempre como acción principal.
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                                    Icon(
                                        tab.icon,
                                        contentDescription = tab.label,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label, maxLines = 1) },
                        colors = if (isScan) {
                            NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent)
                        } else {
                            NavigationBarItemDefaults.colors()
                        },
                        alwaysShowLabel = true,
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Tab.HOME.route,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) {
            composable(Tab.HOME.route) {
                HomeScreen(
                    onScan = { navController.navigateToTab(Tab.SCAN) },
                    onOpenDocuments = { navController.navigateToTab(Tab.DOCUMENTS) },
                    onOpenTools = { navController.navigateToTab(Tab.TOOLS) },
                )
            }
            composable(Tab.DOCUMENTS.route) {
                DocumentsScreen(onOpenTrash = { navController.navigate(TRASH_ROUTE) })
            }
            composable(Tab.SCAN.route) { ScanScreen() }
            composable(Tab.TOOLS.route) { ToolsScreen() }
            composable(Tab.SETTINGS.route) { SettingsScreen() }
            composable(TRASH_ROUTE) { TrashScreen(onBack = { navController.popBackStack() }) }
        }
    }
}

private fun NavHostController.navigateToTab(tab: Tab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
