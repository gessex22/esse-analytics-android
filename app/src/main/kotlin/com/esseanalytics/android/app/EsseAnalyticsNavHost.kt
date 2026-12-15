package com.esseanalytics.android.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.esseanalytics.android.core.network.dto.RemoteLibraryVideoDto
import kotlinx.serialization.json.Json
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.core.view.WindowCompat
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.esseanalytics.android.core.designsystem.component.CreatorNavItem
import com.esseanalytics.android.core.designsystem.theme.CreatorHomeTheme
import com.esseanalytics.android.core.datastore.AuthState
import com.esseanalytics.android.feature.auth.LoginScreen
import com.esseanalytics.android.feature.calendar.CalendarScreen
import com.esseanalytics.android.core.network.dto.LocalPcVideoDto
import com.esseanalytics.android.feature.gems.GemsScreen
import com.esseanalytics.android.feature.ingest.IngestScreen
import com.esseanalytics.android.feature.library.LibraryListItem
import com.esseanalytics.android.feature.library.LibraryScreen
import com.esseanalytics.android.feature.library.LibraryViewModel
import com.esseanalytics.android.feature.library.LocalPcPublishContent
import com.esseanalytics.android.feature.stats.DashboardScreen
import com.esseanalytics.android.feature.stats.HistoryScreen
import com.esseanalytics.android.feature.remotelibrary.RemoteLibraryScreen
import com.esseanalytics.android.feature.settings.ServerSettingsScreen
import com.esseanalytics.android.feature.settings.SettingsScreen
import com.esseanalytics.android.feature.stats.StatsScreen
import com.esseanalytics.android.feature.stats.VideoStatsSelection
import com.esseanalytics.android.feature.stats.VideoStatsDetailScreen
import com.esseanalytics.android.feature.stats.detailSelection
import com.esseanalytics.android.feature.sync.SyncScreen
import com.esseanalytics.android.feature.upload.UploadScreen
import com.esseanalytics.android.feature.users.UsersScreen

private object Routes {
    const val DASHBOARD = "dashboard"
    const val LIBRARY = "library"
    const val CALENDAR = "calendar"
    const val UPLOAD = "upload"
    const val MORE = "more"
    const val SYNC = "sync"
    const val STATS = "stats"
    // Estadísticas es tab del bottom nav Y ítem del menú "Más" a la vez --
    // el mismo Routes.STATS no puede llevar back button condicional (se
    // vería tanto entrando por el tab como por acá), así que "Más" empuja
    // esta ruta hermana, envuelta en DetailScaffold (título + volver), en
    // vez de reusar el destino de la tab.
    const val STATS_DETAIL = "stats_detail"
    const val USERS = "users"
    const val GEMS = "gems"
    const val INGEST = "ingest"
    const val SETTINGS = "settings"
    const val REMOTE_LIBRARY = "remote_library"
    const val HISTORY = "history"
    const val NOTIFICATIONS = "notifications"
    const val VIDEO_DETAIL = "video_stats"
}

private data class BottomDestination(val route: String, val label: String, val icon: ImageVector)

private val bottomDestinations = listOf(
    BottomDestination(Routes.DASHBOARD, "Inicio", Icons.Outlined.Dashboard),
    BottomDestination(Routes.CALENDAR, "Calendario", Icons.Outlined.CalendarMonth),
    BottomDestination(Routes.UPLOAD, "Subir", Icons.Outlined.CloudUpload),
    BottomDestination(Routes.LIBRARY, "Videos", Icons.Outlined.VideoLibrary),
    BottomDestination(Routes.STATS, "Estadísticas", Icons.Outlined.QueryStats),
    BottomDestination(Routes.MORE, "Más", Icons.Outlined.MoreHoriz),
)

