package com.nasr.homenet

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.CookieManager
import android.widget.RemoteViews
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Home-screen widget: the flipper loops the animation; tapping it opens the app.
 * The animation shows the inside of the home and this repo is public, so it is never
 * bundled: the app downloads it after sign-in.
 */
class HomeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pi = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val v = RemoteViews(context.packageName, R.layout.home_widget)
        v.setOnClickPendingIntent(R.id.widget_root, pi)
        val frames = frames(context)
        if (frames.isNotEmpty()) v.removeAllViews(R.id.flipper)
        for (f in frames) v.addView(R.id.flipper, RemoteViews(context.packageName, R.layout.widget_frame).apply {
            setImageViewBitmap(R.id.frame, f)
        })
        for (id in ids) mgr.updateAppWidget(id, v)
    }

    companion object {
        private const val COLS = 6
        private const val ROWS = 4

        // not in backups: it shows the inside of the home
        private fun sheet(ctx: Context) = File(ctx.noBackupFilesDir, "widget.webp")

        /** All frames sit in one picture, 6 across and 4 down. RGB_565 keeps them (6 MB) under Android's widget limit. */
        private fun frames(ctx: Context): List<Bitmap> {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            val all = BitmapFactory.decodeFile(sheet(ctx).path, opts) ?: return emptyList()
            val w = all.width / COLS
            val h = all.height / ROWS
            return List(COLS * ROWS) { Bitmap.createBitmap(all, it % COLS * w, it / COLS * h, w, h) }
        }

        /** Get the animation with the page's own sign-in, at most once a day. Signed out or offline: keep what is there. */
        fun download(ctx: Context) {
            val app = ctx.applicationContext
            val file = sheet(app)
            if (System.currentTimeMillis() - file.lastModified() < 24 * 3600_000L) return
            val home = app.getString(R.string.home_url)
            val cookie = CookieManager.getInstance().getCookie(home) ?: return
            thread {
                runCatching {
                    val c = URL(URL(home), "/map/widget.webp").openConnection() as HttpURLConnection
                    c.connectTimeout = 10_000
                    c.readTimeout = 20_000
                    c.instanceFollowRedirects = false // never carry the sign-in to another site
                    c.setRequestProperty("Cookie", cookie)
                    if (c.responseCode != 200) return@runCatching
                    val part = File(file.path + ".part")
                    c.inputStream.use { i -> part.outputStream().use { i.copyTo(it) } }
                    if (BitmapFactory.decodeFile(part.path) == null || !part.renameTo(file)) return@runCatching
                    val mgr = AppWidgetManager.getInstance(app)
                    val ids = mgr.getAppWidgetIds(ComponentName(app, HomeWidget::class.java))
                    if (ids.isNotEmpty()) HomeWidget().onUpdate(app, mgr, ids)
                }
            }
        }
    }
}
