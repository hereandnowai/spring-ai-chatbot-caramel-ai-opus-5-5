package ai.caramel.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A plain HTTP client for tests that run on a real port (tasks.md, "Real-HTTP tests").
 *
 * <p>It has no {@code CookieManager}, because a cookie manager would silently drop {@code Secure}
 * cookies over plain HTTP. Tests carry cookies explicitly with {@link Cookies}. Every request sends
 * a random {@code X-Forwarded-For}, so tests that set {@code support.rate-limit.trust-forwarded-for=true}
 * never use up each other's per-address limits.
 *
 * <p>Never print a {@link Response} or a {@link Cookies} value: they hold session IDs and CSRF
 * tokens.
 */
public final class AuthHttpTestClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final int port;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public AuthHttpTestClient(int port) {
        this.port = port;
    }

    /** A response, with helpers to read the cookies it sets. */
    public record Response(int status, HttpHeaders headers, String body) {

        /** Every {@code Set-Cookie} header value. */
        public List<String> setCookies() {
            return headers.allValues("Set-Cookie");
        }

        /** The value the last {@code Set-Cookie} for {@code name} sets, if any. */
        public Optional<String> cookie(String name) {
            Optional<String> value = Optional.empty();
            for (String header : setCookies()) {
                String pair = header.split(";", 2)[0].trim();
                int eq = pair.indexOf('=');
                if (eq > 0 && pair.substring(0, eq).trim().equals(name)) {
                    value = Optional.of(pair.substring(eq + 1).trim());
                }
            }
            return value;
        }

        @Override
        public String toString() {
            return "Response[status=" + status + "]";
        }
    }

    /** The cookies a browser would send. A {@code null} value is left out. */
    public record Cookies(String jsessionId, String xsrfToken) {

        public static final Cookies NONE = new Cookies(null, null);

        /** The {@code Cookie} header value, or empty when there is nothing to send. */
        public String header() {
            List<String> parts = new ArrayList<>();
            if (jsessionId != null) {
                parts.add("JSESSIONID=" + jsessionId);
            }
            if (xsrfToken != null) {
                parts.add("XSRF-TOKEN=" + xsrfToken);
            }
            return String.join("; ", parts);
        }

        @Override
        public String toString() {
            return "Cookies[jsessionId=" + (jsessionId == null ? "none" : "set")
                    + ", xsrfToken=" + (xsrfToken == null ? "none" : "set") + "]";
        }
    }

    public Response get(String path, Cookies cookies) throws IOException, InterruptedException {
        return send(request(path, cookies, false).GET());
    }

    public Response postJson(String path, String json, Cookies cookies, boolean sendXsrfHeader)
            throws IOException, InterruptedException {
        return send(request(path, cookies, sendXsrfHeader)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)));
    }

    public Response delete(String path, Cookies cookies, boolean sendXsrfHeader)
            throws IOException, InterruptedException {
        return send(request(path, cookies, sendXsrfHeader).DELETE());
    }

    /**
     * What a visitor's first page load gets: calls {@code GET /api/auth/me} and returns the
     * {@code XSRF-TOKEN} it sets, with no session.
     */
    public Cookies visitorCookies() throws IOException, InterruptedException {
        Response me = get("/api/auth/me", Cookies.NONE);
        String token = me.cookie("XSRF-TOKEN")
                .orElseThrow(() -> new AssertionError("GET /api/auth/me set no XSRF-TOKEN cookie"));
        return new Cookies(null, token);
    }

    /**
     * Signs up as a browser would: visitor cookies first, then the JSON body with the
     * {@code X-XSRF-TOKEN} header. Asserts a {@code 2xx} and returns the session and the rotated token.
     */
    public Cookies register(String email, String password) throws IOException, InterruptedException {
        return signIn("/api/auth/register", email, password);
    }

    /** Signs in as a browser would. Asserts a {@code 2xx} and returns the new session and token. */
    public Cookies login(String email, String password) throws IOException, InterruptedException {
        return signIn("/api/auth/login", email, password);
    }

    /** {@code POST /api/auth/logout} with these cookies and the {@code X-XSRF-TOKEN} header. */
    public Response logout(Cookies c) throws IOException, InterruptedException {
        return send(request("/api/auth/logout", c, true).POST(HttpRequest.BodyPublishers.noBody()));
    }

    private Cookies signIn(String path, String email, String password)
            throws IOException, InterruptedException {
        String json = "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
        Response response = postJson(path, json, visitorCookies(), true);
        if (response.status() < 200 || response.status() > 299) {
            // The body is a fixed ApiError; the password is never echoed.
            throw new AssertionError(path + " answered " + response.status());
        }
        String session = response.cookie("JSESSIONID")
                .orElseThrow(() -> new AssertionError(path + " set no JSESSIONID cookie"));
        String token = response.cookie("XSRF-TOKEN")
                .filter(value -> !value.isEmpty())
                .orElseThrow(() -> new AssertionError(path + " set no new XSRF-TOKEN cookie"));
        return new Cookies(session, token);
    }

    private HttpRequest.Builder request(String path, Cookies cookies, boolean sendXsrfHeader) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(TIMEOUT)
                .header("X-Forwarded-For", randomAddress());
        Cookies c = cookies == null ? Cookies.NONE : cookies;
        if (!c.header().isEmpty()) {
            builder.header("Cookie", c.header());
        }
        if (sendXsrfHeader && c.xsrfToken() != null) {
            builder.header("X-XSRF-TOKEN", c.xsrfToken());
        }
        return builder;
    }

    private Response send(HttpRequest.Builder builder) throws IOException, InterruptedException {
        HttpResponse<String> response = http.send(
                builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new Response(response.statusCode(), response.headers(), response.body());
    }

    private static String randomAddress() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        return "10." + r.nextInt(256) + "." + r.nextInt(256) + "." + r.nextInt(1, 255);
    }
}
