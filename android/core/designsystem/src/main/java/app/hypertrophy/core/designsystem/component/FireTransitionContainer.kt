@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.hypertrophy.core.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.hypertrophy.core.designsystem.theme.LocalPhoenixColors

/** Shared element keys used by more than one feature module. */
object PhoenixSharedKeys {
    const val PLAN_TO_WORKOUT = "phoenix-plan-to-workout"
}

/**
 * Composition local exposing the active [SharedTransitionScope] so child
 * composables (workout cards, session screens) can declare shared elements.
 */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** Composition local exposing the active [AnimatedContentScope]. */
val LocalAnimatedContentScope = compositionLocalOf<AnimatedContentScope?> { null }

/**
 * Shared-element morph wrapper. Hosts a [SharedTransitionLayout] and an
 * [AnimatedContent] keyed by navigation state so cards can morph into screens.
 * Every route change also sweeps a short ember veil over the new surface.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun FireTransitionContainer(
    transitionKey: Any,
    content: @Composable () -> Unit,
) {
    SharedTransitionLayout {
        AnimatedContent(
            targetState = transitionKey,
            transitionSpec = {
                (
                    fadeIn(tween(320)) +
                        slideInHorizontally(initialOffsetX = { it / 12 }) +
                        scaleIn(initialScale = 0.97f)
                    ) togetherWith (
                    fadeOut(tween(200)) +
                        slideOutHorizontally(targetOffsetX = { -it / 16 }) +
                        scaleOut(targetScale = 1.02f)
                    )
            },
            label = "fire-transition",
        ) {
            val animatedScope = this
            CompositionLocalProvider(
                LocalSharedTransitionScope provides this@SharedTransitionLayout,
                LocalAnimatedContentScope provides animatedScope,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    content()
                    PhoenixFireVeil()
                }
            }
        }
    }
}

/** Short, theme-aware ember sweep that fades as a new route settles. */
@Composable
private fun PhoenixFireVeil() {
    val colors = LocalPhoenixColors.current
    val veil = remember { Animatable(0.16f) }
    LaunchedEffect(veil) {
        veil.animateTo(0f, tween(durationMillis = 480, easing = FastOutSlowInEasing))
    }
    val alpha by veil.asState()
    if (alpha > 0.001f) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(
                        colors.emberOrange.copy(alpha = alpha),
                        colors.solarGold.copy(alpha = alpha * 0.35f),
                        colors.emberOrange.copy(alpha = 0f),
                    ),
                    startY = 0f,
                    endY = size.height * 0.55f,
                ),
            )
        }
    }
}

/** Applies a shared-element morph when the composable is inside [FireTransitionContainer]. */
@Composable
fun Modifier.sharedFireElement(key: String): Modifier {
    val sharedScope = LocalSharedTransitionScope.current
    val animatedScope = LocalAnimatedContentScope.current
    return if (sharedScope != null && animatedScope != null) {
        with(sharedScope) {
            this@sharedFireElement.sharedElement(
                rememberSharedContentState(key = key),
                animatedVisibilityScope = animatedScope,
            )
        }
    } else {
        this
    }
}
