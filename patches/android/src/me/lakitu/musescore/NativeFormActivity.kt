package me.lakitu.musescore

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors
import org.qtproject.qt.android.QtAndroidContext

/**
 * Generic renderer for the engine's page settings, staff properties and style
 * dialogs. The Qt widget dialog stays alive in the engine process (hidden);
 * this Activity shows the fields it reflects as JSON, writes every change
 * back through the widget's own signals and commits or rolls back when it
 * closes.
 */
abstract class NativeFormActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_PAGE = "mscore_dialog_page"
        const val EXTRA_SUB_PAGE = "mscore_dialog_sub_page"
        const val EXTRA_CTX = "mscore_dialog_ctx"
    }

    protected abstract val kind: String
    protected abstract val titleRes: Int

    private val bridge = Executors.newSingleThreadExecutor()
    private var ctxId = 0
    private var pageCode = ""
    private var subPageCode = ""
    private var form: JSONObject? = null
    private var pages: List<PageData> = emptyList()
    private var currentPage = 0
    private var closed = false

    private var focusedFieldId: String? = null
    private var focusCommit: (() -> Unit)? = null
    private val focusTargets = HashMap<String, EditText>()

    private lateinit var pageScroll: HorizontalScrollView
    private lateinit var pageBar: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private lateinit var actionBar: LinearLayout
    private lateinit var okButton: MaterialButton

    private data class PageData(val title: String, val rows: JSONArray)

    override fun onCreate(savedInstanceState: Bundle?) {
        QtAndroidContext.set(this)
        NativeSettings.applyNightMode(this)
        super.onCreate(savedInstanceState)
        ctxId = intent.getIntExtra(EXTRA_CTX, 0)
        pageCode = intent.getStringExtra(EXTRA_PAGE).orEmpty()
        subPageCode = intent.getStringExtra(EXTRA_SUB_PAGE).orEmpty()

        val context = this
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.color(context, R.color.surface))
        }
        root.addView(Ui.header(context, getString(titleRes), onBack = { cancelAndFinish() }))
        root.addView(Ui.divider(context))

        pageBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Ui.dp(context, 10), Ui.dp(context, 6), Ui.dp(context, 10), Ui.dp(context, 6))
        }
        pageScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(pageBar)
            visibility = View.GONE
        }
        root.addView(pageScroll)

        scroll = ScrollView(context).apply { isFillViewport = true }
        content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 16), Ui.dp(context, 4), Ui.dp(context, 16), Ui.dp(context, 16))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        actionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 12), Ui.dp(context, 4), Ui.dp(context, 12), Ui.dp(context, 4))
            visibility = View.GONE
        }
        root.addView(actionBar)
        root.addView(Ui.divider(context))

        val bottom = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 12), Ui.dp(context, 8), Ui.dp(context, 12), Ui.dp(context, 8))
        }
        bottom.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        val cancel = Ui.button(context, getString(R.string.cancel)).apply {
            setOnClickListener { cancelAndFinish() }
        }
        bottom.addView(cancel)
        okButton = Ui.button(context, getString(R.string.dialog_ok)).apply {
            setOnClickListener { confirmAndFinish() }
        }
        bottom.addView(okButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = Ui.dp(context, 8)
        })
        root.addView(bottom)

        setContentView(root)
        Ui.applySystemBarInsets(root)
        Ui.applySystemBarIcons(window, root, NativeSettings.isDark(this))

        loadForm()
    }

    private fun loadForm() {
        val initialPage = pageCode
        val initialSub = subPageCode
        bridge.execute {
            val json = EngineBridge.dialogForm(kind, ctxId, initialPage, initialSub)
            runOnUiThread {
                if (closed || isFinishing || isDestroyed) return@runOnUiThread
                val parsed = runCatching { JSONObject(json ?: "") }.getOrNull()
                if (parsed == null || parsed.has("error")) {
                    showDialogError(parsed?.optString("error") ?: "failed")
                    return@runOnUiThread
                }
                form = parsed
                applyForm(resetPage = true)
            }
        }
    }

    private fun applyForm(resetPage: Boolean = false) {
        val f = form ?: return
        val savedY = scroll.scrollY
        val arr = f.optJSONArray("pages") ?: JSONArray()
        val list = ArrayList<PageData>(arr.length())
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            list.add(PageData(p.optString("title"), p.optJSONArray("rows") ?: JSONArray()))
        }
        pages = list
        if (resetPage) {
            val idx = f.optInt("initialPage", 0)
            currentPage = if (idx in pages.indices) idx else 0
        }
        if (currentPage !in pages.indices) currentPage = 0
        renderPageBar()
        renderActionBar()
        renderPage()
        scroll.post { scroll.scrollTo(0, savedY) }
        val focusId = focusedFieldId
        if (focusId != null) {
            focusTargets[focusId]?.let { target ->
                target.post { if (!closed && target.isAttachedToWindow) target.requestFocus() }
            }
        }
    }

    private fun renderPageBar() {
        pageBar.removeAllViews()
        if (pages.size <= 1) {
            pageScroll.visibility = View.GONE
            return
        }
        pageScroll.visibility = View.VISIBLE
        for (i in pages.indices) {
            val selected = i == currentPage
            val b = smallButton(pages[i].title.ifEmpty { (i + 1).toString() }) {
                if (currentPage != i) {
                    currentPage = i
                    focusedFieldId = null
                    applyForm()
                }
            }
            b.backgroundTintList = ColorStateList.valueOf(
                if (selected) Ui.color(this, R.color.selected_bg) else Color.TRANSPARENT,
            )
            b.setTextColor(Ui.color(this, R.color.on_surface))
            pageBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 38)).apply {
                rightMargin = Ui.dp(this@NativeFormActivity, 6)
            })
        }
    }

    private fun renderActionBar() {
        actionBar.removeAllViews()
        val actions = form?.optJSONArray("actions") ?: JSONArray()
        if (actions.length() == 0) {
            actionBar.visibility = View.GONE
            return
        }
        actionBar.visibility = View.VISIBLE
        for (i in 0 until actions.length()) {
            val a = actions.optJSONObject(i) ?: continue
            val id = a.optString("id")
            val label = a.optString("label").ifEmpty { id }
            val safe = a.optBoolean("safe", false)
            val enabled = a.optBoolean("enabled", true) && safe
            val b = smallButton(label) { if (safe) runButton(id) }
            b.isEnabled = enabled
            actionBar.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 38)).apply {
                leftMargin = Ui.dp(this@NativeFormActivity, 6)
            })
        }
    }

    private fun renderPage() {
        content.removeAllViews()
        focusCommit = null
        focusTargets.clear()
        val page = pages.getOrNull(currentPage) ?: return
        for (i in 0 until page.rows.length()) {
            val row = page.rows.optJSONObject(i) ?: continue
            renderRow(row)
        }
    }

    private fun renderRow(row: JSONObject) {
        when (row.optString("kind")) {
            "section" -> {
                val tv = TextView(this).apply {
                    text = row.optString("label")
                    setTextColor(Ui.color(this@NativeFormActivity, R.color.on_surface))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setPadding(0, Ui.dp(this@NativeFormActivity, 16), 0, Ui.dp(this@NativeFormActivity, 4))
                }
                content.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            "note" -> {
                val tv = TextView(this).apply {
                    text = row.optString("label")
                    setTextColor(Ui.color(this@NativeFormActivity, R.color.on_surface_variant))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setPadding(0, Ui.dp(this@NativeFormActivity, 6), 0, Ui.dp(this@NativeFormActivity, 2))
                }
                content.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
            "check" -> addCheckField(row)
            "radio" -> addRadioField(row)
            "combo", "list" -> addSpinnerField(row)
            "spin", "dspin", "text", "font", "color", "multiline" -> addEditField(row)
            "button" -> addButtonField(row)
        }
    }

    private fun smallButton(label: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(this).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            minWidth = 0
            minimumWidth = 0
            setPadding(Ui.dp(this@NativeFormActivity, 10), 0, Ui.dp(this@NativeFormActivity, 10), 0)
            setOnClickListener { onClick() }
        }

    private fun labelRow(row: JSONObject, extra: String = ""): LinearLayout? {
        val label = row.optString("label")
        val resetId = row.optString("reset")
        if (label.isEmpty() && resetId.isEmpty() && extra.isEmpty()) return null
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@NativeFormActivity, 8), 0, 0)
        }
        val tv = TextView(this).apply {
            text = if (extra.isEmpty()) label else if (label.isEmpty()) extra else "$label ($extra)"
            setTextColor(Ui.color(this@NativeFormActivity, R.color.on_surface_variant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        box.addView(tv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (resetId.isNotEmpty()) {
            val reset = resetButton(resetId)
            box.addView(reset, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 32)))
        }
        return box
    }

    private fun resetButton(resetId: String): MaterialButton =
        smallButton(getString(R.string.dialog_reset)) { runButton(resetId) }

    private fun wrapWithReset(control: View, row: JSONObject): View {
        val resetId = row.optString("reset")
        if (resetId.isEmpty()) return control
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        box.addView(control, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(resetButton(resetId), LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Ui.dp(this, 32)).apply {
            leftMargin = Ui.dp(this@NativeFormActivity, 6)
        })
        return box
    }

    private fun addCheckField(row: JSONObject) {
        val cb = CheckBox(this).apply {
            text = row.optString("label")
            isChecked = row.optBoolean("value", false)
            isEnabled = row.optBoolean("enabled", true)
            setTextColor(Ui.color(this@NativeFormActivity, R.color.on_surface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, Ui.dp(this@NativeFormActivity, 4), 0, Ui.dp(this@NativeFormActivity, 4))
            setOnClickListener { v -> submitChange(row.optString("id"), (v as CheckBox).isChecked.toString()) }
        }
        val wrapped = wrapWithReset(cb, row)
        content.addView(wrapped, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@NativeFormActivity, 4)
        })
    }

    private fun addRadioField(row: JSONObject) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labelRow(row)?.let { box.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)) }
        val group = RadioGroup(this)
        val options = row.optJSONArray("options") ?: JSONArray()
        val value = row.optInt("value", -1)
        val enabled = row.optBoolean("enabled", true)
        var checkedId = View.NO_ID
        for (i in 0 until options.length()) {
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = options.optString(i)
                isEnabled = enabled
                setTextColor(Ui.color(this@NativeFormActivity, R.color.on_surface))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setPadding(Ui.dp(this@NativeFormActivity, 4), Ui.dp(this@NativeFormActivity, 6), 0, Ui.dp(this@NativeFormActivity, 6))
            }
            group.addView(rb)
            if (i == value) checkedId = rb.id
        }
        if (checkedId != View.NO_ID) group.check(checkedId)
        group.setOnCheckedChangeListener { g, id ->
            if (id == View.NO_ID) return@setOnCheckedChangeListener
            val idx = g.indexOfChild(g.findViewById(id))
            if (idx >= 0) submitChange(row.optString("id"), idx.toString())
        }
        box.addView(group, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        content.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun addSpinnerField(row: JSONObject) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labelRow(row)?.let { box.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)) }
        val options = row.optJSONArray("options") ?: JSONArray()
        val labels = ArrayList<String>()
        val values = ArrayList<Int>()
        val rawValues = row.optJSONArray("values")
        for (i in 0 until options.length()) {
            labels.add(options.optString(i))
            values.add(if (rawValues != null) rawValues.optInt(i, i) else i)
        }
        val spinner = Spinner(this)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        val current = row.optInt("value", 0)
        var initialIndex = values.indexOf(current)
        if (initialIndex < 0) initialIndex = 0
        spinner.isEnabled = row.optBoolean("enabled", true)
        spinner.setSelection(initialIndex, false)
        val id = row.optString("id")
        var applied = initialIndex
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id2: Long) {
                if (position == applied) return
                applied = position
                val v = values.getOrElse(position) { position }
                submitChange(id, v.toString())
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
            }
        }
        box.addView(spinner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        content.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@NativeFormActivity, 2)
        })
    }

    private fun addEditField(row: JSONObject) {
        val kind = row.optString("kind")
        val id = row.optString("id")
        val enabled = row.optBoolean("enabled", true)
        val readonly = row.optBoolean("readonly", false)
        val suffix = row.optString("suffix")
        val decimals = row.optInt("decimals", 2).coerceIn(0, 6)
        val minV = row.optDouble("min", -Double.MAX_VALUE)
        val maxV = row.optDouble("max", Double.MAX_VALUE)
        val minI = row.optInt("min", Int.MIN_VALUE)
        val maxI = row.optInt("max", Int.MAX_VALUE)

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labelRow(row, suffix)?.let { box.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)) }

        val edit = EditText(this).apply {
            setTextColor(Ui.color(this@NativeFormActivity, R.color.on_surface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(Ui.dp(this@NativeFormActivity, 4), Ui.dp(this@NativeFormActivity, 6), Ui.dp(this@NativeFormActivity, 4), Ui.dp(this@NativeFormActivity, 6))
            isEnabled = enabled
        }

        var lastSentJson: String
        when (kind) {
            "spin" -> {
                edit.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
                edit.imeOptions = EditorInfo.IME_ACTION_DONE
                val v = row.optInt("value", 0)
                lastSentJson = v.toString()
                edit.setText(lastSentJson)
            }
            "dspin" -> {
                edit.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                edit.imeOptions = EditorInfo.IME_ACTION_DONE
                val v = row.optDouble("value", 0.0)
                lastSentJson = if (v == Math.rint(v)) v.toLong().toString() else v.toString()
                edit.setText(formatDouble(v, decimals))
            }
            "multiline" -> {
                edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                edit.gravity = Gravity.TOP or Gravity.START
                edit.minLines = 2
                edit.imeOptions = EditorInfo.IME_ACTION_NONE
                val v = row.optString("value")
                lastSentJson = JSONObject.quote(v)
                edit.setText(v)
            }
            else -> {
                edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                edit.imeOptions = EditorInfo.IME_ACTION_DONE
                val v = row.optString("value")
                lastSentJson = JSONObject.quote(v)
                edit.setText(v)
            }
        }

        if (readonly) {
            edit.keyListener = null
            edit.isFocusable = false
            edit.setTextIsSelectable(true)
        }

        val commitFun: () -> Unit = {
            if (!closed && edit.isEnabled && !readonly) {
                val raw = edit.text.toString()
                when (kind) {
                    "spin" -> {
                        raw.trim().toIntOrNull()?.let { n ->
                            val clamped = n.coerceIn(minI, maxI)
                            val s = clamped.toString()
                            if (clamped != n) edit.setText(s)
                            if (s != lastSentJson) {
                                lastSentJson = s
                                submitChange(id, s)
                            }
                        }
                    }
                    "dspin" -> {
                        raw.trim().replace(',', '.').toDoubleOrNull()?.let { d ->
                            if (!d.isNaN()) {
                                val clamped = d.coerceIn(minV, maxV)
                                val s = if (clamped == Math.rint(clamped)) clamped.toLong().toString() else clamped.toString()
                                if (s != lastSentJson) {
                                    lastSentJson = s
                                    submitChange(id, s)
                                }
                            }
                        }
                    }
                    else -> {
                        val s = JSONObject.quote(raw)
                        if (s != lastSentJson) {
                            lastSentJson = s
                            submitChange(id, s)
                        }
                    }
                }
            }
        }

        edit.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                focusedFieldId = id
                focusCommit = commitFun
            } else {
                if (focusedFieldId == id) focusedFieldId = null
                commitFun()
            }
        }
        edit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                commitFun()
                edit.clearFocus()
                true
            } else {
                false
            }
        }
        focusTargets[id] = edit

        box.addView(edit, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (kind == "color") {
            val swatch = View(this).apply {
                setBackgroundColor(Ui.color(this@NativeFormActivity, R.color.stroke))
            }
            fun updateSwatch() {
                val c = runCatching { Color.parseColor(edit.text.toString().trim()) }.getOrElse { Color.TRANSPARENT }
                swatch.setBackgroundColor(c)
            }
            updateSwatch()
            box.addView(swatch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 18)).apply {
                topMargin = Ui.dp(this@NativeFormActivity, 2)
            })
        }
        content.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@NativeFormActivity, 2)
        })
    }

    private fun addButtonField(row: JSONObject) {
        val id = row.optString("id")
        val safe = row.optBoolean("safe", false)
        val enabled = row.optBoolean("enabled", true)
        val b = Ui.button(this, row.optString("label").ifEmpty { id }).apply {
            isEnabled = enabled
            if (!safe) alpha = 0.55f
            setOnClickListener {
                if (safe) {
                    runButton(id)
                } else {
                    Toast.makeText(this@NativeFormActivity, R.string.dialog_part_not_migrated, Toast.LENGTH_SHORT).show()
                }
            }
        }
        content.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(this@NativeFormActivity, 8)
        })
    }

    private fun formatDouble(v: Double, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", v)

    private fun submitChange(fieldId: String, scalarJson: String) {
        if (closed) return
        bridge.execute {
            val updated = EngineBridge.dialogChange(kind, fieldId, scalarJson)
            if (updated.isNullOrEmpty()) return@execute
            val parsed = runCatching { JSONObject(updated) }.getOrNull() ?: return@execute
            runOnUiThread {
                if (closed || isFinishing || isDestroyed) return@runOnUiThread
                form = parsed
                applyForm()
            }
        }
    }

    private fun runButton(buttonId: String) {
        if (closed) return
        bridge.execute {
            val updated = EngineBridge.dialogButton(kind, buttonId)
            if (updated.isNullOrEmpty()) return@execute
            val parsed = runCatching { JSONObject(updated) }.getOrNull() ?: return@execute
            runOnUiThread {
                if (closed || isFinishing || isDestroyed) return@runOnUiThread
                form = parsed
                applyForm()
            }
        }
    }

    private fun confirmAndFinish() {
        if (closed) return
        focusCommit?.invoke()
        closed = true
        okButton.isEnabled = false
        bridge.execute {
            EngineBridge.dialogClose(kind, true)
            runOnUiThread { if (!isFinishing && !isDestroyed) finish() }
        }
    }

    private fun cancelAndFinish() {
        if (closed) return
        closed = true
        okButton.isEnabled = false
        bridge.execute {
            EngineBridge.dialogClose(kind, false)
            runOnUiThread { if (!isFinishing && !isDestroyed) finish() }
        }
    }

    private fun showDialogError(code: String) {
        val msg = when (code) {
            "no-selection" -> getString(R.string.dialog_no_selection)
            else -> getString(R.string.dialog_open_failed)
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        closed = true
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        cancelAndFinish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!closed) {
            closed = true
            bridge.execute { EngineBridge.dialogClose(kind, false) }
        }
        bridge.shutdown()
    }
}
