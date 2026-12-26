package dev.sabih.ledgerlite.web;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

/** Decides whether a request was made to, and by, one of the names this app is served under. */
final class LocalRequests {
    private LocalRequests() {}

    /** The API has no login, so a page from another site must not be able to call it through the browser. */
    static boolean allowed(String host, String origin, Set<String> names) {
        if (!names.contains(hostName(host))) return false;
        if (origin == null) return true; // not sent by curl, or by browsers on same-origin GETs
        try {
            String o = URI.create(origin).getHost();
            return o != null && names.contains(o.toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String hostName(String host) {
        if (host == null) return "";
        return host.replaceFirst(":\\d+$", "").toLowerCase(Locale.ROOT);
    }
}
