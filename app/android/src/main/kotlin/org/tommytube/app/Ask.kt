// A question the player puts to the listener, with a few seconds to answer it: "Start radio?" when a list has
// played its round, "Still listening?" when radio has gone on for hours untouched. No answer is a no: the music
// stays stopped. The service asks, the screen shows it; they share the process, so this is all there is between them.
package org.tommytube.app

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Ask {
    const val SECONDS = 15
    var text by mutableStateOf("")
        private set
    var button by mutableStateOf("")
        private set
    /** when the question lapses (SystemClock.elapsedRealtime); 0: nothing is asked */
    var until by mutableLongStateOf(0)
        private set
    private var yes: (() -> Unit)? = null

    fun put(text: String, button: String, yes: () -> Unit) {
        this.text = text; this.button = button; this.yes = yes
        until = SystemClock.elapsedRealtime() + SECONDS * 1000
    }
    fun answer() { val f = yes; clear(); f?.invoke() }
    fun clear() { until = 0; yes = null }
}
