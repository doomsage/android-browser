package com.doomsage.browser

import android.content.Context

/** Small wrapper around SharedPreferences for the two v1 toggles. */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("browser_prefs", Context.MODE_PRIVATE)

    var adBlock: Boolean
        get() = sp.getBoolean("adblock", true)
        set(value) {
            sp.edit().putBoolean("adblock", value).apply()
        }

    var desktop: Boolean
        get() = sp.getBoolean("desktop", false)
        set(value) {
            sp.edit().putBoolean("desktop", value).apply()
        }
}