// Diagnóstico real en dispositivo (OPPO CPH2565, ver
// UIEssePanel/PLAN_SWIPE_Y_CARGA_SUAVE.md): 220ms de fade+slide en TODA
// navegación compositaba dos pantallas completas a la vez en cada cambio de
// tab -- candidato principal al lag reportado "al intercambiar entre
// prácticamente todas las pestañas" (gfxinfo real: p95=61ms, p99=250ms,
// clúster de frames en la banda 150-250ms). Cambiar entre las 6 pestañas
// del bottom nav es un salto entre HERMANAS, no navegación jerárquica --
// mismo criterio que Instagram/Twitter (cambio de tab instantáneo, sin
// transición). El fade+slide se queda para las pantallas de detalle
// colgadas de "Más" (Sync/Users/Gems/Historial/Ajustes/Biblioteca remota),
// donde sí comunica "entrar en profundidad".
private fun String?.matchesDestination(route: String): Boolean =
    this == route || this?.startsWith("$route?") == true || this?.startsWith("$route/") == true

private fun isMainTabRoute(route: String?): Boolean =
    bottomDestinations.any { route.matchesDestination(it.route) }

private tailrec fun Context.hostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.hostActivity()
    else -> null
}

// Navegación de la barra inferior: conserva el estado de cada pestaña.
private fun NavHostController.navigateToMainTab(route: String) {
    if (currentDestination?.route.matchesDestination(route)) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

// La selección se entrega a la pestaña conservada, sin apilar otra instancia
// de Estadísticas ni volver a crear su ViewModel y sus consultas.
private fun NavHostController.openStatsVideo(videoKey: String) {
    navigateToMainTab(Routes.STATS)
    currentBackStackEntry?.savedStateHandle?.let { state ->
        state["statsVideoKey"] = videoKey
        state["statsVideoRequest"] = (state.get<Long>("statsVideoRequest") ?: 0L) + 1L
    }
}

@Composable
fun EsseAnalyticsNavHost(
    pendingImportUris: List<Uri> = emptyList(),
    onPendingImportUrisConsumed: () -> Unit = {},
    pendingNotificationTarget: String? = null,
    onNotificationTargetConsumed: () -> Unit = {},
    sessionViewModel: SessionViewModel = hiltViewModel(),
) {
    val authState by sessionViewModel.authState.collectAsState()

    when (val current = authState) {
        is AuthState.LoggedOut -> {
            // Alternancia mínima login ↔ pantalla de servidor (sin auth) con
            // estado local: rememberSaveable sobrevive a la rotación y vuelve
            // solo al login con "Atrás". El NavHost autenticado de abajo no se
            // toca.
            var showingServerSettings by rememberSaveable { mutableStateOf(false) }
            if (showingServerSettings) {
                ServerSettingsScreen(onBack = { showingServerSettings = false })
            } else {
                LoginScreen(
                    onLoggedIn = { /* authState cambia solo, ver TokenStore */ },
                    onServerClick = { showingServerSettings = true },
                )
            }
        }
        // key(user.id): fuerza un NavHostController -- y con él, TODOS los
        // ViewModelStore de cada pantalla (Library, RemoteLibrary, Stats,
        // Sync, etc.) -- completamente nuevo cada vez que la cuenta logueada
        // cambia sin matar el proceso. Antes navController se remember-eaba
        // acá arriba, a nivel de un composable que nunca sale de composición
        // (solo alterna qué hijo dibuja) -- sobrevivía un logout/login con
        // otra cuenta, y los ViewModels ya creados (con datos cacheados en
        // memoria de la cuenta anterior -- ver RemoteLibraryViewModel._uiState,
        // que solo refresca en su init{}, una vez por instancia) no se
        // recreaban. Bug real reportado: loguearse con otra cuenta mostraba
        // la Biblioteca remota de la cuenta anterior.
        is AuthState.LoggedIn -> key(current.user.id) {
            val navController = rememberNavController()
            val isLabMode by sessionViewModel.isLabMode.collectAsState()
            MainAppScaffold(
                navController,
                pendingImportUris,
                onPendingImportUrisConsumed,
                    pendingNotificationTarget,
                    onNotificationTargetConsumed,
                isOwner = current.user.isOwner,
                canUseCloudStorage = current.user.canUseCloudStorage,
                username = current.user.username,
                isLabMode = isLabMode,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainAppScaffold(
    navController: NavHostController,
    pendingImportUris: List<Uri>,
    onPendingImportUrisConsumed: () -> Unit,
    pendingNotificationTarget: String?,
    onNotificationTargetConsumed: () -> Unit,
    isOwner: Boolean,
    canUseCloudStorage: Boolean,
    username: String,
    isLabMode: Boolean,
) {
    // Un video compartido desde otra app (Galería, Archivos) llega acá vía
    // MainActivity — si la app estaba en cualquier otra pantalla, la manda a
    // Importar apenas hay algo pendiente, sin que el usuario tenga que buscarla.
    LaunchedEffect(pendingImportUris) {
        if (pendingImportUris.isNotEmpty()) {
            navController.navigate(Routes.INGEST)
        }
    }
    LaunchedEffect(pendingNotificationTarget) {
        when (pendingNotificationTarget) {
            "calendar" -> navController.navigateToMainTab(Routes.CALENDAR)
            "history" -> navController.navigate(Routes.HISTORY)
            "connections" -> navController.navigate(Routes.SETTINGS)
            "notifications" -> navController.navigate(Routes.NOTIFICATIONS)
            null -> return@LaunchedEffect
        }
        onNotificationTargetConsumed()
    }

    // enterAlwaysScrollBehavior: la barra entera se oculta apenas empezás a
    // bajar y reaparece apenas subís un poco (estilo apps de redes), a
    // diferencia de exitUntilCollapsed que la reduce pero nunca la esconde
    // del todo. El nestedScroll va en el Scaffold de acá afuera -- así
    // cualquier lista scrolleable de cualquier pantalla del bottom nav
    // (Biblioteca, Calendario, Subir) hace que colapse, sin repetir el cable
    // en cada una.
    val topBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    // FIX 2026-08-18 (ver UIEssePanel/PLAN_LAN_PICKER_Y_REPRODUCTOR-2026-08-18.md):
    // El NavHost actúa como puente entre feature:upload y feature:library sin
    // introducir una dependencia feature→feature. UploadScreen conserva el
    // mismo contenedor y este lambda inyecta solamente el contenido LAN.
    val uploadLanViewModel: LibraryViewModel = hiltViewModel()
    // Hoisteado acá (antes vivía solo dentro de bottomBar) -- lo necesita
    // también el pointerInput del swipe global (Feature A), para saber en
    // qué tab está parado el usuario cuando suelta el gesto.
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val navigationBackdrop = rememberGraphicsLayer()
    var navigationBackdropOrigin by remember { mutableStateOf(Offset.Zero) }
    // All destinations now share Studio and follow system appearance.
    val homeUsesLightColors = !isSystemInDarkTheme()
    val hostActivity = LocalContext.current.hostActivity()
    val view = LocalView.current
    DisposableEffect(hostActivity, view, homeUsesLightColors) {
        val controller = hostActivity?.let { WindowCompat.getInsetsController(it.window, view) }
        val previousStatus = controller?.isAppearanceLightStatusBars ?: false
        val previousNavigation = controller?.isAppearanceLightNavigationBars ?: false
        controller?.isAppearanceLightStatusBars = homeUsesLightColors
        controller?.isAppearanceLightNavigationBars = homeUsesLightColors
        onDispose {
            controller?.isAppearanceLightStatusBars = previousStatus
            controller?.isAppearanceLightNavigationBars = previousNavigation
        }
    }
    // Feature B (pedido del usuario): spinner de refresh en la barra
    // compartida, a la izquierda del avatar -- ver TopBarViewModel/
    // RefreshActivityTracker. AppTopBar es UNA sola instancia acá (a
    // diferencia de iOS, donde cada pantalla tiene la suya), así que no
    // puede leer isLoading directo de cada ViewModel de tab.
    val topBarViewModel: TopBarViewModel = hiltViewModel()
    val isAnyRefreshing by topBarViewModel.isAnyRefreshing.collectAsState()
    val pendingActions: DashboardPendingActionViewModel = hiltViewModel()
    val pendingState by pendingActions.state.collectAsState()
    LaunchedEffect(pendingState) {
        when(val result = pendingState) {
            is PendingActionState.Local -> { pendingActions.clear(); navController.navigate("${Routes.UPLOAD}?fileId=${result.id}") }
            is PendingActionState.Remote -> { pendingActions.clear(); navController.navigate("${Routes.REMOTE_LIBRARY}?videoId=${Uri.encode(result.id)}") }
            else -> Unit
        }
    }
    if (pendingState is PendingActionState.Loading) androidx.compose.material3.AlertDialog(
        onDismissRequest = pendingActions::cancel,
        title = { Text("Buscando el video…") }, text = { CircularProgressIndicator() },
        confirmButton = {}, dismissButton = { androidx.compose.material3.TextButton(onClick = pendingActions::cancel) { Text("Cancelar") } },
    )
    (pendingState as? PendingActionState.Message)?.let { result ->
        androidx.compose.material3.AlertDialog(onDismissRequest = pendingActions::clear, title = { Text("Pendiente") }, text = { Text(result.text) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { pendingActions.clear(); if (result.canImport) navController.navigate(Routes.INGEST) else pendingActions.retry() }) { Text(if (result.canImport) "Importar original" else "Reintentar") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = pendingActions::clear) { Text("Cerrar") } })
    }
    // En las pestañas principales la barra muestra el título de navegación;
    // Inicio usa solo el logo. Los destinos de detalle usan DetailScaffold y
    // no necesitan una segunda barra compartida.
    val screenTitle = bottomDestinations
        .firstOrNull { dest ->
            currentDestination?.hierarchy?.any { it.route.matchesDestination(dest.route) } == true
        }
        ?.takeIf { it.route != Routes.DASHBOARD && it.route != Routes.STATS && it.route != Routes.CALENDAR }
        ?.label

    Scaffold(
        modifier = Modifier.nestedScroll(topBarScrollBehavior.nestedScrollConnection),
        topBar = {
            // Inicio, Agenda y Datos dibujan sus controles flotantes dentro de su contenido.
            val hideTopBar = currentDestination?.route.matchesDestination(Routes.DASHBOARD) == true ||
                currentDestination?.route.matchesDestination(Routes.STATS) == true ||
                currentDestination?.route.matchesDestination(Routes.CALENDAR) == true ||
                currentDestination?.route.matchesDestination(Routes.LIBRARY) == true ||
                currentDestination?.route.matchesDestination(Routes.UPLOAD) == true ||
                currentDestination?.route.matchesDestination(Routes.MORE) == true
            if (!hideTopBar && (currentDestination == null || isMainTabRoute(currentDestination.route))) {
                AppTopBar(
                    username = username,
                    screenTitle = screenTitle,
                    scrollBehavior = topBarScrollBehavior,
                    isRefreshing = isAnyRefreshing,
                ) { navController.navigate(Routes.SETTINGS) }
            }
        },
        // Bug real reportado 2026-09-01: la cápsula flotante quedaba mucho
        // más separada del borde inferior de lo que su propio
        // .navigationBarsPadding() (en AppleStyleBottomNavigation, más abajo)
        // pedía. Causa: el default de Scaffold (contentWindowInsets =
        // WindowInsets.safeDrawing) YA reserva el alto de la barra de
        // navegación del sistema en `padding` -- que acá se aplica al Box
        // exterior que envuelve TANTO el contenido como la cápsula (no hay
        // bottomBar real, es un overlay manual, ver comentario de Box más
        // abajo). El .navigationBarsPadding() de la cápsula sumaba ESE
        // mismo alto una segunda vez encima, duplicando el hueco. Como el
        // TopAppBar ya inserta su propio padding de status bar por su
        // cuenta (comportamiento default de Material3, independiente de
        // esto), y la cápsula ya maneja su propio padding de nav bar,
        // Scaffold no necesita reservar nada de scaffold — se lo dejamos
        // enteramente a cada uno.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        // duration=220 + FastOutSlowInEasing == el cubic-bezier [0.4,0,0.2,1]
        // que motion/react usa en la web para transiciones de panel/vista
        // (App.tsx, Sidebar.tsx, player/VideoModal.tsx, todas en ~0.22s con
        // ese mismo easing). Se define acá una sola vez, a nivel de NavHost,
        // en vez de repetirlo en cada composable(...).
        val navAnimSpec = tween<Float>(220, easing = FastOutSlowInEasing)
        val navOffsetSpec = tween<IntOffset>(220, easing = FastOutSlowInEasing)
        // Las pestañas cambian sin fundido: así no dibujamos simultáneamente
        // las dos listas, gráficas y fondos ni retenemos una transición activa.
        
        // Box para permitir que el bottom nav flote SOBRE el contenido (Overlay real).
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            // Contenido principal en una Column para el banner y el NavHost.
            Column(
                modifier = Modifier.fillMaxSize()
                    .onGloballyPositioned { navigationBackdropOrigin = it.positionInRoot() }
                    .drawWithContent {
                        navigationBackdrop.record { this@drawWithContent.drawContent() }
                        drawContent()
                    },
            ) {
                if (isLabMode) LabModeBanner()
                NavHost(
                    navController = navController,
                    startDestination = Routes.DASHBOARD,
                    modifier = Modifier.weight(1f),
                    // Ver isMainTabRoute -- sin animación entre pestañas hermanas del
                    // bottom nav, fade+slide se conserva para todo lo demás (entrar/
                    // salir de las pantallas de detalle de "Más").
                    enterTransition = {
                        if (isMainTabRoute(initialState.destination.route) && isMainTabRoute(targetState.destination.route)) {
                            EnterTransition.None
                        } else {
                            fadeIn(navAnimSpec) + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, navOffsetSpec) { it / 10 }
                        }
                    },
                    exitTransition = {
                        if (isMainTabRoute(initialState.destination.route) && isMainTabRoute(targetState.destination.route)) {
                            ExitTransition.None
                        } else {
                            fadeOut(navAnimSpec) + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, navOffsetSpec) { it / 10 }
                        }
                    },
                    popEnterTransition = {
                        if (isMainTabRoute(initialState.destination.route) && isMainTabRoute(targetState.destination.route)) {
                            EnterTransition.None
                        } else {
                            fadeIn(navAnimSpec) + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, navOffsetSpec) { it / 10 }
                        }
                    },
                    popExitTransition = {
                        if (isMainTabRoute(initialState.destination.route) && isMainTabRoute(targetState.destination.route)) {
                            ExitTransition.None
                        } else {
                            fadeOut(navAnimSpec) + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, navOffsetSpec) { it / 10 }
                        }
                    },
                ) {
                    composable(Routes.DASHBOARD) {
                        DashboardScreen(
                            onVideoClick = { selection -> navController.openVideoDetail(selection) },
                            onPendingAction = { pendingActions.open(it, canUseCloudStorage) },
                        )
                    }
                    composable(Routes.LIBRARY) {
                        LibraryScreen(
                            onImportClick = { navController.navigate(Routes.INGEST) },
                            onOpenRemoteUpload = { video ->
                                navController.navigate(Routes.UPLOAD)
                                navController.currentBackStackEntry?.savedStateHandle?.set(
                                    "cloudDraft", Json.encodeToString(RemoteLibraryVideoDto.serializer(), video.copy(platformLinks = emptyList()))
                                )
                            },
                            onOpenUpload = { fileId -> navController.navigate("${Routes.UPLOAD}?fileId=$fileId") },
                            username = username,
                            onProfileClick = { navController.navigate(Routes.SETTINGS) },
                            isRefreshing = isAnyRefreshing,
                        )
                    }
                    composable(Routes.CALENDAR) {
                        CalendarScreen(
                            onVideoClick = { event -> navController.openVideoDetail(event.detailSelection()) },
                            username = username,
                            onProfileClick = { navController.navigate(Routes.SETTINGS) },
                        )
                    }
                    composable(
                        route = "${Routes.UPLOAD}?fileId={fileId}",
                        arguments = listOf(navArgument("fileId") { type = NavType.LongType; defaultValue = -1L }),
                    ) { uploadEntry ->
                        val fileId = uploadEntry.arguments?.getLong("fileId")?.takeIf { it >= 0 }
                        UploadScreen(
                            username = username,
                            onProfileClick = { navController.navigate(Routes.SETTINGS) },
                            isRefreshing = isAnyRefreshing,
                            initialFileId = fileId,
                            initialRemote = remember(uploadEntry) {
                                uploadEntry.savedStateHandle.get<String>("cloudDraft")?.let {
                                    Json.decodeFromString(RemoteLibraryVideoDto.serializer(), it)
                                }
                            },
                            canUseCloudStorage = canUseCloudStorage,
                            onPublishedAllSuccess = {
                                navController.navigate(Routes.DASHBOARD) {
                                    popUpTo(Routes.DASHBOARD) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                            lanPublishContent = { video: LocalPcVideoDto, baseUrl: String, onChooseAnother ->
                                LocalPcPublishContent(
                                    item = LibraryListItem.LanVideo(video, baseUrl),
                                    viewModel = uploadLanViewModel,
                                    onChooseAnother = onChooseAnother,
                                    username = username,
                                    onProfileClick = { navController.navigate(Routes.SETTINGS) },
                                    floatingNavOverlay = true,
                                )
                            },
                        )
                    }
                    composable(Routes.MORE) { MoreScreen(navController, isOwner, canUseCloudStorage) }
                    composable(Routes.INGEST) {
                        DetailScaffold("Importar video", onBack = navController::popBackStack) {
                            IngestScreen(
                                pendingUris = pendingImportUris,
                                onPendingUrisConsumed = onPendingImportUrisConsumed,
                            )
                        }
                    }
                    composable(Routes.SYNC) {
                        DetailScaffold("Sincronización", onBack = navController::popBackStack) { SyncScreen() }
                    }
                    composable(
                        route = "${Routes.STATS}?video={video}",
                        arguments = listOf(navArgument("video") { type = NavType.StringType; nullable = true; defaultValue = null }),
                    ) { statsEntry ->
                        val videoKey by statsEntry.savedStateHandle.getStateFlow<String?>(
                            "statsVideoKey", statsEntry.arguments?.getString("video"),
                        ).collectAsState()
                        val videoRequest by statsEntry.savedStateHandle.getStateFlow("statsVideoRequest", 0L).collectAsState()
                        StatsScreen(
                            username = username,
                            onProfileClick = { navController.navigate(Routes.SETTINGS) },
                            onNotificationClick = { navController.navigateToMainTab(Routes.CALENDAR) },
                            onReviewLocal = { id -> navController.navigate("${Routes.UPLOAD}?fileId=$id") },
                            initialVideoKey = videoKey,
                            initialVideoRequest = videoRequest,
                        )
                    }
                    composable(
                        "${Routes.VIDEO_DETAIL}?platform={platform}&platformId={platformId}&fileId={fileId}&fileName={fileName}&origin={origin}",
                        arguments = listOf("platform", "platformId", "fileId", "fileName", "origin").map { name -> navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null } },
                    ) { entry ->
                        val args = entry.arguments
                        val selection = remember(entry) { VideoStatsSelection(args?.getString("platform"), args?.getString("platformId"), args?.getString("fileId"), args?.getString("fileName"), origin = args?.getString("origin") ?: "Datos") }
                        VideoStatsDetailScreen(selection, { navController.popBackStack() })
                    }
                    composable(Routes.STATS_DETAIL) {
                        DetailScaffold("Estadísticas", onBack = navController::popBackStack) {
                            StatsScreen(showFloatingHeader = false, onReviewLocal = { id -> navController.navigate("${Routes.UPLOAD}?fileId=$id") })
                        }
                    }
                    composable(Routes.HISTORY) {
                        DetailScaffold("Historial", onBack = navController::popBackStack) { HistoryScreen() }
                    }
                    composable(Routes.NOTIFICATIONS) {
                        DetailScaffold("Notificaciones", onBack = navController::popBackStack) {
                            NotificationsScreen(onOpenDestination = { destination ->
                                when (destination) {
                                    "calendar" -> navController.navigateToMainTab(Routes.CALENDAR)
                                    "history" -> navController.navigate(Routes.HISTORY)
                                    "connections" -> navController.navigate(Routes.SETTINGS)
                                    "notifications" -> Unit
                                }
                            })
                        }
                    }
                    composable(Routes.USERS) {
                        DetailScaffold("Usuarios", onBack = navController::popBackStack) { UsersScreen() }
                    }
                    composable(Routes.GEMS) {
                        DetailScaffold("Gemas", onBack = navController::popBackStack) { GemsScreen() }
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(onBack = { navController.popBackStack() }, username = username)
                    }
                    composable(
                        route = "${Routes.REMOTE_LIBRARY}?videoId={videoId}",
                        arguments = listOf(navArgument("videoId") { type = NavType.StringType; nullable = true; defaultValue = null }),
                    ) { remoteLibraryEntry ->
                        val videoId = remoteLibraryEntry.arguments?.getString("videoId")
                        DetailScaffold("Biblioteca remota", onBack = navController::popBackStack) {
                            RemoteLibraryScreen(initialVideoId = videoId)
                        }
                    }
                }
            }
            // Barra translúcida con el aspecto Apple usado en la primera
            // variante, ahora compartida por todas las pestañas principales.
            if (currentDestination?.route?.startsWith(Routes.VIDEO_DETAIL) != true) {
                val selectedRoute = bottomDestinations.firstOrNull { destination ->
                    currentDestination?.hierarchy?.any { it.route.matchesDestination(destination.route) } == true
                }?.route
                AppleStyleBottomNavigation(
                    items = bottomDestinations.map { CreatorNavItem(it.route, it.label, it.icon) },
                    selectedRoute = selectedRoute,
                    onNavigate = navController::navigateToMainTab,
                    backdrop = navigationBackdrop,
                    backdropOrigin = navigationBackdropOrigin,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

// Barra compartida por las 4 pestañas del bottom nav (Videos/Calendario/
// Subir/Más) -- un solo topBar en el Scaffold de MainAppScaffold, no uno por
// pantalla. El logo aparece solo en Inicio; en las otras pestañas el título
// de navegación basta. Campana de notificaciones
// (TODAVÍA sin datos reales -- ver la nota de arriba, la app no tiene
// sistema de notificaciones, esto es el gancho visual para cuando exista) y
// avatar del usuario a la derecha, que lleva a Ajustes (ahí vive logout).
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppTopBar(
    username: String,
    // null = Inicio (solo el logo). Las otras pestañas muestran su nombre.
    screenTitle: String?,
    scrollBehavior: TopAppBarScrollBehavior,
    isRefreshing: Boolean,
    onAvatarClick: () -> Unit,
) {
    TopAppBar(
        scrollBehavior = scrollBehavior,
        // Default de Material es containerColor = surface (--card), pero el
        // resto del contenido bajo la barra vive en Scaffold.containerColor =
        // background (--background) -- esa diferencia real (mismo criterio
        // que theme.css: página vs tarjeta) se notaba como una costura justo
        // donde termina la barra, porque acá no hay ninguna tarjeta pegada a
        // ese borde para justificarla. El header web (App.tsx) usa bg-background
        // por la misma razón -- se replica acá para que no haya costura.
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
        ),
        title = {
            if (screenTitle != null) {
                Text(
                    screenTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                )
            } else {
                Icon(
                    painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "EsseAnalytics",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                )
            }
        },
        actions = {
            IconButton(onClick = { /* sin sistema de notificaciones todavía */ }) {
                BadgedBox(badge = { Badge() }) {
                    Icon(Icons.Outlined.Notifications, contentDescription = "Notificaciones")
                }
            }
            // Feature B (pedido del usuario): spinner de refresh acá, a la
            // izquierda del avatar -- señal compartida entre las 5 pestañas
            // (ver RefreshActivityTracker), no el estado de una pantalla
            // puntual.
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
            UserAvatar(username = username, onClick = onAvatarClick)
        },
    )
}

// Persistente en las 4 pestañas del bottom nav (mismo Scaffold que AppTopBar,
// arriba) -- mirror de AppTopBarModifier.swift (iOS) y el banner de App.tsx
// (desktop). isLabMode viaja desde SessionViewModel, que ya lo confirmó en
// vivo contra GET /api/health (ver LabModeStatus.kt) -- nunca por heurística.
@Composable
private fun LabModeBanner(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0x267C3AED))
            .padding(vertical = 6.dp, horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🧪", modifier = Modifier.padding(end = 6.dp))
        Text(
            "Laboratorio · Datos simulados",
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFF7C3AED),
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun UserAvatar(username: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(end = 12.dp)
            .size(32.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            username.take(1).uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun MoreScreen(navController: NavHostController, isOwner: Boolean, canUseCloudStorage: Boolean) {
    val items = buildList {
        add(MoreStudioItem("Sincronización", Icons.Outlined.Sync) { navController.navigate(Routes.SYNC) })
        add(MoreStudioItem("Estadísticas", Icons.Outlined.QueryStats) { navController.navigate(Routes.STATS_DETAIL) })
        add(MoreStudioItem("Historial", Icons.Outlined.History) { navController.navigate(Routes.HISTORY) })
        add(MoreStudioItem("Notificaciones", Icons.Outlined.Notifications) { navController.navigate(Routes.NOTIFICATIONS) })
        if (isOwner) add(MoreStudioItem("Usuarios", Icons.Outlined.PeopleOutline) { navController.navigate(Routes.USERS) })
        if (canUseCloudStorage) add(MoreStudioItem("Biblioteca remota", Icons.Outlined.CloudQueue) { navController.navigate(Routes.REMOTE_LIBRARY) })
        add(MoreStudioItem("Gemas", Icons.Outlined.Diamond) { navController.navigate(Routes.GEMS) })
        add(MoreStudioItem("Ajustes", Icons.Outlined.Settings) { navController.navigate(Routes.SETTINGS) })
    }
    CreatorHomeTheme {
        MoreStudioContent(items)
    }
}

// Las 4 pantallas que cuelgan de "Más" no tienen bottom bar propia para
// volver — sin esto, la única forma de salir era el back del sistema
// (gesto/botón), nada dentro de la app. Un TopAppBar con flecha de volver es
// el patrón estándar de Android para una pantalla de "detalle" así.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            content()
        }
    }
}

private fun NavHostController.openVideoDetail(selection: VideoStatsSelection) {
    val values = mapOf("platform" to selection.platform, "platformId" to selection.platformId, "fileId" to selection.fileId, "fileName" to selection.fileName, "origin" to selection.origin)
    navigate(Routes.VIDEO_DETAIL + values.filterValues { !it.isNullOrBlank() }.entries.joinToString(prefix = "?", separator = "&") { "${it.key}=${Uri.encode(it.value)}" })
}
