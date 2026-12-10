package com.filo.filemanager.ui.expressive

import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Computed once at app root ([SiftTheme]) so individual rows & chips never
 * perform Binder/IPC calls into Settings.Global during scroll/recomposition.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

fun computeReducedMotion(context: Context): Boolean {
    return try {
        val resolver = context.contentResolver
        val transitionScale = Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
        val animatorScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val valueAnimatorScale = ValueAnimator.getDurationScale()
        transitionScale == 0f || animatorScale == 0f || valueAnimatorScale == 0f
    } catch (_: Exception) {
        ValueAnimator.getDurationScale() == 0f
    }
}

/**
 * Centralized motion tokens and helpers for the Orion-styled Expressive design system.
 */
object ExpressiveMotion {

    val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val SmoothEasing: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    val SpringSpec: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 500f
    )

    val SpatialSlowSpringSpec: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 420f
    )

    val DpSpringSpec: SpringSpec<Dp> = spring(
        dampingRatio = 0.84f,
        stiffness = 480f
    )

    val IntOffsetSpringSpec: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.88f,
        stiffness = 460f
    )

    val IntSizeSpringSpec: SpringSpec<IntSize> = spring(
        dampingRatio = 0.88f,
        stiffness = 440f
    )

    val FastTween: TweenSpec<Float> = tween(
        durationMillis = 200,
        easing = SmoothEasing
    )

    val FastDpTween: TweenSpec<Dp> = tween(
        durationMillis = 210,
        easing = EmphasizedEasing
    )

    val IntOffsetFastTween: TweenSpec<IntOffset> = tween(
        durationMillis = 220,
        easing = SmoothEasing
    )

    val IntOffsetExitTween: TweenSpec<IntOffset> = tween(
        durationMillis = 195,
        easing = EmphasizedEasing
    )

    val IntSizeFastTween: TweenSpec<IntSize> = tween(
        durationMillis = 220,
        easing = EmphasizedEasing
    )

    val IntSizeExitTween: TweenSpec<IntSize> = tween(
        durationMillis = 190,
        easing = EmphasizedEasing
    )

    val ExpandSizeTween: TweenSpec<IntSize> = tween(
        durationMillis = 220,
        easing = EmphasizedEasing
    )

    val ExpandFadeIn: TweenSpec<Float> = tween(
        durationMillis = 200,
        easing = SmoothEasing
    )

    val CollapseFadeOut: TweenSpec<Float> = tween(
        durationMillis = 175,
        easing = EmphasizedEasing
    )

    val FadeTween: TweenSpec<Float> = tween(
        durationMillis = 180,
        easing = SmoothEasing
    )

    val ExitTween: TweenSpec<Float> = tween(
        durationMillis = 180,
        easing = EmphasizedEasing
    )

    val ColorTween: TweenSpec<Color> = tween(
        durationMillis = 220,
        easing = EmphasizedEasing
    )

    fun folderEnterSpec(): TweenSpec<IntOffset> = tween(
        durationMillis = 230,
        easing = SmoothEasing
    )

    fun folderExitSpec(): TweenSpec<IntOffset> = tween(
        durationMillis = 200,
        easing = EmphasizedEasing
    )

    fun folderFadeInSpec(): TweenSpec<Float> = tween(
        durationMillis = 210,
        easing = SmoothEasing
    )

    fun folderFadeOutSpec(): TweenSpec<Float> = tween(
        durationMillis = 185,
        easing = EmphasizedEasing
    )

    @Composable
    fun isReducedMotion(): Boolean {
        if (LocalInspectionMode.current) return true
        return LocalReducedMotion.current
    }
}

/**
 * Reusable press-scale modifier for tappable elements (cookie buttons, chips, cards, rows).
 * Uses a @Composable modifier factory instead of composed {} to avoid subcomposition overhead.
 */
@Composable
fun Modifier.pressScale(
    pressedScale: Float = 0.96f,
    interactionSource: MutableInteractionSource? = null
): Modifier {
    val reduced = LocalReducedMotion.current
    if (reduced) return this
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val isPressed by source.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = ExpressiveMotion.SpringSpec,
        label = "press_scale"
    )
    return this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}
