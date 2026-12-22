package me.lakitu.musescore

import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.addCallback
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject
import org.qtproject.qt.android.QtAndroidContext

/**
 * Lists the scores stored on the signed-in MuseScore.com account. Opening an
 * entry hands its id to the engine, which downloads the score and opens it
 * (the same open-score scenario the desktop cloud tab uses).
 */
class CloudScoresActivity : AppCompatActivity(), EngineBridge.Listener {
    private data class CloudScore(val id: Int, val title: String, val modified: String, val size: Long)

    private lateinit var list: RecyclerView
    private lateinit var empty: TextView
    private val scores = ArrayList<CloudScore>()
    private val adapter = CloudAdapter()
    //! NOTE The account-info push that accompanies engine startup arrives
    //! empty while the token is still being read; remember the first real
    //! user name so an empty push afterwards means an actual sign-out.
    private var signedInUser = ""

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
                getString(R.string.cloud_scores),
                onBack = { goHomeAndFinish() },
            ),
        )

        val content = FrameLayout(context)
        content.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        list = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@CloudScoresActivity.adapter
        }
        content.addView(
            list,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        empty = TextView(context).apply {
            text = getString(R.string.cloud_empty)
            gravity = Gravity.CENTER
            setTextColor(Ui.color(context, R.color.on_surface_variant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }
        content.addView(
            empty,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        root.addView(content)

        setContentView(root)
        Ui.applySystemBarInsets(root)
        Ui.applySystemBarIcons(window, root, NativeSettings.isDark(this))

        // The list is reached from the home account dialog; leaving it must
        // land back on the native home, not on the engine session parked
        // underneath (its QML home page would read as the old shell).
        onBackPressedDispatcher.addCallback(this) {
            goHomeAndFinish()
        }
    }

    /** Returns to the native home and closes the list; the engine session
     *  stays parked in the task for the next score open. */
    private fun goHomeAndFinish() {
        startActivity(Intent(this, HomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        finish()
    }

    override fun onResume() {
        super.onResume()
        EngineBridge.setListener(this)
        EngineBridge.loadLibraries()
        // The list load is queued onto the engine's Qt loop and needs the
        // engine fully started; poll for it (HomeActivity keeps a live engine
        // session right below this translucent Activity).
        Ui.postWhenEngineReady(this) { EngineBridge.cloudLoadScores() }
    }

    override fun onDestroy() {
        EngineBridge.clearListener(this)
        super.onDestroy()
    }

    private fun openScore(score: CloudScore) {
        // Reuse the live engine session when there is one (the download and
        // open happen inside it); otherwise start a fresh one with the cloud
        // URL extra.
        val active = ScoreActivity.current
        if (active != null && !active.isDestroyed) {
            active.loadCloudScore(score.id, score.title)
            startActivity(Intent(this, ScoreActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        } else {
            startActivity(
                Intent(this, ScoreActivity::class.java)
                    .putExtra(ScoreActivity.EXTRA_NATIVE_SHELL, "1")
                    .putExtra(ScoreActivity.EXTRA_OPEN_CLOUD_URL, "musescore://open-score/${score.id}"),
            )
        }
        finish()
    }

    private fun updateEmpty() {
        empty.visibility = if (scores.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (scores.isEmpty()) View.GONE else View.VISIBLE
    }

    // ---- EngineBridge.Listener ----
    override fun onCloudScores(scoresJson: String) {
        runOnUiThread {
            val parsed = ArrayList<CloudScore>()
            try {
                val array = JSONArray(scoresJson)
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    parsed.add(
                        CloudScore(
                            obj.optInt("id"),
                            obj.optString("title"),
                            obj.optString("modified"),
                            obj.optLong("size"),
                        ),
                    )
                }
            } catch (e: org.json.JSONException) {
                // Leave the list as it was; the engine already logged the failure.
            }
            scores.clear()
            scores.addAll(parsed)
            adapter.notifyDataSetChanged()
            updateEmpty()
        }
    }

    override fun onUserAuthorized(userName: String) {
        if (userName.isNotEmpty()) {
            signedInUser = userName
        } else if (signedInUser.isNotEmpty()) {
            // Was signed in and is now signed out: nothing left to list.
            finish()
        }
        // An empty push before the first real name is just the startup state
        // arriving before the account info finished loading; stay open.
    }

    override fun onTitleChanged(title: String) = Unit
    override fun onNoteInputChanged(active: Boolean) = Unit
    override fun onScoreSaved(path: String) = Unit
    override fun onBackgroundScoreSaved(path: String) = Unit
    override fun onPanelOpened(opened: Boolean) = Unit
    override fun onNativeDialogRequested(kind: String, pageCode: String, subPageCode: String, ctxId: Int) = Unit

    private inner class CloudAdapter : RecyclerView.Adapter<CloudAdapter.Holder>() {
        inner class Holder(row: LinearLayout) : RecyclerView.ViewHolder(row) {
            val title = TextView(row.context)
            val subtitle = TextView(row.context)

            init {
                row.orientation = LinearLayout.VERTICAL
                row.setPadding(Ui.dp(row.context, 16), Ui.dp(row.context, 10), Ui.dp(row.context, 16), Ui.dp(row.context, 10))
                row.setBackgroundColor(Ui.color(row.context, R.color.surface))
                title.setTextColor(Ui.color(row.context, R.color.on_surface))
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                row.addView(
                    title,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
                subtitle.setTextColor(Ui.color(row.context, R.color.on_surface_variant))
                subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                row.addView(
                    subtitle,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val row = LinearLayout(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT,
                )
                isClickable = true
            }
            return Holder(row)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val score = scores[position]
            holder.title.text = score.title
            val sizeKb = score.size / 1024
            holder.subtitle.text = "${score.modified.take(10)} · ${sizeKb} KB"
            holder.itemView.setOnClickListener { openScore(score) }
        }

        override fun getItemCount(): Int = scores.size
    }
}
