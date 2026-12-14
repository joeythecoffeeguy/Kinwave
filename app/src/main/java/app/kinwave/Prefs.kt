package app.kinwave

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/** The listener's own choices. Kept on this phone only. */
data class Choices(
    val setupDone: Boolean = false,
    val sponsor: Long = 0,
    /** Groups and channels shown on the home screen and in Listen. */
    val circle: Set<Long> = emptySet(),
    /** Who gets "I need to talk". */
    val talkTo: Set<Long> = emptySet(),
    val focus: Boolean = true,
    val lock: Boolean = false,
    val speed: Float = 1f,
    val backToBack: Boolean = true,
)

object Prefs {
    val choices = MutableStateFlow(Choices())
    private lateinit var store: SharedPreferences

    private fun ids(key: String) = store.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    fun start(context: Context) {
        store = context.applicationContext.getSharedPreferences("kinwave", Context.MODE_PRIVATE)
        choices.value = Choices(
            setupDone = store.getBoolean("setupDone", false),
            sponsor = store.getLong("sponsor", 0),
            circle = ids("circle"),
            talkTo = ids("talkTo"),
            focus = store.getBoolean("focus", true),
            lock = store.getBoolean("lock", false),
            speed = store.getFloat("speed", 1f),
            backToBack = store.getBoolean("backToBack", true),
        )
    }

    fun set(change: (Choices) -> Choices) {
        val c = change(choices.value)
        choices.value = c
        store.edit()
            .putBoolean("setupDone", c.setupDone)
            .putLong("sponsor", c.sponsor)
            .putStringSet("circle", c.circle.map { it.toString() }.toSet())
            .putStringSet("talkTo", c.talkTo.map { it.toString() }.toSet())
            .putBoolean("focus", c.focus)
            .putBoolean("lock", c.lock)
            .putFloat("speed", c.speed)
            .putBoolean("backToBack", c.backToBack)
            .apply()
    }

    /** Signing out forgets the circle too: it belongs to the account. */
    fun clear() = set { Choices(lock = it.lock) }
}
