package org.hameed.hameedmoneycomputer.shared;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** {@link HttpFetcher} on the JDK HTTP client. Sends no identifying data beyond a generic user agent. */
@Component
class JdkHttpFetcher implements HttpFetcher {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Override
    public String get(URI uri) {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .header("User-Agent", "hmc")
                .GET()
                .build();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new ExternalServiceException(uri.getHost() + " answered HTTP " + response.statusCode() + detail(response.body()));
            }
            return response.body();
        } catch (IOException e) {
            throw new ExternalServiceException("Could not reach " + uri.getHost() + ": " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ExternalServiceException("Interrupted while reading " + uri.getHost(), e);
        }
    }

    /** A short JSON error body (e.g. {"message": "invalid currency"}) is worth showing; HTML pages are not. */
    private static String detail(String body) {
        if (body == null || !body.stripLeading().startsWith("{")) {
            return "";
        }
        String compact = body.strip().replaceAll("\\s+", " ");
        return ": " + (compact.length() > 200 ? compact.substring(0, 200) + "..." : compact);
    }
}
