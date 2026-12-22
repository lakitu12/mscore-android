package me.lakitu.musescore

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

/** Small view builders shared by the native activities. */
object Ui {
    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    fun color(context: Context, res: Int): Int = ContextCompat.getColor(context, res)

    /** The cloud commands are queued onto the engine's Qt loop, which only
     *  runs once the engine has fully started (the native entry runs after
     *  the first layout pass). Poll until the engine reports ready, then run
     *  the command. */
    fun postWhenEngineReady(activity: Activity, block: () -> Unit) {
        var attempt = 0
        fun tryPost() {
            if (EngineBridge.cloudEngineReady()) {
                block()
            } else if (attempt++ < 200) {
                activity.window.decorView.postDelayed({ tryPost() }, 50)
            } else {
                android.util.Log.w("Ui", "engine never became ready; cloud command dropped")
            }
        }
        tryPost()
    }

    fun isNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    /**
     * Pad [view] by the system bar, display cutout and IME insets the window
     * reports.
     *
     * Apps targeting SDK 35 or later are drawn edge to edge on Android 15:
     * the content area reaches under the status and navigation bars and the
     * decor no longer pads it. Older windows deliver zero insets here because
     * the decor has already taken those margins, so the same listener covers
     * both systems.
     */
    fun applySystemBarInsets(view: View) {
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime(),
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }

    /** Status and navigation bar icons read dark on a light surface and light on a dark one. */
    fun applySystemBarIcons(window: Window, view: View, dark: Boolean) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    /** Colours for the engine window, which is not an AppCompat Activity. */
    data class ScorePalette(
        val surface: Int,
        val onSurface: Int,
        val stroke: Int,
        val selectedBg: Int,
        val surfaceVariant: Int = surface,
        val onSurfaceVariant: Int = onSurface,
        val accent: Int = surface,
        val onAccent: Int = onSurface,
        val primary: Int = onSurface,
        val ripple: Int = 0,
    )

    fun scorePalette(context: Context): ScorePalette {
        return if (NativeSettings.isDark(context)) {
            ScorePalette(
                0xFF1E1E24.toInt(), 0xFFF2F2F5.toInt(), 0xFF3A3A44.toInt(), 0xFF2F4B6B.toInt(),
                0xFF26262E.toInt(), 0xFFB9B9C6.toInt(), 0xFF4C8FD6.toInt(), 0xFF0B1F33.toInt(),
                0xFF8ABBEA.toInt(), 0x33FFFFFF,
            )
        } else {
            ScorePalette(
                0xFFF7F7F9.toInt(), 0xFF16172E.toInt(), 0xFFDADAE0.toInt(), 0xFFCFE7FF.toInt(),
                0xFFEDEDF2.toInt(), 0xFF5A5A6E.toInt(), 0xFFA3D2FF.toInt(), 0xFF0F2A44.toInt(),
                0xFF2E7BB5.toInt(), 0x22000000,
            )
        }
    }

    fun iconButton(
        context: Context,
        iconRes: Int,
        description: String,
        tintRes: Int = R.color.on_surface,
        sizeDp: Int = 44,
        onClick: () -> Unit,
    ): ImageButton {
        val size = dp(context, sizeDp)
        val pad = dp(context, 10)
        return ImageButton(context).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(color(context, tintRes))
            background = null
            contentDescription = description
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(size, size)
            setOnClickListener { onClick() }
        }
    }

    /** A 56dp app bar: optional back button and a title. */
    fun header(
        context: Context,
        title: String,
        onBack: (() -> Unit)? = null,
        trailing: List<View> = emptyList(),
    ): LinearLayout {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(color(context, R.color.surface))
            setPadding(dp(context, 4), 0, dp(context, 4), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 56))
        }
        if (onBack != null) {
            bar.addView(iconButton(context, R.drawable.ic_arrow_back, context.getString(R.string.back), sizeDp = 48, onClick = onBack))
        }
        val titleView = TextView(context).apply {
            text = title
            setTextColor(color(context, R.color.on_surface))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(context, if (onBack != null) 4 else 16)
            }
        }
        bar.addView(titleView)
        for (view in trailing) {
            bar.addView(view)
        }
        return bar
    }

    fun button(context: Context, text: String): MaterialButton =
        MaterialButton(context).apply {
            this.text = text
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        }

    fun divider(context: Context): View =
        View(context).apply {
            setBackgroundColor(color(context, R.color.stroke))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1))
        }
}
