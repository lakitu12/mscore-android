package me.lakitu.musescore

import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import org.json.JSONObject
import org.qtproject.qt.android.QtAndroidContext

class SettingsActivity : AppCompatActivity() {
    private data class Language(val code: String, val name: String)

    private lateinit var themeSummary: TextView
    private lateinit var languageSummary: TextView
    private var languages: List<Language> = emptyList()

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

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(context, 16), Ui.dp(context, 12), Ui.dp(context, 16), Ui.dp(context, 12))
        }

        themeSummary = TextView(context)
        body.addView(makeRow(context, R.string.settings_theme, themeSummary) { showThemeDialog() })
        body.addView(Ui.divider(context))

        languageSummary = TextView(context)
        body.addView(makeRow(context, R.string.settings_language, languageSummary) { showLanguageDialog() })
        body.addView(Ui.divider(context))

        body.addView(makeRow(context, R.string.settings_clear_recent, TextView(context)) {
            RecentScores.clear(this)
            Toast.makeText(this, R.string.clear_recent_done, Toast.LENGTH_SHORT).show()
        })
        body.addView(Ui.divider(context))

        val note = TextView(context).apply {
            text = getString(R.string.settings_restart_note)
            setTextColor(Ui.color(context, R.color.on_surface_variant))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, Ui.dp(context, 12), 0, 0)
        }
        body.addView(note)
        root.addView(body)
        setContentView(root)
        Ui.applySystemBarInsets(root)
        Ui.applySystemBarIcons(window, root, NativeSettings.isDark(this))
        refreshSummaries()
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

    private fun makeRow(context: SettingsActivity, titleRes: Int, summary: TextView, onClick: () -> Unit): LinearLayout {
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
}
