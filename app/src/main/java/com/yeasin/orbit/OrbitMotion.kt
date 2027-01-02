package com.yeasin.orbit

import android.content.Context
import android.provider.Settings
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator

/**
 * Orbit motion system.
 * Design: Claude (external AI design pass, 2027-01-01) — timings, easing curves
 * and reduced-motion rules from claude-design/OrbitMotion.kt, adapted from
 * Compose to Android Views for this build.
 *
 * Screen: 220ms (170ms low-end) · Account switch: 220ms (160ms low-end)
 * Sheet/dialog/list/streaming follow the same curve family.
 */
object OrbitMotion {
    // Claude easing curves
    val easeOut = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    val easeInOut = PathInterpolator(0.65f, 0f, 0.35f, 1f)
    val decelerate = DecelerateInterpolator()

    fun reducedMotion(context: Context): Boolean =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    fun isLowEnd(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        return am.isLowRamDevice || Runtime.getRuntime().availableProcessors() <= 4
    }

    fun screenMs(context: Context) = if (isLowEnd(context)) 170L else 220L
    fun switchMs(context: Context) = if (isLowEnd(context)) 160L else 220L

    /** Screen enter: slide 8% + fade, Claude curve. No-op when reduced motion. */
    fun enterScreen(context: Context, view: View, forward: Boolean) {
        if (reducedMotion(context)) { view.alpha = 1f; view.translationX = 0f; return }
        val w = context.resources.displayMetrics.widthPixels.toFloat()
        view.translationX = if (forward) w * 0.08f else -w * 0.08f
        view.alpha = 0f
        view.animate().translationX(0f).alpha(1f)
            .setDuration(screenMs(context)).setInterpolator(easeOut).start()
    }

    fun exitScreen(context: Context, view: View, onDone: () -> Unit) {
        if (reducedMotion(context)) { onDone(); return }
        view.animate().alpha(0f).setDuration(screenMs(context) * 3 / 4)
            .setInterpolator(easeInOut).withEndAction(onDone).start()
    }

    /** Account switch: container cross-slide, lighter than a screen change. */
    fun switchAccount(context: Context, container: View) {
        if (reducedMotion(context)) { container.alpha = 1f; container.translationX = 0f; return }
        container.alpha = 0f
        container.translationX = 24f * context.resources.displayMetrics.density
        container.animate().alpha(1f).translationX(0f)
            .setDuration(switchMs(context)).setInterpolator(easeOut).start()
    }

    /** Loading overlay exit: fade on the account-switch timing. */
    fun fadeOut(context: Context, view: View, onDone: () -> Unit) {
        if (reducedMotion(context)) { onDone(); return }
        view.animate().alpha(0f).setDuration(switchMs(context))
            .setInterpolator(easeInOut).withEndAction(onDone).start()
    }

    /** List item appear: fade + small rise, staggered by index (capped). */
    fun appearItem(context: Context, view: View, index: Int) {
        if (reducedMotion(context)) return
        view.alpha = 0f
        view.translationY = 14f * context.resources.displayMetrics.density
        view.animate().alpha(1f).translationY(0f)
            .setStartDelay((index.coerceAtMost(8) * 28).toLong())
            .setDuration(screenMs(context)).setInterpolator(easeOut).start()
    }
}
