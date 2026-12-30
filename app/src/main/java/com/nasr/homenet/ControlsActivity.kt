package com.nasr.homenet

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout

/**
 * Lamp, AC, TV, vacuum and lock status. The page is bundled in the app and gets nothing from the internet;
 * the website runs in its own WebView in MainActivity and has no way to reach these commands.
 */
class ControlsActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                // answers every request itself, so nothing here ever goes to the internet
                override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest) = answer(req.url)
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest) = true
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    finish()
                    return true
                }
            }
        }
        setContentView(web)
        web.loadUrl(PAGE)
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    private fun answer(u: Uri): WebResourceResponse = when (u.path) {
        "/" -> WebResourceResponse("text/html", "utf-8", assets.open("controls.html"))
        "/api/home" -> json(Jarvis.call(this, u.getQueryParameter("tool"), u.getQueryParameter("action"),
            (u.queryParameterNames - setOf("tool", "action")).associateWith { u.getQueryParameter(it).orEmpty() }))
        "/api/tailscale" -> json("""{"ok":${startTailscale()}}""")
        "/api/setup" -> { runOnUiThread { if (!isFinishing) askSetup() }; json("{}") }
        else -> WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), "".byteInputStream())
    }

    private fun json(body: String) = WebResourceResponse("application/json", "utf-8", 200, "OK",
        mapOf("Cache-Control" to "no-store"), body.byteInputStream())

    /** Only from the page's button: Tailscale must never switch on by itself. True once it is connected. */
    private fun startTailscale(): Boolean {
        runCatching {
            sendBroadcast(Intent("com.tailscale.ipn.CONNECT_VPN").setClassName("com.tailscale.ipn", "com.tailscale.ipn.IPNReceiver"))
        }
        val end = SystemClock.elapsedRealtime() + 15_000
        while (Jarvis.tailscale(this) == null) {
            if (SystemClock.elapsedRealtime() > end) return false
            SystemClock.sleep(500)
        }
        return true
    }

    private fun askSetup() {
        val old = Jarvis.saved(this)
        val address = EditText(this).apply { hint = "Main PC address"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; setText(old?.first) }
        val token = EditText(this).apply {
            hint = if (old == null) "Jarvis token" else "Jarvis token (empty = keep)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val pad = (24 * resources.displayMetrics.density).toInt()
        val fields = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, 0, pad, 0); addView(address); addView(token) }
        val dialog = AlertDialog.Builder(this).setTitle("Connect to Jarvis")
            .setMessage("Copy both from PC Remote: gear icon, \"Main PC address\" and \"Jarvis token\".")
            .setView(fields).setPositiveButton("Save", null).setNegativeButton("Cancel", null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val a = address.text.toString().trim()
            val t = token.text.toString().trim().ifEmpty { old?.second.orEmpty() }
            when {
                !Jarvis.isTailscale(a) -> address.error = "Needs the Tailscale address, like 100.x.x.x"
                t.isEmpty() || t.any { it <= ' ' || it > '~' } -> token.error = "Paste the token"
                else -> { Jarvis.save(this, a, t); dialog.dismiss(); web.evaluateJavascript("refresh()", null) }
            }
        }
    }

    private companion object {
        const val PAGE = "https://appassets.androidplatform.net/" // reserved for in-app pages, never a real site
    }
}