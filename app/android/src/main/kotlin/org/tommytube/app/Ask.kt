// What the player tells the listener when it has stopped by itself: a list has played its round, or radio has gone
// on for hours untouched. Play, here, on the lock screen or on a headset, then starts the radio (PlaybackService);
// this is the line on the app's screen that says so. The service and the screen share the process, so this is all
// there is between them.
package org.tommytube.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Ask {
    var text by mutableStateOf("")
        private set
    var button by mutableStateOf("")
        private set
    var on by mutableStateOf(false)
        private set
    private var yes: (() -> Unit)? = null

    fun put(text: String, button: String, yes: () -> Unit) { this.text = text; this.button = button; this.yes = yes; on = true }
    fun answer() { val f = yes; clear(); f?.invoke() }
    fun clear() { on = false; yes = null }
}
