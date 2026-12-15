package berlin.yuna.natsserver;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.stream.Stream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Optional.ofNullable;

public final class UpstreamApi {

    private UpstreamApi() {
    }

    /**
     * Reads a resource from the upstream NATS Streaming repository on the configured CI API.
     *
     * @param path resource path beginning with a slash
     * @return the UTF-8 response body
     * @throws IOException if the request or response fails
     */
    public static String get(final String path) throws IOException {
        final String apiUrl = Stream.of(System.getProperty("GITHUB_API_URL"), System.getenv("GITHUB_API_URL"))
                .filter(value -> value != null && !value.isBlank())
                .findFirst().orElse("https://api.github.com").strip();
        int end = apiUrl.length();
        while (end > 0 && apiUrl.charAt(end - 1) == '/') end--;
        final URI uri = URI.create(apiUrl.substring(0, end) + "/repos/nats-io/nats-streaming-server" + path);
        final var connection = (HttpURLConnection) uri.toURL().openConnection();
        try {
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(10_000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "YunaBraskaRestClient");
            ofNullable(System.getProperty("GITHUB_TOKEN", System.getenv("GITHUB_TOKEN")))
                    .or(() -> ofNullable(System.getProperty("CI_TOKEN", System.getenv("CI_TOKEN"))))
                    .or(() -> ofNullable(System.getProperty("CI_TOKEN_WORKFLOW", System.getenv("CI_TOKEN_WORKFLOW"))))
                    .ifPresent(token -> connection.setRequestProperty("Authorization", "Bearer " + token));
            final int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("Upstream API GET " + path + " returned HTTP " + status);
            }
            try (final var response = connection.getInputStream()) {
                return new String(response.readAllBytes(), UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
