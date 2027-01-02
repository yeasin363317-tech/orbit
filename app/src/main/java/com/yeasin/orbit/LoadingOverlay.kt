package com.yeasin.orbit

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * Branded cover shown over an account WebView until its first paint.
 * Offers a way out when loading is slow, and a retry when it fails.
 */
class LoadingOverlay(
    context: Context,
    logo: View,
    private val accountName: String,
    private val onRetry: () -> Unit
) : FrameLayout(context) {
    private val amber = Color.parseColor("#F2B544")
    private val status = TextView(context)
    private val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val action = Button(context)
    private var failed = false
    private val slow = Runnable {
        if (!failed) {
            status.text = "Still loading $accountName. The network or site is slow."
            showAction("Show page anyway") { dismiss() }
        }
    }

    init {
        setBackgroundColor(Color.parseColor("#0E1116"))
        isClickable = true // block touches on the half-loaded page
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(32), 0, dp(32), 0)
        }
        col.addView(logo)
        status.apply {
            textSize = 15f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#EDF1F5"))
            setPadding(0, dp(18), 0, dp(16))
        }
        col.addView(status)
        bar.max = 100
        bar.progressTintList = ColorStateList.valueOf(amber)
        bar.progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#1F2631"))
        col.addView(bar, LinearLayout.LayoutParams(dp(180), dp(6)))
        action.apply {
            isAllCaps = false; textSize = 15f; setTextColor(amber)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1F2631")); cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(20), 0, dp(20), 0)
            visibility = View.GONE
        }
        col.addView(action, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
            .apply { topMargin = dp(20) })
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        startLoading()
    }

    fun setProgress(value: Int) { bar.progress = value }

    fun showError() {
        failed = true
        removeCallbacks(slow)
        status.text = "Could not load $accountName. Check your connection."
        bar.visibility = View.INVISIBLE
        showAction("Retry") { startLoading(); onRetry() }
    }

    fun dismiss() {
        removeCallbacks(slow)
        isClickable = false
        OrbitMotion.fadeOut(context, this) { (parent as? ViewGroup)?.removeView(this) }
    }

    private fun startLoading() {
        failed = false
        status.text = "Opening $accountName"
        bar.progress = 0
        bar.visibility = View.VISIBLE
        action.visibility = View.GONE
        removeCallbacks(slow)
        postDelayed(slow, 15000)
    }

    private fun showAction(label: String, onClick: () -> Unit) {
        action.text = label
        action.setOnClickListener { onClick() }
        action.visibility = View.VISIBLE
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
