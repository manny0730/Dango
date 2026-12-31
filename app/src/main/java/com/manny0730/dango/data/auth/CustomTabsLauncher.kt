package com.manny0730.dango.data.auth

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.annotation.ColorInt
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent

object CustomTabsLauncher {
    /**
     * Opens an OAuth authorization URL exclusively in an Android Custom Tab (never a WebView).
     * Returns false if no compatible browser activity exists on the device.
     */
    fun launch(
        context: Context,
        url: String,
        @ColorInt toolbarColor: Int,
    ): Boolean {
        val colorSchemeParams = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(toolbarColor)
            .build()

        val customTabsIntent = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colorSchemeParams)
            .setShowTitle(true)
            .setUrlBarHidingEnabled(false)
            .build()

        val preferredBrowser = CustomTabsClient.getPackageName(context, null)
        if (!preferredBrowser.isNullOrBlank()) {
            customTabsIntent.intent.setPackage(preferredBrowser)
        }

        return try {
            customTabsIntent.launchUrl(context, Uri.parse(url))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
