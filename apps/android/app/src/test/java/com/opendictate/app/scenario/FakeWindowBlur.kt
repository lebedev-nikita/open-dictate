package com.opendictate.app.scenario

import android.content.Context
import com.opendictate.app.overlay.WindowBlur
import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList

/** Android's blur behind windows: on like a recent phone, until a scenario turns it off as battery saver does. */
internal class FakeWindowBlur : WindowBlur {
    private val listeners = CopyOnWriteArrayList<(Boolean) -> Unit>()

    var enabled = true
        set(value) {
            field = value
            listeners.forEach { it(value) }
        }

    override fun observe(context: Context, onChange: (Boolean) -> Unit): Closeable {
        listeners += onChange
        onChange(enabled)
        return Closeable { listeners -= onChange }
    }
}
