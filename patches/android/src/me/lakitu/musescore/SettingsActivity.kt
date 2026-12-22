package me.lakitu.musescore

import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.google.android.material.materialswitch.MaterialSwitch
import org.json.JSONObject
import org.qtproject.qt.android.QtAndroidContext

class SettingsActivity : AppCompatActivity() {
    private data class Language(val code: String, val name: String)

    // A setting migrated from the QML preferences dialog. `section`/`key`
    // address the engine's INI file directly (QSettings layout: the first
    // "/" of the key becomes the section, the rest becomes the key name with
    // "\" separators), so the engine picks the change up on its next start.
    private enum class Kind { SWITCH, NUMBER }

    private data class Setting(
        val titleRes: Int,
        val summaryRes: Int,
        val kind: Kind,
        val section: String,
        val key: String,
        val boolDefault: Boolean,
        val intDefault: Int = 0,
        val min: Int = 0,
        val max: Int = 0,
        val unitRes: Int = 0,
    )

    private lateinit var themeSummary: TextView
    private lateinit var languageSummary: TextView
    private var languages: List<Language> = emptyList()

    private val appearanceSettings = listOf(
        Setting(R.string.settings_score_inversion, R.string.settings_score_inversion_summary, Kind.SWITCH,
            "engraving", "scoreColorInversion", false),
        Setting(R.string.settings_score_inversion_dark, R.string.settings_score_inversion_dark_summary, Kind.SWITCH,
            "ui", "canvas\\onlyInvertInDarkTheme", false),
    )

    private val canvasSettings = listOf(
        Setting(R.string.settings_scroll_vertical, R.string.settings_scroll_vertical_summary, Kind.SWITCH,
            "ui", "canvas\\scroll\\verticalOrientation", false),
        Setting(R.string.settings_scroll_limit, R.string.settings_scroll_limit_summary, Kind.SWITCH,
            "ui", "canvas\\scroll\\limitScrollArea", false),
        Setting(R.string.settings_selection_proximity, R.string.settings_selection_proximity_summary, Kind.NUMBER,
            "ui", "canvas\\misc\\selectionProximity", false, intDefault = 2, min = 1, max = 10),
    )

    private val inputSettings = listOf(
        Setting(R.string.settings_play_on_click, R.string.settings_play_on_click_summary, Kind.SWITCH,
            "score", "note\\playOnClick", true),
        Setting(R.string.settings_play_chord_on_add, R.string.settings_play_chord_on_add_summary, Kind.SWITCH,
            "score", "chord\\playOnAddNote", true),
        Setting(R.string.settings_play_chord_symbols, R.string.settings_play_chord_symbols_summary, Kind.SWITCH,
            "application", "playback\\playChordSymbols", true),
        Setting(R.string.settings_note_play_duration, R.string.settings_note_play_duration_summary, Kind.NUMBER,
            "score", "note\\defaultPlayDuration", false, intDefault = 500, min = 100, max = 2000,
            unitRes = R.string.settings_unit_ms),
        Setting(R.string.settings_warn_pitch_range, R.string.settings_warn_pitch_range_summary, Kind.SWITCH,
            "score", "note\\warnPitchRange", true),
        Setting(R.string.settings_warn_guitar_bends, R.string.settings_warn_guitar_bends_summary, Kind.SWITCH,
            "score", "note\\warnGuitarBends", true),
    )

    private val audioSettings = listOf(
        Setting(R.string.settings_mute_hidden, R.string.settings_mute_hidden_summary, Kind.SWITCH,
            "playback", "mixer\\muteHiddenInstruments", true),
        Setting(R.string.settings_play_repeats, R.string.settings_play_repeats_summary, Kind.SWITCH,
            "application", "playback\\playRepeats", true),
        Setting(R.string.settings_metronome, R.string.settings_metronome_summary, Kind.SWITCH,
            "application", "playback\\metronomeEnabled", false),
        Setting(R.string.settings_count_in, R.string.settings_count_in_summary, Kind.SWITCH,
            "application", "playback\\countInEnabled", false),
        Setting(R.string.settings_lowpass_filter, R.string.settings_lowpass_filter_summary, Kind.SWITCH,
            "synthesizer", "useSoundFontLowPassFilter", true),
    )

