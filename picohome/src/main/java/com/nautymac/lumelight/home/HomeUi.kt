package com.nautymac.lumelight.home

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

/** A PC. [ready] is false while it is off or not known to be on. */
class HomePc(val id: String, val name: String, val status: String, val ready: Boolean)

/** Something to start on a PC. [source] is handed back to [HomeUi.Host.picture]. */
class HomeApp(val id: Int, val name: String, val running: Boolean, val source: Any)

/**
 * A line of a settings page. A plain one leads somewhere (another page, or a choice) and shows
 * what is set now as its [value]; the other kinds are a heading, a sentence to read, a switch,
 * and one of several of which one is [on].
 */
class HomeSetting
private constructor(
    val key: String,
    val label: String,
    val value: String,
    val kind: Kind,
    val on: Boolean,
) {
    enum class Kind {
        ROW,
        HEADER,
        NOTE,
        TOGGLE,
        OPTION,
    }

    constructor(key: String, label: String, value: String) : this(key, label, value, Kind.ROW, false)

    companion object {
        @JvmStatic fun header(label: String) = HomeSetting("", label, "", Kind.HEADER, false)

        @JvmStatic fun note(text: String) = HomeSetting("", text, "", Kind.NOTE, false)

        @JvmStatic
        fun toggle(key: String, label: String, value: String, on: Boolean) =
            HomeSetting(key, label, value, Kind.TOGGLE, on)

        @JvmStatic
        fun option(key: String, label: String, value: String, on: Boolean) =
            HomeSetting(key, label, value, Kind.OPTION, on)
    }
}

class HomeField(val hint: String, val value: String, val number: Boolean)

enum class HomeTab {
    PCS,
    SETTINGS,
}

/** What the first window shows, and what it reports. Main thread only, but for [Host.picture]. */
class HomeUi internal constructor() {
    interface Host {
        fun onPc(id: String)

        fun onPcMore(id: String)

        fun onAddPc()

        fun onApp(id: Int)

        fun onAppMore(id: Int)

        /** From what is on a PC back to the PCs. */
        fun onBack()

        fun onSetting(key: String)

        /** From a page of settings back to the one it was opened from. */
        fun onSettingsBack()

        /** The settings of the PC whose apps are shown. */
        fun onPcSettings()

        /** The cover of an app, or null. Called on a background thread. */
        fun picture(source: Any): Bitmap?
    }

    fun interface Choice {
        fun onChosen(index: Int)
    }

    fun interface Answer {
        fun onAnswered(values: Array<String>)
    }

    var host: Host? = null

    var tab by mutableStateOf(HomeTab.PCS)

    var pcs by mutableStateOf<List<HomePc>>(emptyList())

    /** The PC whose apps are shown, or null for the list of PCs. */
    var place by mutableStateOf<String?>(null)
        private set

    /** Null until the PC has sent them. */
    var apps by mutableStateOf<List<HomeApp>?>(null)

    var settings by mutableStateOf<List<HomeSetting>>(emptyList())

    /** The name of the page of settings that is open, or null on the first one. */
    var settingsTitle by mutableStateOf<String?>(null)

    internal var dialog by mutableStateOf<HomeDialog?>(null)

    internal var message by mutableStateOf<String?>(null)

    internal var messageCount by mutableIntStateOf(0)
        private set

    internal val pictures =
        object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.byteCount
        }

    fun openPc(name: String) {
        apps = null
        place = name
    }

    fun closePc() {
        place = null
        apps = null
    }

    fun say(text: String) {
        message = text
        messageCount++
    }

    /** Lets the viewer pick one of [options]; [selected] is marked, if it is one of them. */
    fun choose(title: String, options: List<String>, selected: Int, choice: Choice) {
        dialog = HomeDialog(title, "", options, selected, choice, emptyList(), null, null)
    }

    /** The same, with something to read above the choices. */
    fun choose(title: String, message: String, options: List<String>, choice: Choice) {
        dialog = HomeDialog(title, message, options, -1, choice, emptyList(), null, null)
    }

    /** Asks for [fields], or for a yes when there are none. */
    fun ask(title: String, message: String, fields: List<HomeField>, confirm: String, answer: Answer) {
        dialog = HomeDialog(title, message, emptyList(), -1, null, fields, confirm, answer)
    }

    /** Something to read, with nothing to answer. */
    fun tell(title: String, message: String) {
        dialog = HomeDialog(title, message, emptyList(), -1, null, emptyList(), null, null)
    }

    fun closeDialog() {
        dialog = null
    }

    /** The system's way back. False when there is nothing left to go back to. */
    fun back(): Boolean {
        when {
            dialog != null -> dialog = null
            tab == HomeTab.SETTINGS && settingsTitle != null -> host?.onSettingsBack()
            tab != HomeTab.PCS -> tab = HomeTab.PCS
            place != null -> host?.onBack()
            else -> return false
        }
        return true
    }
}

internal class HomeDialog(
    val title: String,
    val message: String,
    val options: List<String>,
    val selected: Int,
    val choice: HomeUi.Choice?,
    val fields: List<HomeField>,
    val confirm: String?,
    val answer: HomeUi.Answer?,
)

/** The activity of the app's first window. What it shows is [home]; it must not set a view. */
abstract class HomeActivity : SpatialLaunchActivity() {
    val home: HomeUi by lazy { HomeUi() }
}
