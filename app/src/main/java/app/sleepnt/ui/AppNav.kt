package app.sleepnt.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.sleepnt.model.GameId
import app.sleepnt.ui.about.AboutScreen
import app.sleepnt.ui.arcade.GamesScreen
import app.sleepnt.ui.arcade.PlayScreen
import app.sleepnt.ui.arcade.SurvivorsOptionsScreen
import app.sleepnt.ui.edit.AlarmEditScreen
import app.sleepnt.ui.history.HistoryScreen
import app.sleepnt.ui.list.AlarmListScreen
import app.sleepnt.ui.missions.MissionsScreen
import app.sleepnt.ui.settings.AppearanceScreen
import app.sleepnt.ui.settings.ReliabilityScreen
import app.sleepnt.ui.settings.SettingsScreen

/** The five destinations along the bottom of the app. */
enum class Tab(val route: String, val title: String, val icon: ImageVector) {
    ALARMS("alarms", "Alarms", Icons.Default.Alarm),
    MISSIONS("missions", "Missions", Icons.Default.Checklist),
    GAMES("games", "Games", Icons.Default.SportsEsports),
    HISTORY("history", "History", Icons.Default.History),
    SETTINGS("settings", "Settings", Icons.Default.Settings),
}

object Routes {
    const val EDIT = "edit/{id}?unlocked={unlocked}"
    const val PLAY = "play/{game}?goal={goal}&speed={speed}&variant={variant}&character={character}"
    const val SETTINGS_RELIABILITY = "settings/reliability"
    const val SETTINGS_APPEARANCE = "settings/appearance"
    const val SETTINGS_ABOUT = "settings/about"
    const val SURVIVORS = "games/survivors"

    /** id 0 = new alarm; id -1 = edit the template that new alarms start from. */
    fun edit(id: Long, unlocked: Boolean = false) = "edit/$id?unlocked=$unlocked"
    fun play(game: GameId, goal: Int = game.goalDefault, speed: Int = 3, variant: Int = 0, character: String = "nora") =
        "play/${game.name}?goal=$goal&speed=$speed&variant=$variant&character=$character"
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val current: Tab? = Tab.values().firstOrNull { route == it.route || (it == Tab.SETTINGS && route.startsWith("settings")) }

    Column(Modifier.fillMaxSize()) {
        NavHost(nav, startDestination = Tab.ALARMS.route, modifier = Modifier.weight(1f)) {
            composable(Tab.ALARMS.route) {
                AlarmListScreen(
                    onEdit = { id, unlocked -> nav.navigate(Routes.edit(id, unlocked)) },
                    onOpenReliability = { nav.navigate(Routes.SETTINGS_RELIABILITY) },
                )
            }
            composable(Tab.MISSIONS.route) { MissionsScreen() }
            composable(Tab.GAMES.route) {
                GamesScreen(
                    onPlay = { nav.navigate(Routes.play(it)) },
                    onSurvivorsOptions = { nav.navigate(Routes.SURVIVORS) },
                )
            }
            composable(Tab.HISTORY.route) { HistoryScreen() }
            composable(Tab.SETTINGS.route) {
                SettingsScreen(
                    onReliability = { nav.navigate(Routes.SETTINGS_RELIABILITY) },
                    onAppearance = { nav.navigate(Routes.SETTINGS_APPEARANCE) },
                    onDefaults = { nav.navigate(Routes.edit(-1)) },
                    onAbout = { nav.navigate(Routes.SETTINGS_ABOUT) },
                )
            }
            composable(Routes.SETTINGS_RELIABILITY) { ReliabilityScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.SETTINGS_APPEARANCE) { AppearanceScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.SETTINGS_ABOUT) { AboutScreen(onBack = { nav.popBackStack() }) }
            composable(
                Routes.EDIT,
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("unlocked") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { AlarmEditScreen(onClose = { nav.popBackStack() }) }
            composable(Routes.SURVIVORS) {
                SurvivorsOptionsScreen(
                    onBack = { nav.popBackStack() },
                    onStart = { goal, speed, stage, character -> nav.navigate(Routes.play(GameId.SURVIVORS, goal, speed, stage, character)) },
                )
            }
            composable(
                Routes.PLAY,
                arguments = listOf(
                    navArgument("game") { type = NavType.StringType },
                    navArgument("goal") { type = NavType.IntType; defaultValue = 10 },
                    navArgument("speed") { type = NavType.IntType; defaultValue = 3 },
                    navArgument("variant") { type = NavType.IntType; defaultValue = 0 },
                    navArgument("character") { type = NavType.StringType; defaultValue = "nora" },
                ),
            ) { entry ->
                val a = entry.arguments!!
                val game = runCatching { GameId.valueOf(a.getString("game").orEmpty()) }.getOrDefault(GameId.WHACK)
                PlayScreen(game, a.getInt("goal"), a.getInt("speed"), a.getInt("variant"), a.getString("character") ?: "nora", onBack = { nav.popBackStack() })
            }
        }
        if (current != null) {
            NavigationBar {
                Tab.values().forEach { tab ->
                    NavigationBarItem(
                        selected = tab == current,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.title) },
                        label = { Text(tab.title) },
                    )
                }
            }
        }
    }
}
