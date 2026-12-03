package app.hypertrophy.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.hypertrophy.R
import app.hypertrophy.auth.AuthGateRoute
import app.hypertrophy.auth.SessionStore
import app.hypertrophy.core.designsystem.component.FireTransitionContainer
import app.hypertrophy.feature.coach.CoachRoute
import app.hypertrophy.feature.profile.ProfileRoute
import app.hypertrophy.feature.profile.ProgressRoute
import app.hypertrophy.feature.squad.GamificationRoute
import app.hypertrophy.feature.squad.SquadRoute
import app.hypertrophy.feature.today.DashboardCollapseSignal
import app.hypertrophy.feature.today.TodayRoute
import app.hypertrophy.feature.workout.ui.WorkoutBuilderRoute
import app.hypertrophy.home.HomeScreen

data class InviteLinkEvent(val code: String?, val id: Long = 0L)

internal fun tabForRoute(route: String?): String = when {
    route == null || route == "today" || route == "home" -> "today"
    route == "builder" -> "workouts"
    route == "squad" || route.startsWith("join/") || route.startsWith("gamification/") -> "squad"
    route == "profile" || route == "progress" -> "you"
    else -> "today"
}

@Composable
fun HypertrophyApp(inviteLink: InviteLinkEvent = InviteLinkEvent(null)) {
    // Clerk is the only sign-in and the only identity. Every surface below
    // scopes its Room reads to the signed-in account id, so a signed-out
    // install can only reach the auth gate.
    val session = SessionStore.session
    val accountLabel = session?.email.orEmpty()

    val navController: NavHostController = rememberNavController()
    val startDestination = remember { if (session == null) "auth" else "today" }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val currentTab = tabForRoute(currentRoute)
    val showChrome = currentRoute?.startsWith("coach") != true && currentRoute != "auth"

    // hypertrophy://join/<CODE> deep links land here from MainActivity. Links
    // that arrive while signed out are carried through the gate by the effect
    // below instead of being pushed underneath the auth screen.
    LaunchedEffect(inviteLink.id) {
        val code = inviteLink.code
        if (session != null && !code.isNullOrBlank()) {
            navController.navigate("join/${code.uppercase()}") {
                launchSingleTop = true
            }
        }
    }

    // Every entry into the coach passes an explicit workout id. A blank id is
    // a quick workout; the today sentinel resolves the first unfinished
    // scheduled session; any other id opens that planned session.
    val openCoach: (String) -> Unit = { workoutId ->
        if (workoutId.isBlank()) {
            navController.navigate("coach")
        } else {
            navController.navigate("coach?workoutId=${Uri.encode(workoutId)}")
        }
    }
    val openAuth: () -> Unit = {
        navController.navigate("auth") { launchSingleTop = true }
    }

    // Clerk reports an active session asynchronously after the code is
    // verified. Leave the gate as soon as that happens, and fall back to the
    // gate whenever the session ends so no training surface stays reachable.
    LaunchedEffect(session, currentRoute) {
        when {
            session == null && currentRoute != "auth" -> navController.navigate("auth") {
                popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                launchSingleTop = true
            }

            session != null && currentRoute == "auth" -> {
                val code = inviteLink.code
                navController.navigate(
                    if (code.isNullOrBlank()) "today" else "join/${code.uppercase()}",
                ) {
                    popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    FireTransitionContainer(transitionKey = backStackEntry?.destination?.route ?: "today") {
        MainScaffold(
            currentRoute = currentTab,
            showBottomBar = showChrome,
            onTabSelected = { tab ->
                val destination = when (tab) {
                    "workouts" -> "builder"
                    "squad" -> "squad"
                    "you" -> "profile"
                    else -> "today"
                }
                navController.navigate(destination) {
                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            onQuickWorkout = {
                // Starting a quick workout leaves the dashboard collapsed, so
                // Today comes back compact instead of four full cards.
                DashboardCollapseSignal.requestCollapse()
                openCoach("")
            },
            onStartScheduled = openCoach,
            onHostJoinSquad = { navController.navigate("squad") { launchSingleTop = true } },
        ) {
        NavHost(navController = navController, startDestination = startDestination) {
            composable("today") {
                TodayRoute(
                    onOpenQuickWorkout = {
                        DashboardCollapseSignal.requestCollapse()
                        openCoach("")
                    },
                    onStartWorkout = openCoach,
                )
            }
            composable("builder") {
                WorkoutBuilderRoute(onStartWorkout = openCoach)
            }
            composable(
                route = "coach?workoutId={workoutId}",
                arguments = listOf(
                    navArgument("workoutId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                CoachRoute(
                    workoutId = entry.arguments?.getString("workoutId"),
                    onBack = { navController.popBackStack() },
                )
            }
            composable("squad") {
                SquadRoute(
                    signedIn = session != null,
                    onSignIn = openAuth,
                    onOpenGamification = { squadId ->
                        navController.navigate("gamification/${Uri.encode(squadId)}") {
                            launchSingleTop = true
                        }
                    },
                    onOpenWorkout = openCoach,
                )
            }
            composable(
                route = "gamification/{squadId}",
                arguments = listOf(navArgument("squadId") { type = NavType.StringType }),
            ) { entry ->
                GamificationRoute(onBack = { navController.popBackStack() })
            }
            composable("profile") {
                ProfileRoute(
                    accountEmail = accountLabel,
                    isSignedIn = session != null,
                    onSignIn = openAuth,
                    onSignOut = { if (session != null) SessionStore.signOut() },
                    onOpenProgress = { navController.navigate("progress") },
                )
            }
            composable("progress") {
                ProgressRoute(onBack = { navController.popBackStack() })
            }
            composable("auth") {
                AuthGateRoute()
            }
            composable("home") {
                HomeScreen(onStartWorkout = { openCoach("") })
            }
            composable(
                route = "join/{code}",
                arguments = listOf(navArgument("code") { type = NavType.StringType }),
            ) { entry ->
                val code = entry.arguments?.getString("code").orEmpty()
                SquadRoute(
                    signedIn = session != null,
                    onSignIn = openAuth,
                    initialInviteCode = code,
                    onOpenGamification = { squadId ->
                        navController.navigate("gamification/${Uri.encode(squadId)}") {
                            launchSingleTop = true
                        }
                    },
                    onOpenWorkout = openCoach,
                )
            }
        }
        }
    }
}
