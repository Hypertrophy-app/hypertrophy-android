package app.hypertrophy.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.hypertrophy.R
import app.hypertrophy.core.designsystem.component.PhoenixIgnitionButton
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors
import app.hypertrophy.core.designsystem.theme.PhoenixMonoTextStyle
import app.hypertrophy.feature.coach.CoachViewModel

data class TabItem(val route: String, val label: String, val icon: ImageVector)

@Composable
fun MainScaffold(
    currentRoute: String,
    onTabSelected: (String) -> Unit,
    onQuickWorkout: () -> Unit,
    onStartScheduled: (String) -> Unit,
    onHostJoinSquad: () -> Unit,
    showBottomBar: Boolean = true,
    timerViewModel: RestTimerHudViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val timer by timerViewModel.state.collectAsStateWithLifecycle()
    var fabExpanded by remember { mutableStateOf(false) }

    BackHandler(enabled = showBottomBar && fabExpanded) {
        fabExpanded = false
    }

    val selectTab: (String) -> Unit = { route ->
        fabExpanded = false
        onTabSelected(route)
    }

    Scaffold(
        topBar = {
            // The coach draws its own full-screen rest surface; a second HUD in
            // the scaffold top bar would duplicate the countdown and shift it.
            if (timer.isActive && showBottomBar) {
                RestTimerHud(
                    remainingSeconds = timer.remainingSeconds,
                    progress = timer.progress,
                    onAddTime = timerViewModel::addTime,
                    onSkip = timerViewModel::skip,
                )
            }
        },
        bottomBar = {
            if (showBottomBar) {
                BottomAppBar(
                    containerColor = colors.surface,
                    actions = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val tabs = listOf(
                                TabItem("today", stringResource(R.string.nav_today), Icons.Filled.Home),
                                TabItem("workouts", stringResource(R.string.nav_workouts), Icons.AutoMirrored.Filled.List),
                            )
                            tabs.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentRoute == tab.route,
                                    onClick = { selectTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            // The start button lives in the middle slot instead of
                            // leaving the centre of the bottom bar empty.
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                FloatingActionButton(
                                    onClick = { fabExpanded = !fabExpanded },
                                    containerColor = colors.crimsonPrimary,
                                ) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = stringResource(R.string.nav_start),
                                        tint = colors.onCrimson,
                                    )
                                }
                            }
                            val tabs2 = listOf(
                                TabItem("squad", stringResource(R.string.nav_squad), Icons.Filled.Star),
                                TabItem("you", stringResource(R.string.nav_you), Icons.Filled.Person),
                            )
                            tabs2.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentRoute == tab.route,
                                    onClick = { selectTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            content()
            AnimatedVisibility(
                visible = showBottomBar && fabExpanded,
                enter = slideInVertically(initialOffsetY = { it / 4 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 4 }) + fadeOut(),
                label = "start-menu",
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clickable(onClickLabel = stringResource(R.string.nav_dismiss_start_menu)) {
                            fabExpanded = false
                        },
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PhoenixIgnitionButton(
                        text = stringResource(R.string.nav_start_scheduled),
                        onClick = {
                            fabExpanded = false
                            // The sentinel resolves the first incomplete
                            // non-rest session for the current day.
                            onStartScheduled(CoachViewModel.TODAY_SENTINEL)
                        },
                    )
                    PhoenixIgnitionButton(
                        text = stringResource(R.string.nav_quick_workout),
                        onClick = { fabExpanded = false; onQuickWorkout() },
                    )
                    PhoenixIgnitionButton(
                        text = stringResource(R.string.nav_host_join_squad),
                        onClick = { fabExpanded = false; onHostJoinSquad() },
                    )
                }
            }
        }
    }
}

@Composable
private fun RestTimerHud(
    remainingSeconds: Int,
    progress: Float,
    onAddTime: () -> Unit,
    onSkip: () -> Unit,
) {
    val colors = LocalPhoenixColors.current
    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60
    val label = stringResource(R.string.rest_timer_label, minutes, seconds)
    val description = stringResource(R.string.rest_timer_content_description, minutes, seconds)

    Card(
        colors = CardDefaults.cardColors(containerColor = colors.elevated),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .semantics { contentDescription = description },
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = PhoenixMonoTextStyle,
                    color = colors.textGold,
                )
                Spacer(modifier = Modifier.weight(1f))
                TextButton(
                    onClick = onAddTime,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(stringResource(R.string.rest_timer_add), color = colors.textPrimary)
                }
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(stringResource(R.string.rest_timer_skip), color = colors.formErrorCrimson)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(colors.surface)
                    .semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            progress.coerceIn(0f, 1f),
                            0f..1f,
                        )
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(colors.emberOrange),
                )
            }
        }
    }
}
