package app.philosophyreader.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItemColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.philosophyreader.AppContainer
import app.philosophyreader.reader.ReaderScreen
import app.philosophyreader.ui.concept.ConceptScreen
import app.philosophyreader.ui.history.HistoryScreen
import app.philosophyreader.ui.home.HomeScreen
import app.philosophyreader.ui.library.LibraryScreen
import app.philosophyreader.ui.notebook.NotebookScreen
import app.philosophyreader.ui.search.SearchScreen
import app.philosophyreader.ui.settings.SettingsScreen
import app.philosophyreader.ui.theme.PhilTheme
import kotlin.reflect.KClass

private data class Tab(val route: Route, val cls: KClass<*>, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Route.Home, Route.Home::class, "Home", Icons.Outlined.Home),
    Tab(Route.Search, Route.Search::class, "Search", Icons.Outlined.Search),
    Tab(Route.Library, Route.Library::class, "Library", Icons.Outlined.Bookmarks),
    Tab(Route.Notebook, Route.Notebook::class, "Notebook", Icons.AutoMirrored.Outlined.MenuBook),
)

/** Navigation helpers handed to every screen. */
class Nav(private val go: (Route) -> Unit, val back: () -> Unit) {
    fun open(r: Route) = go(r)
    fun entry(slug: String, sectionId: String = "", annotationId: String = "", anchor: String = "") =
        go(Route.Reader(slug, sectionId = sectionId, annotationId = annotationId, anchor = anchor))
}

@Composable
fun AppRoot(container: AppContainer, deepLinkSlug: String?, onDeepLinkHandled: () -> Unit) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val dest = backStack?.destination
    val onTab = tabs.any { t -> dest?.hasRoute(t.cls) == true }
    val adaptive = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
    val c = PhilTheme.colors
    val navigator = Nav(go = { nav.navigate(it) }, back = { if (!nav.popBackStack()) Unit })

    LaunchedEffect(deepLinkSlug) {
        if (deepLinkSlug != null) { navigator.entry(deepLinkSlug); onDeepLinkHandled() }
    }

    val itemColors = NavigationSuiteItemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            selectedIconColor = c.accent, selectedTextColor = c.accent, indicatorColor = c.accentSoft,
            unselectedIconColor = c.ink3, unselectedTextColor = c.ink3,
        ),
        navigationRailItemColors = NavigationRailItemDefaults.colors(
            selectedIconColor = c.accent, selectedTextColor = c.accent, indicatorColor = c.accentSoft,
            unselectedIconColor = c.ink3, unselectedTextColor = c.ink3,
        ),
        navigationDrawerItemColors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(),
    )

    NavigationSuiteScaffold(
        layoutType = if (onTab) adaptive else NavigationSuiteType.None,
        navigationSuiteColors = NavigationSuiteDefaults.colors(
            navigationBarContainerColor = c.bg, navigationRailContainerColor = c.bg,
        ),
        containerColor = c.bg,
        navigationSuiteItems = {
            tabs.forEach { t ->
                item(
                    selected = dest?.hasRoute(t.cls) == true,
                    onClick = {
                        nav.navigate(t.route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = { Icon(t.icon, contentDescription = null) },
                    label = { Text(t.label, style = MaterialTheme.typography.labelMedium) },
                    colors = itemColors,
                )
            }
        },
    ) {
        NavHost(
            navController = nav,
            startDestination = Route.Home,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn() }, exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() }, popExitTransition = { fadeOut() },
        ) {
            composable<Route.Home> { HomeScreen(container, navigator) }
            composable<Route.Search> { SearchScreen(container, navigator) }
            composable<Route.Library> { LibraryScreen(container, navigator) }
            composable<Route.Notebook> { NotebookScreen(container, navigator) }
            composable<Route.Settings> { SettingsScreen(container, navigator) }
            composable<Route.History> { HistoryScreen(container, navigator) }
            composable<Route.Concept> { ConceptScreen(container, navigator, it.toRoute<Route.Concept>().id) }
            composable<Route.Reader>(
                enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
            ) { ReaderScreen(container, navigator, it.toRoute()) }
        }
    }
}
