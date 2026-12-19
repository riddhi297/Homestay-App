package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.Guest
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.ui.screens.AddVisitScreen
import com.example.ui.screens.DirectoryScreen
import com.example.ui.screens.GuestProfileScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val ADD_VISIT = "add_visit"
    const val DIRECTORY = "directory"
    const val SETTINGS = "settings"
    const val GUEST_PROFILE = "guest_profile/{guestId}"
    fun guestProfile(guestId: String) = "guest_profile/$guestId"
}

private data class NavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

@Composable
fun MainAppShell(
    viewModel: HomestayViewModel,
    onLanguageSelected: (AppLanguage) -> Unit,
    onSignOut: () -> Unit
) {
    val strings = LocalAppStrings.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val snackbarHostState = remember { SnackbarHostState() }

    var preselectedGuestForVisit by remember { mutableStateOf<Guest?>(null) }

    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        if (!uiState.isLoading && uiState.guests.isNotEmpty()) {
            uiState.errorMessage?.let { msg ->
                snackbarHostState.showSnackbar(msg)
                viewModel.clearError()
            }
        }
    }

    val destinations = remember(strings) {
        listOf(
            NavDestination(Routes.HOME, strings.navHome, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
            NavDestination(Routes.SEARCH, strings.navSearch, Icons.Rounded.Search, Icons.Outlined.Search, "nav_search"),
            NavDestination(Routes.ADD_VISIT, strings.navAddVisit, Icons.Rounded.AddCircle, Icons.Outlined.AddCircleOutline, "nav_add_visit"),
            NavDestination(Routes.DIRECTORY, strings.navDirectory, Icons.Rounded.Groups, Icons.Outlined.Groups, "nav_directory"),
            NavDestination(Routes.SETTINGS, strings.navSettings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
        )
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && currentRoute?.startsWith("guest_profile") != true) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (dest.route == Routes.ADD_VISIT) {
                                        preselectedGuestForVisit = null
                                    }
                                    navigateTopLevel(dest.route)
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (dest.route == Routes.ADD_VISIT) {
                                        preselectedGuestForVisit = null
                                    }
                                    navigateTopLevel(dest.route)
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                modifier = Modifier.testTag(dest.tag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    if (uiState.isLoading && uiState.homestay == null) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = strings.loadingText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (uiState.homestay == null && uiState.errorMessage != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = uiState.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { viewModel.bootstrap() }) {
                                Text(strings.retry)
                            }
                        }
                    } else {
                        NavHost(
                            navController = navController,
                            startDestination = Routes.HOME,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 760.dp)
                        ) {
                            composable(Routes.HOME) {
                                HomeScreen(
                                    uiState = uiState,
                                    onSearchClick = { navigateTopLevel(Routes.SEARCH) },
                                    onAddVisitClick = {
                                        preselectedGuestForVisit = null
                                        navigateTopLevel(Routes.ADD_VISIT)
                                    },
                                    onOpenDirectoryClick = { navigateTopLevel(Routes.DIRECTORY) },
                                    onOpenGuestProfile = { guestId ->
                                        navController.navigate(Routes.guestProfile(guestId))
                                    },
                                    onLoadDemoData = { viewModel.loadDemoData(strings.demoLoadedMsg) }
                                )
                            }

                            composable(Routes.SEARCH) {
                                SearchScreen(
                                    uiState = uiState,
                                    onQueryChange = viewModel::updateSearchQuery,
                                    onFilterChange = viewModel::updateSearchFilter,
                                    onOpenGuestProfile = { guestId ->
                                        navController.navigate(Routes.guestProfile(guestId))
                                    }
                                )
                            }

                            composable(Routes.ADD_VISIT) {
                                AddVisitScreen(
                                    uiState = uiState,
                                    preselectedGuest = preselectedGuestForVisit,
                                    onClearPreselectedGuest = { preselectedGuestForVisit = null },
                                    onCheckDuplicates = viewModel::checkDuplicates,
                                    onDismissDuplicates = viewModel::dismissDuplicates,
                                    onSaveNewGuestAndVisit = viewModel::saveNewGuestAndVisit,
                                    onSaveVisitForExistingGuest = viewModel::saveVisitForExistingGuest,
                                    onViewSavedProfile = { guestId ->
                                        preselectedGuestForVisit = null
                                        navController.navigate(Routes.guestProfile(guestId))
                                    }
                                )
                            }

                            composable(Routes.DIRECTORY) {
                                DirectoryScreen(
                                    uiState = uiState,
                                    onQueryChange = viewModel::updateDirectoryQuery,
                                    onCityFilterChange = viewModel::updateDirectoryCityFilter,
                                    onYearFilterChange = viewModel::updateDirectoryYearFilter,
                                    onRecordFilterChange = viewModel::updateDirectoryRecordFilter,
                                    onSortChange = viewModel::updateDirectorySort,
                                    onOpenGuestProfile = { guestId ->
                                        navController.navigate(Routes.guestProfile(guestId))
                                    },
                                    onUpdateGuest = viewModel::updateGuestDetails
                                )
                            }

                            composable(Routes.SETTINGS) {
                                SettingsScreen(
                                    uiState = uiState,
                                    currentUserId = viewModel.currentUserId,
                                    onLanguageSelected = { lang ->
                                        onLanguageSelected(lang)
                                        viewModel.setLanguage(lang)
                                    },
                                    onUpdateHomestayName = viewModel::updateHomestayName,
                                    onAddFamilyEmail = viewModel::addFamilyEmail,
                                    onRemoveFamilyEmail = viewModel::removeFamilyEmail,
                                    onImportRiddhiRecords = {
                                        viewModel.importBundledRiddhiRecords(strings.importSuccessMsg)
                                    },
                                    onImportCsvUri = { uri ->
                                        viewModel.importCsvUri(
                                            uri = uri,
                                            emptyErrorMessage = strings.importEmptyError,
                                            readingErrorMessage = strings.importReadingError,
                                            successFormatter = strings.importSuccessMsg
                                        )
                                    },
                                    onLoadDemoData = { viewModel.loadDemoData(strings.demoLoadedMsg) },
                                    onClearDemoData = { viewModel.clearDemoData(strings.demoClearedMsg) },
                                    onSignOut = onSignOut
                                )
                            }

                            composable(
                                route = Routes.GUEST_PROFILE,
                                arguments = listOf(navArgument("guestId") { type = NavType.StringType })
                            ) { entry ->
                                val guestId = entry.arguments?.getString("guestId").orEmpty()
                                val guest = uiState.guests.firstOrNull { it.id == guestId }
                                val guestVisits = uiState.visitsByGuestId[guestId].orEmpty()
                                GuestProfileScreen(
                                    guest = guest,
                                    visits = guestVisits,
                                    onBack = { navController.popBackStack() },
                                    onAddVisitForGuest = { target ->
                                        preselectedGuestForVisit = target
                                        navigateTopLevel(Routes.ADD_VISIT)
                                    },
                                    onUpdateGuest = viewModel::updateGuestDetails,
                                    onDeleteGuest = { target ->
                                        viewModel.deleteGuest(target) {
                                            navController.popBackStack()
                                        }
                                    },
                                    onUpdateVisit = viewModel::updateVisit,
                                    onDeleteVisit = viewModel::deleteVisit
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