    private val saveSettings = listOf(
        Setting(R.string.settings_auto_save, R.string.settings_auto_save_summary, Kind.SWITCH,
            "project", "autoSaveEnabled", true),
        Setting(R.string.settings_auto_save_interval, R.string.settings_auto_save_interval_summary, Kind.NUMBER,
            "project", "autoSaveInterval", false, intDefault = 5, min = 1, max = 60,
            unitRes = R.string.settings_unit_minutes),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        QtAndroidContext.set(this)
        NativeSettings.applyNightMode(this)
        super.onCreate(savedInstanceState)
        languages = loadLanguages()

        val context = this
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.color(context, R.color.surface))
        }
        root.addView(Ui.header(context, getString(R.string.settings_title), onBack = { finish() }))

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
            )
            isFillViewport = true
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), Ui.dp(context, 12))
        }

        themeSummary = TextView(context)
        languageSummary = TextView(context)
        addGroupHeader(body, R.string.settings_group_appearance)
        body.addView(makeDialogRow(context, R.string.settings_theme, themeSummary) { showThemeDialog() })
        body.addView(Ui.divider(context))
        body.addView(makeDialogRow(context, R.string.settings_language, languageSummary) { showLanguageDialog() })
        body.addView(Ui.divider(context))
        addSettingRows(body, appearanceSettings)

        addGroupHeader(body, R.string.settings_group_canvas)
        addSettingRows(body, canvasSettings)

        addGroupHeader(body, R.string.settings_group_input)
        addSettingRows(body, inputSettings)

        addGroupHeader(body, R.string.settings_group_audio)
        addSettingRows(body, audioSettings)

        addGroupHeader(body, R.string.settings_group_save)
        addSettingRows(body, saveSettings)

        body.addView(Ui.divider(context))
        body.addView(makeActionRow(context, R.string.settings_clear_recent) {
            RecentScores.clear(this)
            Toast.makeText(this, R.string.clear_recent_done, Toast.LENGTH_SHORT).show()
        })

        val note = TextView(context).apply {
            text = getString(R.string.settings_restart_note)
            setTextColor(Ui.color(context, R.color.on_surface_variant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, Ui.dp(context, 12), 0, 0)
        }
        body.addView(note)

        scroll.addView(body)
        root.addView(scroll)
        setContentView(root)
        Ui.applySystemBarInsets(root)
        Ui.applySystemBarIcons(window, root, NativeSettings.isDark(this))
        refreshSummaries()
    }

    private fun addGroupHeader(body: LinearLayout, titleRes: Int) {
        val header = TextView(this).apply {
            text = getString(titleRes)
            setTextColor(Ui.color(this@SettingsActivity, R.color.primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, Ui.dp(this@SettingsActivity, 16), 0, Ui.dp(this@SettingsActivity, 4))
        }
        body.addView(header)
    }

    private fun addSettingRows(body: LinearLayout, settings: List<Setting>) {
        for (setting in settings) {
            when (setting.kind) {
                Kind.SWITCH -> body.addView(makeSwitchRow(setting))
                Kind.NUMBER -> body.addView(makeNumberRow(setting))
            }
            body.addView(Ui.divider(this))
        }
    }

    private fun makeSwitchRow(setting: Setting): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@SettingsActivity, 12), 0, Ui.dp(this@SettingsActivity, 12))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(makeTitle(setting.titleRes))
        texts.addView(makeSummary(setting.summaryRes))
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val switch = MaterialSwitch(this@SettingsActivity).apply {
            isChecked = NativeSettings.readBool(this@SettingsActivity, setting.section, setting.key, setting.boolDefault)
            isClickable = false
            setOnCheckedChangeListener { _, checked ->
                NativeSettings.writeBool(this@SettingsActivity, setting.section, setting.key, checked)
            }
        }
        row.addView(switch)
        row.setOnClickListener { switch.toggle() }
        return row
    }

    private fun makeNumberRow(setting: Setting): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@SettingsActivity, 12), 0, Ui.dp(this@SettingsActivity, 12))
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                setBackgroundResource(tv.resourceId)
            }
            setOnClickListener { showNumberDialog(setting) }
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(makeTitle(setting.titleRes))
        texts.addView(makeSummary(setting.summaryRes))
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val value = TextView(this).apply {
            text = numberLabel(setting)
            setTextColor(Ui.color(this@SettingsActivity, R.color.on_surface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }
        row.addView(value)
        return row
    }

    private fun numberLabel(setting: Setting): String {
        val current = NativeSettings.readInt(this, setting.section, setting.key, setting.intDefault)
        return if (setting.unitRes != 0) "$current ${getString(setting.unitRes)}" else "$current"
    }

    private fun showNumberDialog(setting: Setting) {
        val current = NativeSettings.readInt(this, setting.section, setting.key, setting.intDefault)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(current.toString())
            setSelection(text.length)
            setPadding(Ui.dp(this@SettingsActivity, 16), Ui.dp(this@SettingsActivity, 12), Ui.dp(this@SettingsActivity, 16), Ui.dp(this@SettingsActivity, 12))
        }
        val container = LinearLayout(this@SettingsActivity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@SettingsActivity, 24), Ui.dp(this@SettingsActivity, 8), Ui.dp(this@SettingsActivity, 24), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(setting.titleRes)
            .setView(container)
            .setPositiveButton(R.string.dialog_ok) { _, _ ->
                val value = input.text.toString().toIntOrNull()
                if (value == null || value < setting.min || value > setting.max) {
                    Toast.makeText(this, R.string.settings_number_out_of_range, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                NativeSettings.writeInt(this, setting.section, setting.key, value)
                // Refresh the row summary in place.
                refreshNumberRow(setting)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun refreshNumberRow(setting: Setting) {
        // The number rows are rebuilt on the next open; simplest correct refresh
        // is to rebuild the whole list, which is cheap for this screen.
        recreate()
    }

    private fun makeTitle(titleRes: Int): TextView = TextView(this).apply {
        text = getString(titleRes)
        setTextColor(Ui.color(this@SettingsActivity, R.color.on_surface))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
    }

    private fun makeSummary(summaryRes: Int): TextView = TextView(this).apply {
        text = getString(summaryRes)
        setTextColor(Ui.color(this@SettingsActivity, R.color.on_surface_variant))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    }

    private fun makeDialogRow(context: SettingsActivity, titleRes: Int, summary: TextView, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 14))
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                setBackgroundResource(tv.resourceId)
            }
            setOnClickListener { onClick() }
        }
        val texts = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(context).apply {
            text = getString(titleRes)
            setTextColor(Ui.color(context, R.color.on_surface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        }
        summary.apply {
            setTextColor(Ui.color(context, R.color.on_surface_variant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        texts.addView(title)
        texts.addView(summary)
        row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun makeActionRow(context: SettingsActivity, titleRes: Int, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(context, 14), 0, Ui.dp(context, 14))
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                setBackgroundResource(tv.resourceId)
            }
            setOnClickListener { onClick() }
        }
        val title = TextView(context).apply {
            text = getString(titleRes)
            setTextColor(Ui.color(context, R.color.on_surface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        }
        row.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun refreshSummaries() {
        themeSummary.text = themeLabel()
        languageSummary.text = languageLabel(NativeSettings.readLanguage(this))
    }

    private fun themeLabel(): String =
        getString(if (NativeSettings.isDark(this)) R.string.settings_theme_dark else R.string.settings_theme_light)

    private fun languageLabel(code: String): String {
        if (code == "system" || code.isEmpty()) {
            return getString(R.string.settings_language_follow_system)
        }
        return languages.firstOrNull { it.code == code }?.name ?: code
    }

    private fun loadLanguages(): List<Language> {
        val result = ArrayList<Language>()
        try {
            val root = JSONObject(assets.open("languages.json").bufferedReader().use { it.readText() })
            val keys = root.keys()
            while (keys.hasNext()) {
                val code = keys.next()
                val name = root.optJSONObject(code)?.optString("name").orEmpty().trim()
                result.add(Language(code, if (name.isEmpty()) code else name))
            }
        } catch (_: Throwable) {
        }
        result.sortBy { it.name.lowercase() }
        return result
    }

    private fun showThemeDialog() {
        val labels = arrayOf(getString(R.string.settings_theme_light), getString(R.string.settings_theme_dark))
        val checked = if (NativeSettings.isDark(this)) 1 else 0
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_theme)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                dialog.dismiss()
                NativeSettings.setDark(this, which == 1)
                NativeSettings.applyNightMode(this)
                if (EngineBridge.librariesLoaded()) {
                    EngineBridge.applyTheme(if (which == 1) "dark" else "light")
                }
                themeSummary.text = themeLabel()
                recreate()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showLanguageDialog() {
        val current = NativeSettings.readLanguage(this)
        val labels = ArrayList<String>()
        labels.add(getString(R.string.settings_language_follow_system))
        for (language in languages) {
            labels.add(language.name)
        }
        var checked = 1 + languages.indexOfFirst { it.code == current }
        if (checked <= 0) {
            checked = 0
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_language)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                dialog.dismiss()
                val code = if (which == 0) "system" else languages[which - 1].code
                NativeSettings.writeLanguage(this, code)
                applyAppLocale(code)
                languageSummary.text = languageLabel(code)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun applyAppLocale(code: String) {
        val locales = if (code == "system") {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            val tag = code.substringBefore('@').replace('_', '-')
            LocaleListCompat.forLanguageTags(tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }
}
