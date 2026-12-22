package me.lakitu.musescore

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.view.KeyEvent
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.qtproject.qt.android.bindings.QtActivity
import org.qtproject.qt.android.QtAndroidContext
import java.io.File

/**
 * The only Activity that starts the Qt runtime and with it the MuseScore
 * engine. The score canvas is rendered by the engine; the bars around it are
 * native views laid over the Qt view.
 */
class ScoreActivity : QtActivity(), EngineBridge.Listener {
    companion object {
        const val EXTRA_NATIVE_SHELL = "mscore_native_shell"
        const val EXTRA_OPEN_PATH = "mscore_open_path"
        const val EXTRA_OPEN_CLOUD_URL = "mscore_open_cloud_url"
        const val EXTRA_NEW_INSTRUMENTS = "mscore_new_instruments"
        const val EXTRA_CLOUD_SIGNIN = "mscore_cloud_signin"
        const val EXTRA_CLOUD_SIGNOUT = "mscore_cloud_signout"
        const val TRANSPORT_HEIGHT_DP = 44
        const val NOTE_PAD_HEIGHT_DP = 88

        @Volatile
        var current: ScoreActivity? = null
    }

    private var titleView: TextView? = null
    private var overlay: FrameLayout? = null
    private var openPath: String? = null
    private var currentTitle = ""
    private var palette = Ui.ScorePalette(0, 0, 0, 0)
    private var chromeDark = false
    private var notePad: LinearLayout? = null
    private var bottomBar: LinearLayout? = null
    private var playButton: ImageButton? = null
    private var noteInputButton: ImageButton? = null
    private var noteInputActive = false
    private var playing = false
    private var panelOpen = false
    private var insetTopPx = 0
    private var insetBottomPx = 0
    private var cloudLoginOverlay: FrameLayout? = null
    private var loginWeb: WebView? = null
    private var cloudSigninPending = false
    private var cloudSignOutPending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        QtAndroidContext.set(this)
        super.onCreate(savedInstanceState)
        EngineBridge.loadLibraries()
        openPath = intent.getStringExtra(EXTRA_OPEN_PATH)
        currentTitle = openPath?.let { File(it).nameWithoutExtension }.orEmpty()
        chromeDark = NativeSettings.isDark(this)
        palette = Ui.scorePalette(this)
        current = this
        EngineBridge.setListener(this)
        addNativeChrome()
        updateBottomInset()
        applySystemBarIcons()
        if (intent.getBooleanExtra(EXTRA_CLOUD_SIGNIN, false)) {
            beginCloudSignIn()
        } else if (intent.getBooleanExtra(EXTRA_CLOUD_SIGNOUT, false)) {
            beginCloudSignOut()
        }
    }

    override fun onResume() {
        super.onResume()
        // The engine callbacks belong to whichever Activity is in front;
        // taking the slot here keeps them ours while the score (or the
        // login web view over it) is the visible one.
        EngineBridge.setListener(this)
        applySystemBarIcons()
        val dark = NativeSettings.isDark(this)
        if (dark != chromeDark) {
            chromeDark = dark
            palette = Ui.scorePalette(this)
            rebuildChrome()
        }
    }

    private fun rebuildChrome() {
        val old = overlay
        (old?.parent as? ViewGroup)?.removeView(old)
        overlay = null
        addNativeChrome()
        notePad?.visibility = if (noteInputActive) View.VISIBLE else View.GONE
        updateNoteInputButton()
        updateChromeVisibility()
    }

    override fun onDestroy() {
        if (current === this) {
            current = null
        }
        EngineBridge.clearListener(this)
        EngineBridge.shutdown()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (cloudLoginOverlay?.parent != null) {
            dismissCloudLoginAndReturn()
            return
        }
        if (panelOpen) {
            EngineBridge.closePanel()
            return
        }
        goHome()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // The Qt Activity forwards back to Qt before onBackPressed, so the
        // native shell has to take the key first (unless the IME is open).
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            if (cloudLoginOverlay?.parent != null) {
                dismissCloudLoginAndReturn()
                return true
            }
            if (panelOpen) {
                EngineBridge.closePanel()
                return true
            }
            val content = findViewById<View>(android.R.id.content)
            val insets = androidx.core.view.ViewCompat.getRootWindowInsets(content)
            val imeVisible = insets?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
            if (!imeVisible) {
                goHome()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onTitleChanged(title: String) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            val view = titleView ?: return@runOnUiThread
            if (title.isNotEmpty()) {
                currentTitle = title
                view.text = title
                openPath?.let { RecentScores.touch(this, it, title) }
            }
        }
    }

    override fun onNoteInputChanged(active: Boolean) {
        runOnUiThread {
            noteInputActive = active
            notePad?.visibility = if (active) View.VISIBLE else View.GONE
            updateNoteInputButton()
            updateBottomInset()
        }
    }

    // ---- EngineBridge.Listener: the account state matters on the home
    // ---- screen, in the cloud score list, and while the login web view is
    // ---- open over the score screen.
    override fun onUserAuthorized(userName: String) {
        runOnUiThread {
            getSharedPreferences("cloud", MODE_PRIVATE).edit().putString("userName", userName).apply()
            // The flow finishes when the account state reaches what it asked
            // for. The state pushes that accompany a cloud command (the
            // subscription's initial push) carry the pre-flow state and must
            // not close the login web view.
            val finished = (cloudSigninPending && userName.isNotEmpty()) ||
                           (cloudSignOutPending && userName.isEmpty())
            if (finished) {
                dismissCloudLogin()
                goHome()
            }
        }
    }

    override fun onCloudScores(scoresJson: String) = Unit

    override fun onCloudOpenUrl(url: String): Boolean {
        val web = loginWeb ?: return false
        runOnUiThread { web.loadUrl(url) }
        return true
    }

    override fun onPanelOpened(opened: Boolean) {
        runOnUiThread {
            panelOpen = opened
            updateChromeVisibility()
        }
    }

    override fun onScoreSaved(path: String) {
        runOnUiThread {
            openPath = path
            val name = File(path).nameWithoutExtension
            RecentScores.touch(this, path, name)
            val view = titleView
            if (view != null && view.text.isNullOrEmpty()) {
                view.text = name
            }
        }
    }

    override fun onBackgroundScoreSaved(path: String) {
        runOnUiThread {
            RecentScores.touch(this, path, File(path).nameWithoutExtension)
        }
    }

    override fun onNativeDialogRequested(kind: String, pageCode: String, subPageCode: String, ctxId: Int) {
        runOnUiThread {
            android.util.Log.i("MSDLG", "activity request kind=" + kind + " finishing=" + isFinishing + " destroyed=" + isDestroyed)
            if (isFinishing || isDestroyed) return@runOnUiThread
            val target = when (kind) {
                "style" -> EditStyleActivity::class.java
                "page" -> PageSettingsActivity::class.java
                "staff" -> StaffPropertiesActivity::class.java
                else -> return@runOnUiThread
            }
            startActivity(
                Intent(this, target)
                    .putExtra(NativeFormActivity.EXTRA_PAGE, pageCode)
                    .putExtra(NativeFormActivity.EXTRA_SUB_PAGE, subPageCode)
                    .putExtra(NativeFormActivity.EXTRA_CTX, ctxId),
            )
        }
    }

    /** Called by HomeActivity when this engine session is reused for another score. */
    fun loadScore(path: String?, instruments: List<String>?) {
        // A sheet left open from the previous score belongs to that score's
        // editing session; start the next one with the bottom bars visible.
        EngineBridge.closePanel()
        EngineBridge.notifyViewRefit()
        openPath = path
        currentTitle = path?.let { File(it).nameWithoutExtension }.orEmpty()
        playing = false
        playButton?.setImageResource(R.drawable.ic_play_arrow)
        titleView?.text = currentTitle
        if (!instruments.isNullOrEmpty()) {
            EngineBridge.newScore(instruments.joinToString("\n"))
        } else if (!path.isNullOrEmpty()) {
            EngineBridge.openScore(path)
        }
    }

    /** Starts the OAuth sign-in: the web view over the score canvas renders
     *  the authorization page (the device may have no browser to receive it).
     *  Called from the home account dialog and from the cold-start extra. */
    fun beginCloudSignIn() {
        EngineBridge.setListener(this)
        cloudSigninPending = true
        cloudSignOutPending = false
        showCloudLoginOverlay()
        postCloudCommandWhenReady { EngineBridge.cloudSignIn() }
    }

    /** Ends the OAuth session without any web view involved. */
    fun beginCloudSignOut() {
        EngineBridge.setListener(this)
        cloudSignOutPending = true
        cloudSigninPending = false
        postCloudCommandWhenReady { EngineBridge.cloudSignOut() }
    }

    /** Called by CloudScoresActivity when the engine session is reused. */
    fun loadCloudScore(scoreId: Int, displayName: String) {
        EngineBridge.cloudOpenScore(scoreId, displayName)
    }

    /**
     * The cloud commands are queued onto the Qt loop, which only runs once
     * the engine has fully started (the native entry runs after the first
     * layout pass). Poll until the engine reports ready, then issue the
     * command.
     */
    private fun postCloudCommandWhenReady(block: () -> Unit) {
        var attempt = 0
        fun tryPost() {
            if (EngineBridge.cloudEngineReady()) {
                block()
            } else if (attempt++ < 200) {
                window.decorView.postDelayed({ tryPost() }, 50)
            } else {
                android.util.Log.w("ScoreActivity", "engine never became ready; cloud command dropped")
            }
        }
        tryPost()
    }

    /** The full-screen web view that renders the OAuth authorization page
     *  over the score canvas. */
    private fun showCloudLoginOverlay() {
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        if (cloudLoginOverlay?.parent != null) {
            return // already showing
        }
        val context = this
        val ov = FrameLayout(context).apply {
            setBackgroundColor(Ui.color(context, R.color.surface))
        }
        cloudLoginOverlay = ov

        val header = Ui.header(context, getString(R.string.cloud_sign_in), onBack = { dismissCloudLoginAndReturn() })
        ov.addView(header, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP,
        ))

        val web = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
        }
        loginWeb = web
        ov.addView(web, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ).apply { topMargin = dp(56) })

        content.addView(ov, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        ))
        Ui.applySystemBarInsets(ov)
    }

    private fun dismissCloudLogin() {
        cloudSigninPending = false
        cloudSignOutPending = false
        (cloudLoginOverlay?.parent as? ViewGroup)?.removeView(cloudLoginOverlay)
        cloudLoginOverlay = null
        loginWeb?.destroy()
        loginWeb = null
    }

    /** Closes the login overlay and returns to the home screen it was
     *  started from. A score session open behind the overlay stays on
     *  screen; without one the QML home page would be exposed, which is
     *  not where sign-in was initiated. */
    private fun dismissCloudLoginAndReturn() {
        dismissCloudLogin()
        if (openPath.isNullOrEmpty()) {
            goHome()
        }
    }

    /**
     * The engine lives as long as this Activity. Going home reorders the
     * task instead of finishing here, so the Qt runtime is not torn down
     * (QtActivity.onDestroy exits the whole process by design).
     */
    private fun goHome() {
        startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun updateBottomInset() {
        val density = resources.displayMetrics.density
        val systemBottom = insetBottomPx / density
        val total = if (panelOpen) {
            systemBottom
        } else {
            TRANSPORT_HEIGHT_DP + (if (noteInputActive) NOTE_PAD_HEIGHT_DP else 0) + systemBottom
        }
        EngineBridge.setBottomInsetDp(total.toFloat())
    }

    private fun applySystemBarIcons() {
        val content = findViewById<View>(android.R.id.content) ?: return
        Ui.applySystemBarIcons(window, content, chromeDark)
    }

    private fun updateChromeVisibility() {
        bottomBar?.visibility = if (panelOpen) View.GONE else View.VISIBLE
        updateBottomInset()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun updateNoteInputButton() {
        val button = noteInputButton ?: return
        if (noteInputActive) {
            button.setBackgroundColor(palette.selectedBg)
            button.imageTintList = android.content.res.ColorStateList.valueOf(palette.onSurface)
        } else {
            button.background = null
            button.imageTintList = android.content.res.ColorStateList.valueOf(palette.onSurface)
        }
    }

    private fun addNativeChrome() {
        val context = this
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        val overlay = FrameLayout(context).apply { isClickable = false }
        this.overlay = overlay
        val barHeight = dp(46)

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(palette.surface)
            setPadding(dp(4), 0, dp(4), 0)
        }

        val back = ImageButton(context).apply {
            setImageResource(R.drawable.ic_arrow_back)
            imageTintList = android.content.res.ColorStateList.valueOf(palette.onSurface)
            background = null
            contentDescription = getString(R.string.back)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            val pad = dp(9)
            setPadding(pad, pad, pad, pad)
            setOnClickListener { goHome() }
        }
        bar.addView(back, LinearLayout.LayoutParams(dp(42), dp(42)))

        val title = TextView(context).apply {
            setTextColor(palette.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            text = currentTitle.ifEmpty { openPath?.let { File(it).nameWithoutExtension }.orEmpty() }
        }
        bar.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(6)
            rightMargin = dp(4)
        })
        titleView = title

        bar.addView(chromeButton(context, R.drawable.ic_undo, getString(R.string.undo)) {
            EngineBridge.dispatchCommand("command://notation/undo")
        })
        bar.addView(chromeButton(context, R.drawable.ic_redo, getString(R.string.redo)) {
            EngineBridge.dispatchCommand("command://notation/redo")
        })
        bar.addView(chromeButton(context, R.drawable.ic_more_vert, getString(R.string.more)) {
            showMenu(it)
        })

        val divider = View(context).apply { setBackgroundColor(palette.stroke) }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, barHeight - dp(1)))
            addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
        }
        overlay.addView(header, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, barHeight, Gravity.TOP))

        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.surface)
        }
        bottomBar = bottom
        notePad = buildNotePad(context)
        bottom.addView(notePad, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(NOTE_PAD_HEIGHT_DP)))
        bottom.addView(buildTransport(context), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(TRANSPORT_HEIGHT_DP)))
        overlay.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        bottom.visibility = if (panelOpen) View.GONE else View.VISIBLE

        // Edge-to-edge (Android 15+ for this target): the window reaches under
        // the status and navigation bars, so the bars are padded inside the
        // system ones; the QML canvas gets the same top inset. On older
        // systems the decor has already taken those margins and the listener
        // reports zeros, which leaves every number as it was. An edge-to-edge
        // window also stops shrinking for the soft keyboard, so the keyboard
        // inset moves the transport bar up and shortens the canvas the same
        // way adjustResize used to.
        ViewCompat.setOnApplyWindowInsetsListener(overlay) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime(),
            )
            val density = resources.displayMetrics.density
            insetTopPx = bars.top
            insetBottomPx = bars.bottom
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            EngineBridge.setTopInsetDp(bars.top / density)
            EngineBridge.setLeftInsetDp(bars.left / density)
            EngineBridge.setRightInsetDp(bars.right / density)
            updateBottomInset()
            insets
        }

        content.addView(overlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        ViewCompat.requestApplyInsets(overlay)
    }

    private fun chromeButton(
        context: ScoreActivity,
        iconRes: Int,
        description: String,
        onClick: (View) -> Unit,
    ): ImageButton {
        val pad = dp(9)
        return ImageButton(context).apply {
            setImageResource(iconRes)
            imageTintList = android.content.res.ColorStateList.valueOf(palette.onSurface)
            background = null
            contentDescription = description
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            setOnClickListener { onClick(it) }
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        }
    }

    private fun transportButton(
        context: ScoreActivity,
        iconRes: Int,
        description: String,
        onClick: () -> Unit,
    ): ImageButton {
        val pad = dp(10)
        return ImageButton(context).apply {
            setImageResource(iconRes)
            imageTintList = android.content.res.ColorStateList.valueOf(palette.onSurface)
            background = null
            contentDescription = description
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(42))
        }
    }

    private fun buildTransport(context: ScoreActivity): LinearLayout {
        val outer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(View(context).apply { setBackgroundColor(palette.stroke) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(4), 0)
        }
        row.addView(transportButton(context, R.drawable.ic_skip_previous, getString(R.string.rewind)) {
            EngineBridge.dispatchCommand("command://playback/rewind")
        })
        playButton = transportButton(context, R.drawable.ic_play_arrow, getString(R.string.play)) {
            togglePlayback()
        }
        row.addView(playButton)
        row.addView(transportButton(context, R.drawable.ic_repeat, getString(R.string.loop)) {
            EngineBridge.dispatchCommand("command://playback/loop-toggle")
        })
        row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        noteInputButton = transportButton(context, R.drawable.ic_edit, getString(R.string.note_input)) {
            EngineBridge.dispatchCommand("command://notation/toggle-note-input/default")
        }
        row.addView(noteInputButton)
        outer.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(TRANSPORT_HEIGHT_DP - 1)))
        updateNoteInputButton()
        return outer
    }

    private fun togglePlayback() {
        playing = !playing
        playButton?.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow)
        playButton?.contentDescription = getString(if (playing) R.string.pause else R.string.play)
        EngineBridge.dispatchCommand("command://playback/play-toggle")
    }

    private fun buildNotePad(context: ScoreActivity): LinearLayout {
        val outer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(View(context).apply { setBackgroundColor(palette.stroke) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        val pitchRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for (letter in listOf("c", "d", "e", "f", "g", "a", "b")) {
            pitchRow.addView(padButton(context, letter.uppercase(), dp(36), dp(40), letter.uppercase()) {
                EngineBridge.dispatchCommand("command://notation/add-note/next-chord/$letter")
            })
        }
        pitchRow.addView(padButton(context, "R", dp(36), dp(40), getString(R.string.rest)) {
            EngineBridge.dispatchCommand("command://notation/enter-rest")
        })
        content.addView(pitchRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)))

        val scroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
        val commandRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val commands = listOf(
            PadButton("", getString(R.string.note_whole), "command://notation/set-duration/whole", R.drawable.ic_note_whole),
            PadButton("", getString(R.string.note_half), "command://notation/set-duration/half", R.drawable.ic_note_half),
            PadButton("", getString(R.string.note_quarter), "command://notation/set-duration/quarter", R.drawable.ic_note_quarter),
            PadButton("", getString(R.string.note_eighth), "command://notation/set-duration/eighth", R.drawable.ic_note_eighth),
            PadButton("", getString(R.string.note_16th), "command://notation/set-duration/16th", R.drawable.ic_note_16th),
            PadButton("", getString(R.string.note_32nd), "command://notation/set-duration/32nd", R.drawable.ic_note_32nd),
            PadButton("·", "·", "command://notation/toggle-dots/1"),
            PadButton("", getString(R.string.rest), "command://notation/toggle-rest", R.drawable.ic_rest_quarter),
            PadButton("♭♭", "♭♭", "command://notation/toggle-flat2"),
            PadButton("♭", "♭", "command://notation/toggle-flat"),
            PadButton("♮", "♮", "command://notation/toggle-natural"),
            PadButton("♯", "♯", "command://notation/toggle-sharp"),
            PadButton("♯♯", "♯♯", "command://notation/toggle-sharp2"),
            PadButton("‿", "‿", "command://notation/toggle-tie"),
            PadButton("⌒", "⌒", "command://notation/add-slur"),
        )
        for (cmd in commands) {
            val view: View = if (cmd.iconRes != 0) {
                padIcon(context, cmd.iconRes, dp(40), dp(40), cmd.description) {
                    EngineBridge.dispatchCommand(cmd.command)
                }
            } else {
                padButton(context, cmd.label, dp(40), dp(40), cmd.description) {
                    EngineBridge.dispatchCommand(cmd.command)
                }
            }
            commandRow.addView(view)
        }
        scroll.addView(commandRow)
        content.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)).apply {
            topMargin = dp(2)
        })
        outer.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(NOTE_PAD_HEIGHT_DP - 1)))
        outer.visibility = if (noteInputActive) View.VISIBLE else View.GONE
        return outer
    }

    private data class PadButton(
        val label: String,
        val description: String,
        val command: String,
        val iconRes: Int = 0,
    )

    private fun padIcon(
        context: ScoreActivity,
        iconRes: Int,
        widthPx: Int,
        heightPx: Int,
        description: String,
        onClick: () -> Unit,
    ): ImageView {
        return ImageView(context).apply {
            setImageResource(iconRes)
            imageTintList = android.content.res.ColorStateList.valueOf(palette.onSurface)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(3), dp(3), dp(3), dp(3))
            contentDescription = description
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                setBackgroundResource(tv.resourceId)
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(widthPx, heightPx)
        }
    }

    private fun padButton(
        context: ScoreActivity,
        label: String,
        widthPx: Int,
        heightPx: Int,
        description: String,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = label
            contentDescription = description
            gravity = Gravity.CENTER
            setTextColor(palette.onSurface)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                setBackgroundResource(tv.resourceId)
            }
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(widthPx, heightPx)
        }
    }

    private fun showMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, R.string.save)
        menu.menu.add(0, 2, 1, R.string.save_as)
        menu.menu.add(0, 3, 2, R.string.export)
        menu.menu.add(0, 4, 3, R.string.append_measure)
        menu.menu.add(0, 5, 4, R.string.tie)
        menu.menu.add(0, 6, 5, R.string.slur)
        menu.menu.add(0, 7, 6, R.string.zoom_fit)
        menu.menu.add(0, 8, 7, R.string.zoom_in)
        menu.menu.add(0, 9, 8, R.string.zoom_out)
        menu.menu.add(0, 10, 9, R.string.palettes)
        menu.menu.add(0, 11, 10, R.string.properties)
        menu.menu.add(0, 12, 11, R.string.layout)
        menu.menu.add(0, 13, 12, R.string.preferences)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> EngineBridge.saveScore("")
                2 -> EngineBridge.dispatchCommand("command://project/save-as")
                3 -> EngineBridge.dispatchCommand("command://project/export")
                4 -> EngineBridge.dispatchCommand("command://notation/append-measure")
                5 -> EngineBridge.dispatchCommand("command://notation/toggle-tie")
                6 -> EngineBridge.dispatchCommand("command://notation/add-slur")
                7 -> EngineBridge.dispatchCommand("command://notation/view/zoom-to-whole-page")
                8 -> EngineBridge.dispatchCommand("command://notation/view/zoom-in")
                9 -> EngineBridge.dispatchCommand("command://notation/view/zoom-out")
                10 -> EngineBridge.openPanel(0)
                11 -> EngineBridge.openPanel(1)
                12 -> EngineBridge.openPanel(2)
                13 -> startActivity(Intent(this@ScoreActivity, SettingsActivity::class.java))
            }
            true
        }
        menu.show()
    }
}
