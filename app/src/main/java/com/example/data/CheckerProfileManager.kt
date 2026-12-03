package com.example.data

import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

object CheckerProfileManager {

    private val profileNames = arrayOf("rc_checker_browser_1", "rc_checker_browser_2")

    fun attachIsolatedProfile(webView: WebView, slotIndex: Int) {
        val idx = slotIndex.coerceIn(0, 1)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
                val profileName = profileNames[idx]
                WebViewCompat.setProfile(webView, profileName)
                val profile = ProfileStore.getInstance().getProfile(profileName)
                profile?.cookieManager?.setAcceptThirdPartyCookies(webView, true)
                ensureEnglishLocaleCookie(profile?.cookieManager)
                return
            } catch (_: Exception) {}
        }
        // Fallback when MULTI_PROFILE is unavailable
        ensureEnglishLocaleCookie(CookieManager.getInstance())
    }

    fun clearBrowserSlotData(webView: WebView?, slotIndex: Int, onCleared: () -> Unit) {
        val idx = slotIndex.coerceIn(0, 1)
        try {
            webView?.apply {
                stopLoading()
                clearCache(true)
                clearFormData()
                clearHistory()
            }
        } catch (_: Exception) {}

        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
                val profile: Profile? = ProfileStore.getInstance().getProfile(profileNames[idx])
                if (profile != null) {
                    try {
                        profile.webStorage.deleteAllData()
                    } catch (_: Exception) {}
                    profile.cookieManager.removeAllCookies {
                        ensureEnglishLocaleCookie(profile.cookieManager)
                        onCleared()
                    }
                    return
                }
            } catch (_: Exception) {}
        }

        // Fallback if MULTI_PROFILE is not supported on the device WebView APK
        try {
            WebStorage.getInstance().deleteAllData()
        } catch (_: Exception) {}
        onCleared()
    }

    private fun ensureEnglishLocaleCookie(cm: CookieManager?) {
        if (cm == null) return
        try {
            cm.setAcceptCookie(true)
            val cookie = "locale=en_US; path=/; domain=${Z.FB_COOKIE_DOMAIN}"
            cm.setCookie(Z.FACEBOOK_LIMITED_ROOT_URL, cookie)
            cm.setCookie(Z.FACEBOOK_ROOT_URL, cookie)
            cm.flush()
        } catch (_: Exception) {}
    }
}
