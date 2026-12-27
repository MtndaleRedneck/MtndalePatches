/*
 * Copyright 2026 amfakh
 * SPDX-License-Identifier: GPL-3.0-only
 */

package app.fakh.extension.github;

import android.net.Uri;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The signed-in account's token, as the app last used it for each API host. It never leaves the app. */
@SuppressWarnings("unused")
public final class ApiToken {
    // Per API host, the token of the account that sent the latest request there.
    private static final Map<String, String> TOKENS = new ConcurrentHashMap<>();
    private static final java.util.Set<String> MIXED = ConcurrentHashMap.newKeySet();

    private ApiToken() {
    }

    /**
     * Captures an account's token from the header the app signs an API request with.
     *
     * @param token   The account's token.
     * @param address The request's address.
     */
    public static void captureAuth(String token, Object address) {
        String host = Uri.parse(String.valueOf(address)).getHost();
        if (host == null || token == null || token.isEmpty()) return;
        String known = TOKENS.putIfAbsent(host, token);
        // A second account signed a request: which one is on screen is unknown, so neither token is used.
        if (known != null && !known.equals(token)) MIXED.add(host);
    }

    /** The token for an API address, or null before the app signed a request to its host. */
    static String token(Uri address) {
        String host = address.getHost();
        return host == null || MIXED.contains(host) ? null : TOKENS.get(host);
    }
}
