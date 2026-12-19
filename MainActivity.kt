package com.example.musicwidget

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Tiny setup screen: shows whether notification access is on and how to add the widget. */
class MainActivity : Activity() {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(content)
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(dp(24), bars.top + dp(24), dp(24), bars.bottom + dp(24))
                insets
            }
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        content.removeAllViews()
        val enabled = isListenerEnabled()

        content.addView(text("Music Widget", 28f, bold = true))
        content.addView(
            text(
                if (enabled) {
                    "✅ Notification access is ON. The widget can see what is playing."
                } else {
                    "❌ Notification access is OFF. The widget needs it to see what is playing."
                },
                16f,
                top = 16,
            ),
        )
        content.addView(
            button("Open notification access settings") {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            },
        )
        content.addView(
            text(
                "Can't switch it on, or the toggle is greyed out? Android blocks this for apps " +
                    "installed outside the Play Store. Open App info, tap the ⋮ menu (top right), " +
                    "choose \"Allow restricted settings\", then try again.",
                14f,
                top = 24,
            ),
        )
        content.addView(
            button("Open app info") {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
                )
            },
        )
        content.addView(
            text(
                "Then: long-press your home screen → Widgets → Music Widget → drag it out. " +
                    "Start some music and it shows up. Resize it: small shows play/pause, " +
                    "4x2 and bigger adds previous/next and lyrics.",
                14f,
                top = 24,
            ),
        )
    }

    private fun isListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat?.contains(packageName) == true
    }

    private fun text(s: String, size: Float, bold: Boolean = false, top: Int = 8): TextView =
        TextView(this).apply {
            text = s
            textSize = size
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(top), 0, 0)
        }

    private fun button(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
