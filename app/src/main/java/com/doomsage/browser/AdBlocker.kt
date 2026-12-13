package com.doomsage.browser

import android.content.Context
import java.util.HashSet

/**
 * Host-list based request blocker. The bundled list is a plain domain list
 * (one host per line) built from the StevenBlack unified hosts list.
 */
class AdBlocker(private val context: Context) {

    @Volatile
    private var hosts: HashSet<String>? = null

    fun isBlocked(host: String): Boolean {
        val set = hosts ?: load()
        val h = host.lowercase()
        if (set.contains(h)) return true
        // Match parent domains too: ads.example.com is blocked when example.com is listed.
        var idx = h.indexOf('.')
        while (idx > 0 && idx < h.length - 1) {
            if (set.contains(h.substring(idx + 1))) return true
            idx = h.indexOf('.', idx + 1)
        }
        return false
    }

    private fun load(): HashSet<String> {
        val set = HashSet<String>(150000)
        try {
            context.assets.open("hosts.txt").bufferedReader().useLines { lines ->
                for (line in lines) {
                    val t = line.trim()
                    if (t.isEmpty() || t.startsWith("#")) continue
                    if (t.contains('.')) set.add(t)
                }
            }
        } catch (e: Exception) {
            // A missing or unreadable list just means nothing gets blocked.
        }
        hosts = set
        return set
    }
}
