package com.nasr.homenet

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Home commands to Jarvis on the main PC. Plain HTTP, so it is only ever sent inside Tailscale, which encrypts it. */
object Jarvis {
    private const val PORT = 8765
    private val TOOLS = setOf("lamp_control", "ac_control", "tv_control", "vacuum_control", "door_lock")
    private val ACTION = Regex("[a-z_]{1,40}")

    /** Tailscale gives every device an address in 100.64.0.0/10. */
    fun isTailscale(ip: String): Boolean {
        val n = ip.split(".").map { it.toIntOrNull() ?: return false }
        return n.size == 4 && n[0] == 100 && n[1] in 64..127 && n[2] in 0..255 && n[3] in 0..255
    }

    /** The request path, or null for anything that is not a home command (the PC controls stay out of this app). */
    fun path(tool: String?, action: String?, params: Map<String, String>): String? {
        if (tool !in TOOLS || action == null || !ACTION.matches(action)) return null
        if (tool == "door_lock" && action != "status") return null
        val query = params.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
        return "/api/home/$tool/$action" + if (query.isEmpty()) "" else "?$query"
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // Address and token, one per line. Not in backups: the token can also control the PC.
    private fun file(ctx: Context) = File(ctx.noBackupFilesDir, "jarvis")
    fun saved(ctx: Context): Pair<String, String>? =
        runCatching { file(ctx).readLines() }.getOrNull()?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    fun save(ctx: Context, address: String, token: String) = file(ctx).writeText("$address\n$token")

    /** The running Tailscale connection, or null when it is off. */
    fun tailscale(ctx: Context): Network? {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return cm.allNetworks.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true &&
                cm.getLinkProperties(n)?.linkAddresses.orEmpty().any { isTailscale(it.address.hostAddress.orEmpty()) }
        }
    }

    /** Runs one command and returns the JSON for the page. Blocks; never call it on the main thread. */
    fun call(ctx: Context, tool: String?, action: String?, params: Map<String, String>): String {
        val path = path(tool, action, params) ?: return """{"ok":false,"error":"Not a home command"}"""
        val (address, token) = saved(ctx) ?: return """{"ok":false,"need":"setup"}"""
        val network = tailscale(ctx) ?: return """{"ok":false,"need":"tailscale"}"""
        var c: HttpURLConnection? = null
        return try {
            c = network.openConnection(URL("http://$address:$PORT$path")) as HttpURLConnection
            c.connectTimeout = 6_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = false // never carry the token to another address
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("X-Jarvis", "companion") // Jarvis refuses /api/home without it
            val code = c.responseCode
            val body = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            when {
                code == 401 -> """{"ok":false,"need":"token"}"""
                body.trimStart().startsWith("{") -> body
                else -> """{"ok":false,"error":"Jarvis answered HTTP $code"}"""
            }
        } catch (e: java.net.SocketTimeoutException) {
            // connected but no answer in time is not the same as "PC is off": the command may have gone through
            if (e.message.orEmpty().contains("connect")) """{"ok":false,"need":"pc"}"""
            else """{"ok":false,"error":"No answer in time. It may still have worked, so check before trying again."}"""
        } catch (e: java.io.IOException) {
            """{"ok":false,"need":"pc"}"""
        } finally {
            c?.disconnect()
        }
    }
}