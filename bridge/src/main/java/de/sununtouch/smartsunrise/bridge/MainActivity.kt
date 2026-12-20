package de.sununtouch.smartsunrise.bridge

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/** Placeholder screen until D2 (smart-sunrise#88) brings pairing state, permissions and battery hints. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (24 * resources.displayMetrics.density).toInt()
        setContentView(
            TextView(this).apply {
                setText(R.string.main_placeholder)
                setPadding(padding, padding, padding, padding)
            },
        )
    }
}
