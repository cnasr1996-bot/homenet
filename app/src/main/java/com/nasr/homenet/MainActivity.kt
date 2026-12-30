package com.nasr.homenet

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.app.Activity

/** Full-screen WebView on home.charbelnasr.com. Other hosts open in the default browser. */
class MainActivity : Activity() {
    private lateinit var web: WebView
    private var lastUpdateCheck = 0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val home = Uri.parse(getString(R.string.home_url))
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                    // shortcut: same site = same last two host labels; fails for co.uk-style domains
                    if (req.url.host?.split(".")?.takeLast(2) == home.host?.split(".")?.takeLast(2)) return false
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, req.url)) }
                    return true
                }
                override fun onPageFinished(view: WebView, url: String) = HomeWidget.download(view.context)

                // Android may kill the page's process (memory). Reload instead of crashing.
                override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                    runCatching { (view.parent as? android.view.ViewGroup)?.removeView(view); view.destroy() }
                    if (!isFinishing && !isDestroyed) recreate()
                    return true
                }
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        val controls = Button(this).apply {
            text = "Controls"
            isAllCaps = false
            textSize = 16f
            setTextColor(getColor(R.color.accent))
            setBackgroundColor(getColor(R.color.panel))
            setOnClickListener { startActivity(Intent(context, ControlsActivity::class.java)) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(web, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(controls, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        })
        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) web.loadUrl(home.toString())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        runCatching { web.saveState(outState) }
    }

    override fun onResume() {
        super.onResume()
        if (SystemClock.elapsedRealtime() - lastUpdateCheck > 30 * 60_000 || lastUpdateCheck == 0L) {
            lastUpdateCheck = SystemClock.elapsedRealtime(); Updater.check(this)
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush() // keep the login across restarts
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
