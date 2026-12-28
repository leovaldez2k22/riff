package com.musicglass.personal

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Whether the home screen in use is Samsung's own of One UI 7 (Android 15) or newer, which blurs the wallpaper behind a widget. */
internal object GlassWidgets {
    private const val SAMSUNG_HOME = "com.sec.android.app.launcher"
    fun on(context: Context): Boolean = blurs(Build.MANUFACTURER, Build.VERSION.SDK_INT) { context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }
    /** [home] is asked only where it matters. */
    internal fun blurs(maker: String, sdk: Int, home: () -> String?): Boolean = maker.equals("samsung", ignoreCase = true) && sdk >= 35 && home() == SAMSUNG_HOME
}
