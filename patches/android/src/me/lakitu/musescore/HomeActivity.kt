package me.lakitu.musescore

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import java.io.File
import java.io.FileOutputStream
import org.qtproject.qt.android.QtAndroidContext

class HomeActivity : AppCompatActivity(), EngineBridge.Listener {
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private val scores = ArrayList<RecentScore>()
    private val adapter = RecentAdapter()

    @Volatile
    private var cloudUser = ""

    private val openDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importAndOpen(uri)
        }
    }

    private val pickInstruments = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val ids = result.data?.getStringArrayListExtra(InstrumentPickerActivity.EXTRA_RESULT)
            if (!ids.isNullOrEmpty()) {
                startNewScore(ids)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        QtAndroidContext.set(this)
        NativeSettings.applyNightMode(this)
        super.onCreate(savedInstanceState)

        val context = this
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.color(context, R.color.surface))
        }
        root.addView(
            Ui.header(
                context,
                getString(R.string.app_name),
                trailing = listOf(
                    Ui.iconButton(context, R.drawable.ic_account, getString(R.string.cloud_account)) {
                        showAccountDialog()
                    },
                    Ui.iconButton(context, R.drawable.ic_settings, getString(R.string.settings)) {
                        startActivity(Intent(context, SettingsActivity::class.java))
                    },
                ),
            ),
        )

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), 0)
        }
        body.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)

        val section = TextView(context).apply {
            text = getString(R.string.recent_scores)
            setTextColor(Ui.color(context, R.color.on_surface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(0, Ui.dp(context, 4), 0, Ui.dp(context, 8))
        }
        body.addView(section)

        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val newButton = Ui.button(context, getString(R.string.new_score)).apply {
            setOnClickListener { pickInstruments.launch(Intent(context, InstrumentPickerActivity::class.java)) }
        }
        val openButton = Ui.button(context, getString(R.string.open_score)).apply {
            setOnClickListener { openDocument.launch(arrayOf("*/*")) }
        }
        actions.addView(newButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = Ui.dp(context, 8)
        })
        actions.addView(openButton, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(actions)

        val content = FrameLayout(context)
        content.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        list = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@HomeActivity.adapter
        }
        content.addView(list, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        empty = TextView(context).apply {
            text = getString(R.string.no_recent_scores)
            gravity = Gravity.CENTER
            setTextColor(Ui.color(context, R.color.on_surface_variant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }
        content.addView(empty, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        body.addView(content)
        root.addView(body)

        setContentView(root)
        Ui.applySystemBarInsets(root)
        Ui.applySystemBarIcons(window, root, NativeSettings.isDark(this))
    }

    override fun onResume() {
        super.onResume()
        EngineBridge.setListener(this)
        if (EngineBridge.librariesLoaded()) {
            EngineBridge.cloudRefreshAccount()
            cloudUser = EngineBridge.cloudUserName() ?: ""
        } else {
            cloudUser = getSharedPreferences("cloud", MODE_PRIVATE)
                .getString("userName", "").orEmpty()
        }
        refresh()
    }

    private fun refresh() {
        scores.clear()
        scores.addAll(RecentScores.list(this))
        adapter.notifyDataSetChanged()
        if (::empty.isInitialized) {
            empty.visibility = if (scores.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun openScore(path: String, title: String) {
        RecentScores.touch(this, path, title)
        showScore(path, null)
    }

    private fun startNewScore(instruments: List<String>) {
        showScore(null, instruments)
    }

    private fun showScore(path: String?, instruments: List<String>?) {
        val active = ScoreActivity.current
        if (active != null && !active.isDestroyed) {
            active.loadScore(path, instruments)
            startActivity(Intent(this, ScoreActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            return
        }
        val intent = Intent(this, ScoreActivity::class.java)
            .putExtra(ScoreActivity.EXTRA_NATIVE_SHELL, "1")
        if (instruments != null) {
            intent.putExtra(ScoreActivity.EXTRA_NEW_INSTRUMENTS, instruments.joinToString("\n"))
        } else {
            intent.putExtra(ScoreActivity.EXTRA_OPEN_PATH, path)
        }
        startActivity(intent)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Back from the home screen leaves the app; the Qt Activity in the
        // stack is removed with the task, so there is nothing to keep alive.
        finishAndRemoveTask()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            android.os.Process.killProcess(android.os.Process.myPid())
        }, 200)
    }

    private fun showAccountDialog() {
        val context = this
        if (cloudUser.isEmpty()) {
            AlertDialog.Builder(context)
                .setTitle(R.string.cloud_account)
                .setMessage(R.string.cloud_sign_in_prompt)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.cloud_sign_in) { _, _ ->
                    // The OAuth page needs the engine's Qt loop: reuse a live
                    // engine session (its web view renders the page) or start
                    // one with the sign-in extra.
                    val active = ScoreActivity.current
                    if (active != null && !active.isDestroyed) {
                        active.beginCloudSignIn()
                        startActivity(Intent(context, ScoreActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    } else {
                        startActivity(Intent(context, ScoreActivity::class.java)
                            .putExtra(ScoreActivity.EXTRA_NATIVE_SHELL, "1")
                            .putExtra(ScoreActivity.EXTRA_CLOUD_SIGNIN, true))
                    }
                }
                .show()
        } else {
            AlertDialog.Builder(context)
                .setTitle(R.string.cloud_account)
                .setMessage(getString(R.string.cloud_signed_in_as, cloudUser))
                .setNegativeButton(R.string.cloud_sign_out) { _, _ ->
                    val active = ScoreActivity.current
                    if (active != null && !active.isDestroyed) {
                        active.beginCloudSignOut()
                        startActivity(Intent(context, ScoreActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    } else {
                        startActivity(Intent(context, ScoreActivity::class.java)
                            .putExtra(ScoreActivity.EXTRA_NATIVE_SHELL, "1")
                            .putExtra(ScoreActivity.EXTRA_CLOUD_SIGNOUT, true))
                    }
                }
                .setPositiveButton(R.string.cloud_scores) { _, _ ->
                    // The list load is queued onto the engine's Qt loop, so
                    // keep a live engine session right below the (translucent)
                    // list: reorder it to the front, or start one.
                    val active = ScoreActivity.current
                    if (active != null && !active.isDestroyed) {
                        startActivity(Intent(context, ScoreActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    } else {
                        startActivity(Intent(context, ScoreActivity::class.java)
                            .putExtra(ScoreActivity.EXTRA_NATIVE_SHELL, "1"))
                    }
                    startActivity(Intent(context, CloudScoresActivity::class.java))
                }
                .show()
        }
    }

    // ---- EngineBridge.Listener: the home screen only follows the account
    // ---- state. The other callbacks belong to ScoreActivity while it is the
    // ---- front Activity; it takes the single listener slot when it opens.
    override fun onTitleChanged(title: String) = Unit
    override fun onNoteInputChanged(active: Boolean) = Unit
    override fun onScoreSaved(path: String) = Unit
    override fun onBackgroundScoreSaved(path: String) = Unit
    override fun onPanelOpened(opened: Boolean) = Unit
    override fun onNativeDialogRequested(kind: String, pageCode: String, subPageCode: String, ctxId: Int) = Unit
    override fun onUserAuthorized(userName: String) {
        cloudUser = userName
        getSharedPreferences("cloud", MODE_PRIVATE).edit().putString("userName", userName).apply()
    }
    override fun onCloudScores(scoresJson: String) = Unit

    private fun importAndOpen(uri: Uri) {
        val context = this
        val displayName = queryDisplayName(uri) ?: "score.mscz"
        val safeName = displayName.replace('/', '_').replace('\\', '_')
        val dir = File(context.filesDir, "scores").apply { mkdirs() }
        // .mscx scores are directory containers in MuseScore 4: saving one
        // writes helper files next to it, so keep each in its own folder.
        val destination = if (safeName.endsWith(".mscx", ignoreCase = true)) {
            val folder = File(dir, safeName.removeSuffix(".mscx").ifEmpty { "score" }).apply { mkdirs() }
            File(folder, safeName)
        } else {
            File(dir, safeName)
        }
        Thread {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destination).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("cannot open $uri")
                runOnUiThread {
                    openScore(destination.absolutePath, destination.nameWithoutExtension)
                }
            } catch (e: Throwable) {
                android.util.Log.e("HomeActivity", "import failed: $uri", e)
                runOnUiThread {
                    Toast.makeText(context, R.string.import_failed, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun queryDisplayName(uri: Uri): String? {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        return cursor.getString(index)
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return null
    }

    private inner class RecentAdapter : RecyclerView.Adapter<RecentAdapter.Holder>() {
        inner class Holder(val root: LinearLayout, val title: TextView, val subtitle: TextView) :
            RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val context = parent.context
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.dp(context, 8), Ui.dp(context, 12), Ui.dp(context, 8), Ui.dp(context, 12))
                isClickable = true
                isFocusable = true
                val tv = TypedValue()
                if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                    setBackgroundResource(tv.resourceId)
                }
            }
            val title = TextView(context).apply {
                setTextColor(Ui.color(context, R.color.on_surface))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val subtitle = TextView(context).apply {
                setTextColor(Ui.color(context, R.color.on_surface_variant))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setPadding(0, Ui.dp(context, 2), 0, 0)
            }
            row.addView(title)
            row.addView(subtitle)
            return Holder(row, title, subtitle)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = scores[position]
            holder.title.text = item.title
            holder.subtitle.text = item.path
            holder.root.setOnClickListener {
                if (position < scores.size) {
                    openScore(item.path, item.title)
                }
            }
            holder.root.setOnLongClickListener {
                AlertDialog.Builder(this@HomeActivity)
                    .setTitle(R.string.remove_score_title)
                    .setMessage(R.string.remove_score_message)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.remove) { _, _ ->
                        RecentScores.remove(this@HomeActivity, item.path)
                        refresh()
                    }
                    .show()
                true
            }
        }

        override fun getItemCount(): Int = scores.size
    }
}
