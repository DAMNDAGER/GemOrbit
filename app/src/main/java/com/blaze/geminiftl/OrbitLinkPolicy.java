package com.blaze.geminiftl;

import android.net.Uri;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Pure URL routing policy deciding which user-initiated HTTP(S) navigations stay inside
 * GemOrbit's WebView sandbox (app origins + Google sign-in/OAuth/account flows) versus
 * opening directly in the system default browser so active chats are never displaced.
 */
final class OrbitLinkPolicy {

    private static final Set<String> IN_APP_HOSTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "gemini.google.com",
            "antigravity.google.com",
            "antigravity.static.usercontent.goog",
            "accounts.google.com",
            "accounts.youtube.com",
            "myaccount.google.com",
            "gds.google.com",
            "consent.google.com",
            "consent.youtube.com",
            "ogs.google.com",
            "signin.google.com",
            "oauth2.googleapis.com"
    )));

    private OrbitLinkPolicy() {}

    static boolean isInAppHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.US);
        return IN_APP_HOSTS.contains(h)
                || h.endsWith(".gemini.google.com")
                || h.endsWith(".antigravity.google.com");
    }

    static boolean isInAppUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        try {
            Uri uri = Uri.parse(url);
            return isInAppHost(uri.getHost());
        } catch (Exception ignored) {
            return false;
        }
    }

    static boolean isHttpOrHttps(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.US);
        return lower.startsWith("http://") || lower.startsWith("https://");
    }

    /**
     * Only routes user-initiated navigations away from Gemini/Antigravity to third-party
     * HTTP(S) destinations. Never intercepts sign-in, OAuth, or enterprise SSO redirects.
     */
    static boolean shouldOpenExternally(String currentPageUrl, String targetUrl, boolean hasUserGesture) {
        if (!hasUserGesture || !isHttpOrHttps(targetUrl)) return false;
        if (currentPageUrl == null) return false;
        boolean onAppOrigin = currentPageUrl.startsWith("https://gemini.google.com")
                || currentPageUrl.startsWith("https://antigravity.google.com");
        if (!onAppOrigin) return false;
        return !isInAppUrl(targetUrl);
    }
}
