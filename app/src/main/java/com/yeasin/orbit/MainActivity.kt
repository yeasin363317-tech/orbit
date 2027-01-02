package com.yeasin.orbit

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.WebResourceError
import android.view.animation.DecelerateInterpolator
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class Provider(val id: String, val name: String, val url: String, val color: Int, val letter: String, val logoRes: Int = 0)
data class Account(val id: String, var name: String, val providerId: String, val url: String)

class MainActivity : Activity() {
    private val bg = Color.parseColor("#0E1116")
    private val surface = Color.parseColor("#171C24")
    private val surface2 = Color.parseColor("#1F2631")
    private val ink = Color.parseColor("#EDF1F5")
    private val muted = Color.parseColor("#9AA7B4")
    private val amber = Color.parseColor("#F2B544")
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout
    private var screen = "home"
    private var currentAccountId: String? = null
    private val webViews = LinkedHashMap<String, WebView>()
    private var pendingExportPass: String? = null
    private var pendingImportPass: String? = null
    private var unlocked = false
    private val paintedIds = HashSet<String>()
    private val failedIds = HashSet<String>()
    private var overlay: LoadingOverlay? = null
    private var overlayAccountId: String? = null

    private val providers = listOf(
        Provider("muse", "Muse", "https://www.meta.ai", Color.parseColor("#7AA7E8"), "M", R.drawable.logo_muse),
        Provider("chatgpt", "ChatGPT", "https://chatgpt.com", Color.parseColor("#10A37F"), "G", R.drawable.logo_chatgpt),
        Provider("gemini", "Gemini", "https://gemini.google.com", Color.parseColor("#4D6BFE"), "Ge", R.drawable.logo_gemini),
        Provider("claude", "Claude", "https://claude.ai", Color.parseColor("#D97757"), "C", R.drawable.logo_claude),
        Provider("deepseek", "DeepSeek", "https://chat.deepseek.com", Color.parseColor("#4D6BFE"), "D", R.drawable.logo_deepseek),
        Provider("grok", "Grok", "https://grok.com", Color.parseColor("#E8E8E8"), "X", R.drawable.logo_grok),
        Provider("perplexity", "Perplexity", "https://www.perplexity.ai", Color.parseColor("#4CC38A"), "P", R.drawable.logo_perplexity),
        Provider("custom", "Custom site", "", amber, "+")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this).apply { setBackgroundColor(bg) }
        setContentView(root)
        applySystemBarInsets()
        if (pinHash() != null && !unlocked) showPinLock() else showHome()
    }

    /**
     * Android 15+ draws apps edge to edge and ignores statusBarColor. Padding the one root view
     * keeps every screen clear of the status bar, cutout, navigation bar and keyboard, and the
     * root's dark background shows behind the system bars.
     */
    private fun applySystemBarInsets() {
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                @Suppress("DEPRECATION")
                insets.consumeSystemWindowInsets()
            }
        }
    }

    // ---------- storage ----------
    private fun prefs() = getSharedPreferences("orbit", Context.MODE_PRIVATE)
    private fun accounts(): MutableList<Account> {
        val raw = prefs().getString("accounts", "[]") ?: "[]"
        val arr = JSONArray(raw); val out = mutableListOf<Account>()
        for (i in 0 until arr.length()) { val o = arr.getJSONObject(i)
            out.add(Account(o.getString("id"), o.getString("name"), o.getString("provider"), o.getString("url"))) }
        return out
    }
    private fun saveAccounts(list: List<Account>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("provider", it.providerId).put("url", it.url)) }
        prefs().edit().putString("accounts", arr.toString()).apply()
    }
    private fun providerOf(a: Account) = providers.firstOrNull { it.id == a.providerId } ?: providers.last()

    // ---------- ui helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun tv(s: String, size: Float, color: Int = ink, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(16).toFloat() }
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }
    private fun iconBtn(res: Int, desc: String, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(res); contentDescription = desc; setBackgroundColor(Color.TRANSPARENT)
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)); setOnClickListener { onClick() }
    }
    private fun avatar(p: Provider, size: Int = 48): View {
        val frame = FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(surface2) }
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        }
        if (p.logoRes != 0) {
            frame.addView(ImageView(this).apply {
                setImageResource(p.logoRes)
                val pad = dp(size / 5); setPadding(pad, pad, pad, pad)
                layoutParams = FrameLayout.LayoutParams(dp(size), dp(size))
            })
        } else {
            frame.addView(TextView(this).apply {
                text = p.letter; textSize = 19f; setTextColor(amber); gravity = Gravity.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                layoutParams = FrameLayout.LayoutParams(dp(size), dp(size))
            })
        }
        return frame
    }
    private fun primaryBtn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; setTextColor(Color.BLACK); textSize = 16f; isAllCaps = false
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        background = GradientDrawable().apply { setColor(amber); cornerRadius = dp(14).toFloat() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54))
        setOnClickListener { onClick() }
    }
    private fun ghostBtn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; setTextColor(ink); textSize = 15f; isAllCaps = false
        background = GradientDrawable().apply { setColor(surface2); cornerRadius = dp(14).toFloat() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50))
        setOnClickListener { onClick() }
    }
    private fun input(hintText: String, password: Boolean = false, multi: Boolean = false, fill: Int = surface) = EditText(this).apply {
        hint = hintText; setHintTextColor(muted); setTextColor(ink); textSize = 16f
        background = GradientDrawable().apply { setColor(fill); cornerRadius = dp(14).toFloat() }
        setPadding(dp(16), dp(14), dp(16), dp(14))
        if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        if (multi) { minLines = 3; gravity = Gravity.TOP }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    private fun spacer(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }

    /** Screen transition: Claude motion system (220/170ms, ease-out curve). */
    private fun show(view: View, name: String, forward: Boolean = true) {
        screen = name
        val old = if (root.childCount > 0) root.getChildAt(0) else null
        root.addView(view)
        OrbitMotion.enterScreen(this, view, forward)
        if (old != null) OrbitMotion.exitScreen(this, old) { root.removeView(old) }
    }
    private fun scrollCol(): Pair<ScrollView, LinearLayout> {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(18), dp(20), dp(28))
        }
        val sv = ScrollView(this).apply { setBackgroundColor(bg); addView(col) }
        return sv to col
    }
    private fun topBar(title: String, subtitle: String, back: (() -> Unit)? = null): LinearLayout {
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (back != null) bar.addView(iconBtn(R.drawable.ic_orbit_back, "Back") { back() })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(tv(title, 26f, ink, true))
        col.addView(tv(subtitle, 13f, muted))
        bar.addView(col)
        return bar
    }
    private fun bottomNav(active: String): LinearLayout {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(surface)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val items = listOf(
            Triple("home", R.drawable.ic_orbit_home, "Home"),
            Triple("broadcast", R.drawable.ic_orbit_broadcast, "Broadcast"),
            Triple("group", R.drawable.ic_orbit_group_chat, "Group"),
            Triple("settings", R.drawable.ic_orbit_settings, "Settings")
        )
        for ((id, icon, label) in items) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                isClickable = true
                setOnClickListener {
                    when (id) { "home" -> showHome(); "broadcast" -> showBroadcast()
                        "group" -> showGroup(); "settings" -> showSettings() }
                }
            }
            val iv = ImageView(this).apply {
                setImageResource(icon); layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
                setColorFilter(if (id == active) amber else muted)
            }
            cell.addView(iv)
            cell.addView(tv(label, 11f, if (id == active) amber else muted, id == active))
            nav.addView(cell)
        }
        return nav
    }
    private fun pageWithNav(active: String, body: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setBackgroundColor(bg)
        addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(bottomNav(active))
    }

    // ---------- streaming text ----------
    /** Progressive text reveal, like AI type streaming, for Orbit's own messages. */
    private fun streamText(target: TextView, full: String, onDone: (() -> Unit)? = null) {
        target.text = ""
        var i = 0
        val step = object : Runnable {
            override fun run() {
                if (i <= full.length) {
                    target.text = full.substring(0, i) + if (i < full.length) "▍" else ""
                    i += 2
                    handler.postDelayed(this, 16)
                } else onDone?.invoke()
            }
        }
        handler.post(step)
    }
    /** Three-dot typing indicator with a gentle bounce. */
    private fun typingDots(): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val dots = (0..2).map {
            View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(amber) }
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { setMargins(dp(3), 0, dp(3), 0) }
            }
        }
        dots.forEachIndexed { idx, d ->
            row.addView(d)
            val anim = android.animation.ObjectAnimator.ofFloat(d, "translationY", 0f, -dp(6).toFloat(), 0f)
            anim.duration = 700; anim.startDelay = idx * 140L
            anim.repeatCount = android.animation.ValueAnimator.INFINITE
            anim.interpolator = DecelerateInterpolator(); anim.start()
        }
        return row
    }

    // ---------- PIN ----------
    private fun pinHash() = prefs().getString("pin_hash", null)
    private fun hashPin(pin: String): String {
        val salt = prefs().getString("pin_salt", null) ?: UUID.randomUUID().toString()
            .also { prefs().edit().putString("pin_salt", it).apply() }
        val digest = MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
    private fun showPinLock() {
        val (sv, col) = scrollCol()
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.addView(spacer(90))
        col.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_orbit)
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76))
        })
        col.addView(spacer(16)); col.addView(tv("Orbit is locked", 24f, ink, true))
        col.addView(tv("Enter your PIN to open your accounts.", 14f, muted))
        col.addView(spacer(24))
        val pin = input("PIN", password = true).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            gravity = Gravity.CENTER
        }
        col.addView(pin); col.addView(spacer(16))
        col.addView(primaryBtn("Unlock") {
            if (hashPin(pin.text.toString()) == pinHash()) { unlocked = true; showHome() }
            else toast("Wrong PIN")
        })
        show(sv, "pin", false)
    }

    // ---------- Home ----------
    private fun showHome() {
        val (sv, col) = scrollCol()
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_orbit)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        })
        val hcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        hcol.addView(tv("Orbit", 28f, ink, true))
        hcol.addView(tv("All your AI, around you", 13f, muted))
        header.addView(hcol)
        col.addView(header); col.addView(spacer(20))

        val list = accounts()
        if (list.isEmpty()) {
            val c = card()
            c.addView(tv("No accounts yet", 18f, ink, true)); c.addView(spacer(6))
            c.addView(tv("Add Muse, ChatGPT, Gemini, Claude and more. Each account signs in on the provider's own page and stays in its own sealed container on this phone only.", 14f, muted))
            col.addView(c); col.addView(spacer(16))
        } else {
            col.addView(tv("Your accounts", 15f, muted, true)); col.addView(spacer(10))
            for (a in list) {
                val p = providerOf(a)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(16).toFloat() }
                    setPadding(dp(14), dp(12), dp(14), dp(12)); isClickable = true
                    setOnClickListener { openAccount(a) }
                    setOnLongClickListener { accountMenu(a); true }
                }
                row.addView(avatar(p))
                val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
                mid.addView(tv(a.name, 17f, ink, true))
                mid.addView(tv(p.name + " · tap to open · long-press for options", 12f, muted))
                row.addView(mid, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                col.addView(row); col.addView(spacer(10))
                OrbitMotion.appearItem(this, row, list.indexOf(a))
            }
        }
        col.addView(primaryBtn("Add account") { showAdd() })
        col.addView(spacer(14))
        val note = card()
        note.addView(tv("Private by design", 15f, ink, true)); note.addView(spacer(4))
        note.addView(tv("No Orbit server. No analytics. Sessions never leave this phone. Backup is an encrypted file you export yourself.", 13f, muted))
        col.addView(note)
        show(pageWithNav("home", sv), "home", false)
    }

    private fun accountMenu(a: Account) {
        AlertDialog.Builder(this).setTitle(a.name)
            .setItems(arrayOf("Rename", "Remove account")) { _, which ->
                if (which == 0) {
                    val et = input("Account name", fill = surface2).apply { setText(a.name) }
                    val box = LinearLayout(this).apply { setPadding(dp(20), dp(12), dp(20), 0); addView(et) }
                    AlertDialog.Builder(this).setTitle("Rename").setView(box)
                        .setPositiveButton("Save") { _, _ ->
                            val list = accounts(); list.firstOrNull { it.id == a.id }?.name = et.text.toString().ifBlank { a.name }
                            saveAccounts(list); showHome()
                        }.setNegativeButton("Cancel", null).show()
                } else {
                    AlertDialog.Builder(this).setTitle("Remove ${a.name}?")
                        .setMessage("The account container and its session on this phone will be deleted.")
                        .setPositiveButton("Remove") { _, _ -> removeAccount(a) }
                        .setNegativeButton("Cancel", null).show()
                }
            }.show()
    }
    private fun removeAccount(a: Account) {
        saveAccounts(accounts().filter { it.id != a.id })
        webViews.remove(a.id)?.let { destroyWebView(a.id, it) }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try { ProfileStore.getInstance().getProfile(a.id)?.let { ProfileStore.getInstance().deleteProfile(a.id) } } catch (_: Exception) {}
        }
        prefs().edit().remove("vault_" + a.id).apply()
        toast("Removed"); showHome()
    }

    // ---------- Add ----------
    private fun showAdd() {
        val (sv, col) = scrollCol()
        col.addView(topBar("Add account", "Sign-in happens on the provider's own page") { showHome() })
        col.addView(spacer(18))
        for (p in providers) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(16).toFloat() }
                setPadding(dp(14), dp(12), dp(14), dp(12)); isClickable = true
                setOnClickListener { addAccountFlow(p) }
            }
            row.addView(avatar(p))
            val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
            mid.addView(tv(p.name, 17f, ink, true))
            mid.addView(tv(if (p.id == "custom") "Any AI site by URL" else p.url.removePrefix("https://"), 12f, muted))
            row.addView(mid)
            col.addView(row); col.addView(spacer(10))
        }
        val note = card()
        note.addView(tv("You sign in on the provider's own page. Orbit never sees your password, and the session stays in this phone's storage only.", 13f, muted))
        col.addView(note)
        show(pageWithNav("home", sv), "add")
    }
    private fun addAccountFlow(p: Provider) {
        val nameEt = input("Name, e.g. ${p.name} 1", fill = surface2)
        val urlEt = input("Site URL, e.g. https://example.com", fill = surface2)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), 0) }
        box.addView(nameEt)
        if (p.id == "custom") { box.addView(spacer(10)); box.addView(urlEt) }
        AlertDialog.Builder(this).setTitle("Add ${p.name}").setView(box)
            .setPositiveButton("Create and sign in") { _, _ ->
                val url = if (p.id == "custom") {
                    var u = urlEt.text.toString().trim()
                    if (!u.startsWith("http")) u = "https://$u"; u
                } else p.url
                val count = accounts().count { it.providerId == p.id } + 1
                val a = Account(UUID.randomUUID().toString(),
                    nameEt.text.toString().ifBlank { "${p.name} $count" }, p.id, url)
                saveAccounts(accounts() + a)
                openAccount(a)
            }.setNegativeButton("Cancel", null).show()
    }

    // ---------- WebView containers ----------
    private fun webViewFor(a: Account): WebView {
        webViews[a.id]?.let { wv ->
            webViews.remove(a.id); webViews[a.id] = wv; return wv
        }
        val wv = WebView(this)
        wv.setBackgroundColor(bg)
        paintedIds.remove(a.id); failedIds.remove(a.id)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
                val store = ProfileStore.getInstance()
                if (store.getProfile(a.id) == null) store.getOrCreateProfile(a.id)
                WebViewCompat.setProfile(wv, a.id)
            } catch (_: Exception) {}
        } else {
            restoreVault(a)
        }
        wv.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true
            setSupportMultipleWindows(false)
            userAgentString = userAgentString.replace("; wv", "")
            mediaPlaybackRequiresUserGesture = false
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageCommitVisible(view: WebView, url: String) = pagePainted(a.id)
            override fun onPageFinished(view: WebView, url: String) = pagePainted(a.id)
            override fun onReceivedError(view: WebView, req: WebResourceRequest, error: WebResourceError) {
                if (!req.isForMainFrame || a.id in paintedIds) return
                failedIds.add(a.id)
                if (overlayAccountId == a.id) overlay?.showError()
            }
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url.toString()
                if (u.startsWith("http://") || u.startsWith("https://")) return false
                return try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))); true } catch (_: Exception) { true }
            }
        }
        wv.loadUrl(a.url)
        webViews[a.id] = wv
        while (webViews.size > 3) {
            val eldest = webViews.entries.first()
            if (eldest.key == a.id) break
            webViews.remove(eldest.key); destroyWebView(eldest.key, eldest.value)
        }
        return wv
    }
    private fun destroyWebView(id: String, wv: WebView) {
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.destroy()
        paintedIds.remove(id); failedIds.remove(id)
    }
    /** First paint reached: remember it and fade the loading overlay away. */
    private fun pagePainted(id: String) {
        if (id in failedIds) return
        paintedIds.add(id)
        if (overlayAccountId == id) {
            overlay?.dismiss()
            overlay = null; overlayAccountId = null
        }
    }
    private fun vaultSave(a: Account) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val cm = CookieManager.getInstance()
        val cookies = cm.getCookie(a.url) ?: ""
        prefs().edit().putString("vault_" + a.id, cookies).apply()
    }
    private fun restoreVault(a: Account) {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null)
        val cookies = prefs().getString("vault_" + a.id, "") ?: ""
        cookies.split(";").map { it.trim() }.filter { it.contains("=") }
            .forEach { cm.setCookie(a.url, it) }
        cm.flush()
    }

    private fun openAccount(a: Account) {
        accounts().firstOrNull { it.id == currentAccountId }?.let { vaultSave(it) }
        currentAccountId = a.id
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        // switcher chips
        val chipScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(12), dp(10), dp(12), dp(10)) }
        chips.addView(iconBtn(R.drawable.ic_orbit_home, "Home") { showHome() })
        for (acc in accounts()) {
            val active = acc.id == a.id
            val chip = TextView(this).apply {
                text = acc.name; textSize = 13f; gravity = Gravity.CENTER
                setTextColor(if (active) Color.BLACK else ink)
                typeface = Typeface.create(Typeface.DEFAULT, if (active) Typeface.BOLD else Typeface.NORMAL)
                background = GradientDrawable().apply {
                    setColor(if (active) amber else surface2); cornerRadius = dp(20).toFloat()
                }
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { setMargins(dp(4), 0, dp(4), 0) }
                isClickable = true
                setOnClickListener { if (acc.id != a.id) openAccount(acc) }
            }
            chips.addView(chip)
        }
        chipScroll.addView(chips)
        page.addView(chipScroll)
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.INVISIBLE
            progressTintList = android.content.res.ColorStateList.valueOf(amber)
        }
        page.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))
        val holder = FrameLayout(this)
        val wv = webViewFor(a)
        (wv.parent as? ViewGroup)?.removeView(wv)
        holder.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                progress.progress = p
                progress.visibility = if (p in 1..99) View.VISIBLE else View.INVISIBLE
                if (overlayAccountId == a.id) overlay?.setProgress(p)
            }
        }
        overlay = null; overlayAccountId = null
        if (a.id !in paintedIds) {
            val loading = LoadingOverlay(this, avatar(providerOf(a), 72), a.name) {
                failedIds.remove(a.id)
                wv.loadUrl(a.url)
            }
            loading.setProgress(wv.progress)
            if (a.id in failedIds) loading.showError()
            holder.addView(loading, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            overlay = loading; overlayAccountId = a.id
        }
        page.addView(holder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        show(page, "chat")
        // account-switch transition: Claude motion (220/160ms)
        OrbitMotion.switchAccount(this, holder)
    }

    // ---------- Broadcast ----------
    private fun showBroadcast() {
        val (sv, col) = scrollCol()
        col.addView(topBar("Broadcast", "One prompt, every account you pick"))
        col.addView(spacer(18))
        val list = accounts()
        if (list.isEmpty()) {
            val c = card(); c.addView(tv("Add an account first, then broadcast a prompt to all of them.", 14f, muted))
            col.addView(c); show(pageWithNav("broadcast", sv), "broadcast"); return
        }
        val prompt = input("Write your prompt once", multi = true)
        col.addView(prompt); col.addView(spacer(14))
        val checks = mutableListOf<Pair<Account, CheckBox>>()
        for (a in list) {
            val cb = CheckBox(this).apply {
                text = a.name + "  ·  " + providerOf(a).name; setTextColor(ink); textSize = 15f
                isChecked = true; buttonTintList = android.content.res.ColorStateList.valueOf(amber)
            }
            checks.add(a to cb); col.addView(cb)
        }
        col.addView(spacer(14))
        val statusCard = card(); statusCard.visibility = View.GONE
        val statusText = tv("", 14f, ink)
        val dots = typingDots()
        statusCard.addView(dots); statusCard.addView(spacer(8)); statusCard.addView(statusText)
        col.addView(statusCard); col.addView(spacer(14))
        col.addView(primaryBtn("Copy prompt and start") {
            val textPrompt = prompt.text.toString().trim()
            if (textPrompt.isEmpty()) { toast("Write a prompt first"); return@primaryBtn }
            val chosen = checks.filter { it.second.isChecked }.map { it.first }
            if (chosen.isEmpty()) { toast("Pick at least one account"); return@primaryBtn }
            copyToClipboard(textPrompt)
            statusCard.visibility = View.VISIBLE
            streamText(statusText,
                "Prompt copied. Orbit opens each account one by one — paste, send, read the reply streaming in that account, then come back and tap Next. No silent automation, so no account gets flagged for bot behaviour.") {
                handler.postDelayed({ broadcastStep(chosen, 0) }, 350)
            }
        })
        col.addView(spacer(10))
        col.addView(tv("Why not fully automatic? Silent automation on consumer AI accounts breaks their terms and can get accounts limited or banned. Open-and-paste keeps you in control.", 12f, muted))
        show(pageWithNav("broadcast", sv), "broadcast")
    }
    private fun broadcastStep(queue: List<Account>, index: Int) {
        if (index >= queue.size) { toast("Broadcast round finished"); showBroadcast(); return }
        val a = queue[index]
        AlertDialog.Builder(this)
            .setTitle("Step ${index + 1} of ${queue.size}: ${a.name}")
            .setMessage("Open ${a.name}, paste the prompt, and send it. The reply streams inside that account like normal.")
            .setPositiveButton("Open ${a.name}") { _, _ ->
                openAccount(a)
                handler.postDelayed({
                    AlertDialog.Builder(this)
                        .setTitle("Done with ${a.name}?")
                        .setMessage("When the reply has finished streaming, continue to the next account.")
                        .setPositiveButton(if (index + 1 < queue.size) "Next account" else "Finish") { _, _ ->
                            broadcastStep(queue, index + 1)
                        }
                        .setNegativeButton("Stay here", null).show()
                }, 600)
            }
            .setNegativeButton("Skip") { _, _ -> broadcastStep(queue, index + 1) }
            .show()
    }

    // ---------- Group / Manager placeholder ----------
    private fun showGroup() {
        val (sv, col) = scrollCol()
        col.addView(topBar("Group", "Accounts working together, with you approving"))
        col.addView(spacer(18))
        val c = card()
        val dots = typingDots(); c.addView(dots); c.addView(spacer(10))
        val msg = tv("", 15f, ink); c.addView(msg)
        col.addView(c); col.addView(spacer(14))
        col.addView(primaryBtn("Use Broadcast for now") { showBroadcast() })
        col.addView(spacer(14))
        val note = card()
        note.addView(tv("Coming next, honestly", 15f, ink, true)); note.addView(spacer(4))
        note.addView(tv("A manager account that splits a task, collects replies and summarises — with every step shown to you before anything is sent. Orbit will not use reverse-engineered private protocols or silent automation, so this arrives as an assisted flow, not a fake one.", 13f, muted))
        col.addView(note)
        show(pageWithNav("group", sv), "group")
        streamText(msg, "Group tasks are being built the safe way: one command, accounts reply in their own containers, a manager summarises, and you approve before anything changes.")
    }

    // ---------- Settings ----------
    private fun showSettings() {
        val (sv, col) = scrollCol()
        col.addView(topBar("Settings", "Local only. Nothing phones home."))
        col.addView(spacer(18))
        val iso = if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE))
            "Sealed profile per account (MULTI_PROFILE supported on this phone)."
        else "Cookie-vault fallback active on this phone's WebView."
        val info = card()
        info.addView(tv("Account isolation", 15f, ink, true)); info.addView(spacer(4))
        info.addView(tv(iso, 13f, muted))
        col.addView(info); col.addView(spacer(14))

        col.addView(tv("PIN lock", 15f, muted, true)); col.addView(spacer(8))
        if (pinHash() == null) {
            val pin = input("New PIN (4+ digits)", password = true).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            col.addView(pin); col.addView(spacer(10))
            col.addView(primaryBtn("Set PIN") {
                if (pin.text.length < 4) toast("PIN needs at least 4 digits")
                else { prefs().edit().putString("pin_hash", hashPin(pin.text.toString())).apply()
                    unlocked = true; toast("PIN set"); showSettings() }
            })
        } else {
            col.addView(ghostBtn("Remove PIN") {
                prefs().edit().remove("pin_hash").apply(); toast("PIN removed"); showSettings()
            })
        }
        col.addView(spacer(20))
        col.addView(tv("Encrypted backup", 15f, muted, true)); col.addView(spacer(8))
        val pass = input("Backup passphrase", password = true)
        col.addView(pass); col.addView(spacer(10))
        col.addView(primaryBtn("Export backup file") {
            if (pass.text.length < 6) toast("Passphrase needs at least 6 characters")
            else {
                pendingExportPass = pass.text.toString()
                val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "application/octet-stream"
                    putExtra(Intent.EXTRA_TITLE, "orbit-backup.orbit")
                }
                startActivityForResult(i, 41)
            }
        })
        col.addView(spacer(10))
        col.addView(ghostBtn("Import backup file") {
            if (pass.text.isEmpty()) toast("Enter the backup passphrase first")
            else {
                pendingImportPass = pass.text.toString()
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
                }
                startActivityForResult(i, 42)
            }
        })
        col.addView(spacer(10))
        col.addView(tv("Backup holds your account list, encrypted with AES-256-GCM. Sessions stay in each container; after import you sign in again on the new phone. That is deliberate — a backup file should never carry live sessions.", 12f, muted))
        col.addView(spacer(20))
        val about = card()
        about.addView(tv("Orbit 0.1.1", 15f, ink, true)); about.addView(spacer(4))
        about.addView(tv("All your AI, around you. No server, no analytics, no telemetry. The only network traffic is the AI sites you open.", 13f, muted))
        col.addView(about)
        show(pageWithNav("settings", sv), "settings")
    }

    // ---------- backup crypto ----------
    private fun deriveKey(pass: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(pass.toCharArray(), salt, 120000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
    private fun encryptBackup(pass: String): ByteArray {
        val plain = JSONObject().put("accounts", JSONArray(prefs().getString("accounts", "[]"))).toString().toByteArray()
        val salt = ByteArray(16); val iv = ByteArray(12)
        SecureRandom().nextBytes(salt); SecureRandom().nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(pass, salt), GCMParameterSpec(128, iv))
        return "ORBIT1".toByteArray() + salt + iv + cipher.doFinal(plain)
    }
    private fun decryptBackup(pass: String, data: ByteArray): Boolean {
        return try {
            if (String(data.copyOfRange(0, 6)) != "ORBIT1") return false
            val salt = data.copyOfRange(6, 22); val iv = data.copyOfRange(22, 34)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(pass, salt), GCMParameterSpec(128, iv))
            val plain = String(cipher.doFinal(data.copyOfRange(34, data.size)))
            val arr = JSONObject(plain).getJSONArray("accounts")
            prefs().edit().putString("accounts", arr.toString()).apply()
            true
        } catch (_: Exception) { false }
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        try {
            if (requestCode == 41 && pendingExportPass != null) {
                contentResolver.openOutputStream(uri)?.use { it.write(encryptBackup(pendingExportPass!!)) }
                toast("Backup exported")
            } else if (requestCode == 42 && pendingImportPass != null) {
                val bytes = contentResolver.openInputStream(uri)?.readBytes() ?: ByteArray(0)
                if (decryptBackup(pendingImportPass!!, bytes)) { toast("Backup imported"); showHome() }
                else toast("Import failed — wrong passphrase or file")
            }
        } catch (e: Exception) { toast("Failed: ${e.message}") }
        pendingExportPass = null; pendingImportPass = null
    }

    private fun copyToClipboard(s: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Orbit prompt", s))
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onBackPressed() {
        if (screen == "chat") {
            val wv = currentAccountId?.let { webViews[it] }
            if (wv != null && wv.canGoBack()) wv.goBack() else showHome()
        } else if (screen != "home" && screen != "pin") showHome()
        else super.onBackPressed()
    }
    override fun onPause() {
        super.onPause()
        accounts().firstOrNull { it.id == currentAccountId }?.let { vaultSave(it) }
        CookieManager.getInstance().flush()
    }
}
