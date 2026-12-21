package pe.ecop.escaner.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import pe.ecop.escaner.scan.ScanMode
import pe.ecop.escaner.scan.ScanSession
import pe.ecop.escaner.ui.annotate.AnnotateScreen
import pe.ecop.escaner.ui.document.DocumentScreen
import pe.ecop.escaner.ui.document.DocumentTextScreen
import pe.ecop.escaner.ui.documents.DocumentsScreen
import pe.ecop.escaner.ui.documents.TrashScreen
import pe.ecop.escaner.ui.export.ExportScreen
import pe.ecop.escaner.ui.home.HomeScreen
import pe.ecop.escaner.ui.page.PageScreen
import pe.ecop.escaner.ui.qr.QrScreen
import pe.ecop.escaner.ui.review.ReviewScreen
import pe.ecop.escaner.ui.scan.ScanScreen
import pe.ecop.escaner.ui.settings.SettingsScreen
import pe.ecop.escaner.ui.tools.PdfToolScreen
import pe.ecop.escaner.ui.tools.ToolsScreen
import pe.ecop.escaner.util.IncomingFiles
import pe.ecop.escaner.util.NavRequest

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("inicio", "Inicio", Icons.Outlined.Home),
    DOCUMENTS("documentos", "Documentos", Icons.Outlined.Folder),
    SCAN("camara", "Escanear", Icons.Filled.DocumentScanner),
    TOOLS("herramientas", "Herramientas", Icons.Outlined.Handyman),
    SETTINGS("configuracion", "Configuración", Icons.Outlined.Settings),
}

object Routes {
    const val TRASH = "papelera"
    const val REVIEW = "revision"
    const val QR = "qr"
    const val DOCUMENT = "documento/{docId}"
    const val DOC_TEXT = "texto/{docId}"
    const val PAGE = "pagina/{pageId}"
    const val ANNOTATE = "anotar/{pageId}"
    const val EXPORT = "exportar/{docId}?rapido={rapido}"
    const val TOOL = "herramienta/{tool}"
    fun document(id: Long) = "documento/$id"
    fun docText(id: Long) = "texto/$id"
    fun page(id: Long) = "pagina/$id"
    fun annotate(id: Long) = "anotar/$id"
    fun export(id: Long, quick: Boolean = false) = "exportar/$id?rapido=$quick"
    fun tool(id: String) = "herramienta/$id"
}

private val docArg = listOf(navArgument("docId") { type = NavType.LongType })
private val pageArg = listOf(navArgument("pageId") { type = NavType.LongType })

