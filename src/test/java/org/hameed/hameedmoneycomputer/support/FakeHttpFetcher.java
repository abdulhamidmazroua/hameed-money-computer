package org.hameed.hameedmoneycomputer.support;

import org.hameed.hameedmoneycomputer.shared.ExternalServiceException;
import org.hameed.hameedmoneycomputer.shared.HttpFetcher;

import java.net.URI;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Stands in for the network in tests: answers only the URL prefixes a test registered, and records every request. */
public class FakeHttpFetcher implements HttpFetcher {

    private final Map<String, Function<URI, String>> routes = new ConcurrentHashMap<>();
    private final List<URI> requests = new CopyOnWriteArrayList<>();

    /** Answers GETs whose URL starts with {@code prefix} (the longest matching prefix wins). */
    public void route(String prefix, Function<URI, String> handler) {
        routes.put(prefix, handler);
    }

    public List<URI> requests() {
        return List.copyOf(requests);
    }

    public void reset() {
        routes.clear();
        requests.clear();
    }

    @Override
    public String get(URI uri) {
        requests.add(uri);
        String url = uri.toString();
        return routes.entrySet().stream()
                .filter(e -> url.startsWith(e.getKey()))
                .max(Comparator.comparingInt(e -> e.getKey().length()))
                .map(e -> e.getValue().apply(uri))
                .orElseThrow(() -> new ExternalServiceException("No fake response for " + uri));
    }

    /** The value of query parameter {@code name}, or null. */
    public static String param(URI uri, String name) {
        String query = uri.getRawQuery();
        if (query == null) {
            return null;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(name)) {
                return java.net.URLDecoder.decode(pair.substring(eq + 1), java.nio.charset.StandardCharsets.UTF_8);
            }
        }
        return null;
    }
}
