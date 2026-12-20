package me.lakitu.musescore

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import org.json.JSONObject

data class Instrument(
    val id: String,
    val name: String,
    val zhName: String,
    val trait: String,
    val group: String,
    val family: String,
    val description: String,
)

class InstrumentPickerActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_RESULT = "instruments"
    }

    private data class Group(val id: String, val name: String)

    private val groups = ArrayList<Group>()
    private val all = ArrayList<Instrument>()
    private val filtered = ArrayList<Instrument>()
    private val selected = LinkedHashSet<String>()
    private val instrumentById = HashMap<String, Instrument>()
    private var currentGroup = "all"
    private var query = ""

    private lateinit var adapter: InstrumentAdapter
    private lateinit var countView: TextView
    private lateinit var doneButton: MaterialButton
    private lateinit var chipBar: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        NativeSettings.applyNightMode(this)
        super.onCreate(savedInstanceState)
        loadInstruments()

        val context = this
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.color(context, R.color.surface))
        }
        root.addView(Ui.header(context, getString(R.string.choose_instruments), onBack = { finish() }))

        val search = EditText(context).apply {
            hint = getString(R.string.search_instruments)
            setSingleLine()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(Ui.color(context, R.color.on_surface))
            setHintTextColor(Ui.color(context, R.color.on_surface_variant))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = Ui.dp(context, 10).toFloat()
                setColor(Ui.color(context, R.color.surface_variant))
            }
            setPadding(Ui.dp(context, 14), Ui.dp(context, 10), Ui.dp(context, 14), Ui.dp(context, 10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty().trim().lowercase()
                    applyFilter()
                }
            })
        }
        root.addView(search, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = Ui.dp(context, 12)
            rightMargin = Ui.dp(context, 12)
            topMargin = Ui.dp(context, 8)
            bottomMargin = Ui.dp(context, 8)
        })

        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        chipBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 12), Ui.dp(context, 8))
        }
        scroll.addView(chipBar)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        buildChips()
        updateChipStyles()

        adapter = InstrumentAdapter()
        val recycler = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@InstrumentPickerActivity.adapter
        }
        root.addView(recycler, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 12), Ui.dp(context, 8))
            setBackgroundColor(Ui.color(context, R.color.surface))
        }
        countView = TextView(context).apply {
            setTextColor(Ui.color(context, R.color.on_surface_variant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        footer.addView(countView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        doneButton = Ui.button(context, getString(R.string.done)).apply {
            isEnabled = false
            setOnClickListener { finishWithResult() }
        }
        footer.addView(doneButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(Ui.divider(context))
        root.addView(footer)

        setContentView(root)
        Ui.applySystemBarInsets(root)
        Ui.applySystemBarIcons(window, root, NativeSettings.isDark(this))
        updateSelectionViews()
        applyFilter()

        onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
    }

    private fun loadInstruments() {
        val json = assets.open("instruments.json").bufferedReader().use { it.readText() }
        val root = JSONObject(json)
        groups.clear()
        val groupArray = root.optJSONArray("groups") ?: return
        for (i in 0 until groupArray.length()) {
            val o = groupArray.getJSONObject(i)
            groups.add(Group(o.optString("id"), o.optString("name")))
        }
        all.clear()
        instrumentById.clear()
        val instruments = root.optJSONArray("instruments") ?: return
        for (i in 0 until instruments.length()) {
            val o = instruments.getJSONObject(i)
            val inst = Instrument(
                id = o.optString("id"),
                name = o.optString("name"),
                zhName = o.optString("zhName"),
                trait = o.optString("trait"),
                group = o.optString("group"),
                family = o.optString("family"),
                description = o.optString("description"),
            )
            if (inst.id.isEmpty()) continue
            all.add(inst)
            instrumentById[inst.id] = inst
        }
    }

    private fun buildChips() {
        chipBar.removeAllViews()
        addChip("all", getString(R.string.all_instruments))
        for (group in groups) {
            addChip(group.id, group.name)
        }
    }

    private fun addChip(id: String, label: String) {
        val context = this
        val chip = TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(Ui.dp(context, 12), Ui.dp(context, 7), Ui.dp(context, 12), Ui.dp(context, 7))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = Ui.dp(context, 6)
            }
            setOnClickListener {
                currentGroup = id
                updateChipStyles()
                applyFilter()
            }
        }
        chip.tag = id
        chipBar.addView(chip)
    }

    private fun updateChipStyles() {
        for (i in 0 until chipBar.childCount) {
            val chip = chipBar.getChildAt(i) as TextView
            val active = chip.tag == currentGroup
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = Ui.dp(this@InstrumentPickerActivity, 18).toFloat()
                setColor(Ui.color(this@InstrumentPickerActivity, if (active) R.color.selected_bg else R.color.surface_variant))
            }
            chip.setTextColor(Ui.color(this@InstrumentPickerActivity, if (active) R.color.on_surface else R.color.on_surface_variant))
            chip.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun applyFilter() {
        filtered.clear()
        val group = currentGroup
        for (inst in all) {
            if (group != "all" && inst.group != group) continue
            if (query.isNotEmpty()) {
                val haystack = (inst.name + " " + inst.family + " " + inst.description).lowercase()
                if (!haystack.contains(query)) continue
            }
            filtered.add(inst)
        }
        adapter.notifyDataSetChanged()
    }

    private fun displayName(inst: Instrument): String {
        val localized = if (java.util.Locale.getDefault().language == "zh" && inst.zhName.isNotBlank()) inst.zhName else inst.name
        return if (inst.trait.isBlank()) localized else "$localized (${inst.trait})"
    }

    private fun toggle(inst: Instrument) {
        if (!selected.add(inst.id)) {
            selected.remove(inst.id)
        }
        updateSelectionViews()
        val position = filtered.indexOf(inst)
        if (position >= 0) {
            adapter.notifyItemChanged(position)
        }
    }

    private fun updateSelectionViews() {
        val count = selected.size
        countView.text = getString(R.string.selected_count, count)
        doneButton.isEnabled = count > 0
        doneButton.alpha = if (count > 0) 1f else 0.45f
    }

    private fun finishWithResult() {
        val ids = ArrayList<String>()
        for (id in selected) {
            if (instrumentById.containsKey(id)) ids.add(id)
        }
        setResult(RESULT_OK, Intent().putStringArrayListExtra(EXTRA_RESULT, ids))
        finish()
    }

    private inner class InstrumentAdapter : RecyclerView.Adapter<InstrumentAdapter.Holder>() {
        inner class Holder(val root: LinearLayout, val title: TextView, val subtitle: TextView, val check: ImageView) :
            RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val context = parent.context
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(context, 16), Ui.dp(context, 10), Ui.dp(context, 12), Ui.dp(context, 10))
                isClickable = true
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT,
                )
            }
            val textBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val title = TextView(context).apply {
                setTextColor(Ui.color(context, R.color.on_surface))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val subtitle = TextView(context).apply {
                setTextColor(Ui.color(context, R.color.on_surface_variant))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            textBox.addView(title)
            textBox.addView(subtitle)
            val check = ImageView(context).apply {
                setImageResource(R.drawable.ic_check)
                setColorFilter(Ui.color(context, R.color.on_surface))
                visibility = View.INVISIBLE
            }
            row.addView(textBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(check, LinearLayout.LayoutParams(Ui.dp(context, 20), Ui.dp(context, 20)))
            return Holder(row, title, subtitle, check)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val inst = filtered[position]
            val isSelected = selected.contains(inst.id)
            holder.title.text = displayName(inst)
            holder.subtitle.text = if (inst.family.isBlank()) inst.group else inst.family
            holder.check.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE
            holder.root.setBackgroundColor(
                Ui.color(holder.root.context, if (isSelected) R.color.selected_bg else android.R.color.transparent),
            )
            holder.root.setOnClickListener { toggle(inst) }
        }

        override fun getItemCount(): Int = filtered.size
    }
}