@Composable
fun EscanerNavHost(
    session: ScanSession,
    incoming: IncomingFiles,
    navController: NavHostController = rememberNavController(),
) {
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination
    val topLevel = Tab.entries.filter { it != Tab.SCAN }.map { it.route }
    val showBar = current?.route in topLevel

    fun startScan(mode: ScanMode = ScanMode.BATCH) {
        session.start(mode)
        navController.navigate(Tab.SCAN.route)
    }

    LaunchedEffect(Unit) {
        incoming.nav.collect { req ->
            when (req) {
                NavRequest.Review -> navController.navigate(Routes.REVIEW)
                is NavRequest.Document -> navController.navigate(Routes.document(req.id))
                NavRequest.Scan -> startScan()
                NavRequest.Qr -> navController.navigate(Routes.QR)
                is NavRequest.Tool -> navController.navigate(Routes.tool(req.id))
            }
            incoming.consumeNav()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBar) NavigationBar {
                Tab.entries.forEach { tab ->
                    val selected = current?.hierarchy?.any { it.route == tab.route } == true
                    val isScan = tab == Tab.SCAN
                    NavigationBarItem(
                        selected = selected,
                        onClick = { if (isScan) startScan() else navController.navigateToTab(tab) },
                        icon = {
                            if (isScan) {
                                // El botón Escanear se destaca siempre como acción principal.
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                                    Icon(tab.icon, contentDescription = tab.label, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(8.dp))
                                }
                            } else Icon(tab.icon, contentDescription = tab.label)
                        },
                        label = { Text(tab.label, maxLines = 1) },
                        colors = if (isScan) NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent) else NavigationBarItemDefaults.colors(),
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
                    onScan = { startScan() },
                    onOpenDocuments = { navController.navigateToTab(Tab.DOCUMENTS) },
                    onOpenDocument = { navController.navigate(Routes.document(it)) },
                    onTool = { navController.navigate(Routes.tool(it)) },
                    onOpenTools = { navController.navigateToTab(Tab.TOOLS) },
                    onQr = { navController.navigate(Routes.QR) },
                )
            }
            composable(Tab.DOCUMENTS.route) {
                DocumentsScreen(
                    onOpenTrash = { navController.navigate(Routes.TRASH) },
                    onOpenDocument = { navController.navigate(Routes.document(it)) },
                )
            }
            composable(Tab.TOOLS.route) {
                ToolsScreen(onTool = { navController.navigate(Routes.tool(it)) }, onQr = { navController.navigate(Routes.QR) })
            }
            composable(Tab.SETTINGS.route) { SettingsScreen(onOpenTrash = { navController.navigate(Routes.TRASH) }) }
            composable(Routes.TRASH) { TrashScreen(onBack = { navController.popBackStack() }) }

            composable(Tab.SCAN.route) {
                ScanScreen(
                    onReview = { navController.navigate(Routes.REVIEW) { launchSingleTop = true } },
                    onClose = {
                        if (session.pages.value.isEmpty()) session.clear()
                        navController.popBackStack()
                    },
                    onQr = { navController.navigate(Routes.QR) },
                )
            }
            composable(Routes.REVIEW) {
                ReviewScreen(
                    onAddMore = {
                        if (!navController.popBackStack(Tab.SCAN.route, false)) {
                            navController.navigate(Tab.SCAN.route) { popUpTo(Routes.REVIEW) { inclusive = true } }
                        }
                    },
                    onSaved = { docId ->
                        // Si se agregaban páginas a un documento abierto, se vuelve a él.
                        val backToDoc = navController.popBackStack(Routes.DOCUMENT, false)
                        if (!backToDoc) {
                            navController.navigate(Routes.document(docId)) { popUpTo(Tab.HOME.route) }
                        }
                    },
                    onDiscarded = { navController.popBackStack(Tab.HOME.route, false) },
                )
            }
            composable(Routes.QR) { QrScreen(onBack = { navController.popBackStack() }) }

            composable(Routes.DOCUMENT, arguments = docArg) {
                DocumentScreen(
                    onBack = { navController.popBackStack() },
                    onOpenPage = { navController.navigate(Routes.page(it)) },
                    onExport = { navController.navigate(Routes.export(it)) },
                    onQuickShare = { navController.navigate(Routes.export(it, quick = true)) },
                    onText = { navController.navigate(Routes.docText(it)) },
                    onAddPages = { navController.navigate(Tab.SCAN.route) },
                    onOpenDocument = { navController.navigate(Routes.document(it)) },
                )
            }
            composable(Routes.DOC_TEXT, arguments = docArg) {
                DocumentTextScreen(onBack = { navController.popBackStack() }, onExport = { navController.navigate(Routes.export(it)) })
            }
            composable(Routes.PAGE, arguments = pageArg) {
                PageScreen(onBack = { navController.popBackStack() }, onAnnotate = { navController.navigate(Routes.annotate(it)) })
            }
            composable(Routes.ANNOTATE, arguments = pageArg) { AnnotateScreen(onDone = { navController.popBackStack() }) }
            composable(
                Routes.EXPORT,
                arguments = docArg + navArgument("rapido") { type = NavType.BoolType; defaultValue = false },
            ) { ExportScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.TOOL, arguments = listOf(navArgument("tool") { type = NavType.StringType })) {
                PdfToolScreen(
                    onBack = { navController.popBackStack() },
                    onOpenDocument = { id -> navController.navigate(Routes.document(id)) { popUpTo(Routes.TOOL) { inclusive = true } } },
                )
            }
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
