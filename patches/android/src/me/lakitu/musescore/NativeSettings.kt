package me.lakitu.musescore

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import java.io.File

/**
 * Reads and writes the two settings the native shell needs straight from the
 * engine's MuseScoreStudio5Development.ini. The engine reads the same file on
 * its next start, so no engine process has to be running while the user edits
 * settings in the native SettingsActivity.
 *
 * The file is QSettings INI format: a key like ui/application/currentThemeCode
 * lives in section [ui] as "application\currentThemeCode=value".
 */
object NativeSettings {
    private const val SECTION = "ui"
    private const val THEME_KEY = "application\\currentThemeCode"

    fun settingsFile(context: Context): File {
        val dir = File(context.filesDir, "settings/MuseScore")
        return dir.listFiles()?.firstOrNull { it.name.endsWith(".ini") } ?: File(dir, "MuseScoreStudio5Development.ini")
    }

    fun readTheme(context: Context): String = readValue(context, SECTION, THEME_KEY) ?: "light"

    fun readLanguage(context: Context): String = readValue(context, "General", "language") ?: "system"

    fun writeLanguage(context: Context, code: String) {
        writeValue(context, "General", "language", code)
    }

    fun isDark(context: Context): Boolean = readTheme(context) == "dark"

    fun setDark(context: Context, dark: Boolean) {
        writeValue(context, SECTION, THEME_KEY, if (dark) "dark" else "light")
    }

    fun applyNightMode(context: Context) {
        AppCompatDelegate.setDefaultNightMode(
            if (isDark(context)) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO,
        )
    }

    // Generic INI access for settings migrated from the QML preferences
    // dialog. The engine reads the same keys on its next start.
    fun readBool(context: Context, section: String, key: String, default: Boolean): Boolean =
        readValue(context, section, key)?.let { it.equals("true", ignoreCase = true) } ?: default

    fun writeBool(context: Context, section: String, key: String, value: Boolean) {
        writeValue(context, section, key, if (value) "true" else "false")
    }

    fun readInt(context: Context, section: String, key: String, default: Int): Int =
        readValue(context, section, key)?.toIntOrNull() ?: default

    fun writeInt(context: Context, section: String, key: String, value: Int) {
        writeValue(context, section, key, value.toString())
    }

    private fun readValue(context: Context, section: String, key: String): String? {
        val file = settingsFile(context)
        if (!file.exists()) return null
        var inSection = false
        var found: String? = null
        file.forEachLine { raw ->
            val line = raw.trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                inSection = line.substring(1, line.length - 1) == section
            } else if (inSection && !line.startsWith(";") && !line.startsWith("#")) {
                val eq = line.indexOf('=')
                if (eq > 0) {
                    val name = line.substring(0, eq).trim()
                    if (name == key) {
                        found = line.substring(eq + 1).trim()
                    }
                }
            }
        }
        return found
    }

    private fun writeValue(context: Context, section: String, key: String, value: String) {
        val file = settingsFile(context)
        file.parentFile?.mkdirs()
        val lines = if (file.exists()) file.readLines().toMutableList() else mutableListOf()
        var inSection = false
        var sectionFound = false
        var replaced = false
        var insertAt = -1
        var index = 0
        while (index < lines.size) {
            val line = lines[index].trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                if (inSection && !replaced && insertAt == -1) {
                    insertAt = index
                }
                inSection = line == "[$section]"
                if (inSection) {
                    sectionFound = true
                }
            } else if (inSection && !line.startsWith(";") && !line.startsWith("#")) {
                val eq = line.indexOf('=')
                if (eq > 0 && line.substring(0, eq).trim() == key) {
                    lines[index] = "$key=$value"
                    replaced = true
                }
            }
            index++
        }
        if (!replaced) {
            if (sectionFound) {
                if (insertAt >= 0) {
                    lines.add(insertAt, "$key=$value")
                } else {
                    lines.add("$key=$value")
                }
            } else {
                if (lines.isNotEmpty() && lines.last().isNotBlank()) {
                    lines.add("")
                }
                lines.add("[$section]")
                lines.add("$key=$value")
            }
        }
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }
}
