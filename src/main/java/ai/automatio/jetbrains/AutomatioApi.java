package ai.automatio.jetbrains;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.intellij.util.io.HttpRequests;
import com.intellij.util.io.RequestBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The calls to automatio.ai. They block, so they never run on the thread that draws the IDE. */
final class AutomatioApi {
    static final String BASE_URL = "https://automatio.ai";
    static final String KEYS_URL = BASE_URL + "/integrations?tab=api-keys";
    /** The most characters a task can hold. */
    static final int LONGEST_GOAL = 25_000;

    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 90_000;
    private static final Gson GSON = new Gson();

    record Task(@NotNull String jobId, @NotNull String status, @Nullable String result, boolean isWithheld) {}

    record Page(@NotNull String url, @Nullable String title, @NotNull String content) {}

    record Hit(@NotNull String url, @Nullable String title, @Nullable String description) {}

    /** A refused call, or one without an answer. The message is meant for the user. */
    static final class ApiException extends Exception {
        /** The HTTP status, or 0 when there was no answer. */
        final int status;

        ApiException(@NotNull String message, int status) {
            super(message);
            this.status = status;
        }

        /** True when the same call can work a moment later. */
        boolean isPassing() {
            return status == 0 || status == 429 || status >= 500;
        }
    }

    private final String key;
    private final String baseUrl;

    AutomatioApi(@NotNull String key) {
        // The property exists for the tests, which run against a stand-in on this computer.
        this(key, System.getProperty("automatio.api.url", BASE_URL));
    }

    AutomatioApi(@NotNull String key, @NotNull String baseUrl) {
        this.key = key;
        this.baseUrl = baseUrl;
    }

    /** Costs nothing: the call that tests a key. */
    void testKey() throws ApiException {
        call("/api/v1/me", null);
    }

    /** The same {@code requestId} again returns the task that was started the first time, never a second one. */
    @NotNull Task startTask(@NotNull String goal, @NotNull String requestId) throws ApiException {
        return toTask(call("/api/v1/agent", Map.of("goal", goal, "idempotencyKey", requestId)));
    }

    @NotNull Task getTask(@NotNull String jobId) throws ApiException {
        return toTask(call("/api/v1/agent/" + URLEncoder.encode(jobId, StandardCharsets.UTF_8), null));
    }

    @NotNull Page readPage(@NotNull String url) throws ApiException {
        JsonObject page = tool("web_read_url", Map.of("url", url));
        String content = text(page, "content");
        if (content == null || content.isBlank()) throw new ApiException("This page has no text that can be read.", 502);
        return new Page(url, text(page, "title"), content);
    }

    @NotNull List<Hit> search(@NotNull String query) throws ApiException {
        List<Hit> hits = new ArrayList<>();
        JsonElement results = tool("web_search", Map.of("query", query)).get("results");
        if (results != null && results.isJsonArray()) {
            for (JsonElement result : results.getAsJsonArray()) {
                JsonObject hit = result.getAsJsonObject();
                String url = text(hit, "url");
                if (url != null) hits.add(new Hit(url, text(hit, "title"), text(hit, "description")));
            }
        }
        return hits;
    }

    private @NotNull JsonObject tool(@NotNull String name, @NotNull Map<String, String> input) throws ApiException {
        JsonObject answer = call("/api/v1/tools/" + name, input);
        if (answer.has("_storedFull")) {
            throw new ApiException("This page is too long to be handed over whole. Start a task about it instead.", 413);
        }
        if (!(answer.get("data") instanceof JsonObject data)) {
            String said = text(answer, "error");
            throw new ApiException(said != null ? said : "Automatio returned no data.", 502);
        }
        return data;
    }

    private static @NotNull Task toTask(@NotNull JsonObject answer) throws ApiException {
        String jobId = text(answer, "jobId");
        String status = text(answer, "status");
        if (jobId == null || status == null) throw unreadable();
        return new Task(jobId, status, text(answer, "result"), text(answer, "resultWithheld") != null);
    }

    private @NotNull JsonObject call(@NotNull String path, @Nullable Map<String, String> body) throws ApiException {
        String url = baseUrl + path;
        RequestBuilder request = body == null ? HttpRequests.request(url) : HttpRequests.post(url, "application/json");
        int[] status = {0};
        String said;
        try {
            said = request
                .connectTimeout(CONNECT_TIMEOUT_MS)
                .readTimeout(READ_TIMEOUT_MS)
                .throwStatusCodeException(false)
                .gzip(false)
                // A key must not travel on to another address.
                .redirectLimit(1)
                .userAgent("automatio-jetbrains/1.0.0")
                .accept("application/json")
                .tuner(connection -> connection.setRequestProperty("Authorization", "Bearer " + key))
                .connect(sent -> {
                    if (body != null) sent.write(GSON.toJson(body));
                    HttpURLConnection connection = (HttpURLConnection) sent.getConnection();
                    status[0] = connection.getResponseCode();
                    try (InputStream stream = status[0] < 400 ? connection.getInputStream() : connection.getErrorStream()) {
                        return stream == null ? "" : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    }
                });
        } catch (IOException noAnswer) {
            throw new ApiException("Could not reach Automatio. Check your internet connection.", 0);
        }

        JsonObject answer;
        try {
            answer = JsonParser.parseString(said) instanceof JsonObject object ? object : null;
        } catch (JsonParseException notJson) {
            answer = null;
        }
        if (status[0] >= 300) throw refusal(answer, status[0]);
        if (answer == null) throw unreadable();
        return answer;
    }

    private static @NotNull ApiException refusal(@Nullable JsonObject answer, int status) {
        String said = answer == null ? null : text(answer, "error");
        if (said == null) said = "Automatio answered with status " + status + ".";
        String action = answer != null && answer.get("remedy") instanceof JsonObject remedy ? text(remedy, "action") : null;
        return new ApiException(action == null ? said : said.replaceAll("[.!]?$", ".") + " " + action, status);
    }

    private static @NotNull ApiException unreadable() {
        return new ApiException("Automatio sent an answer that could not be read. Try again.", 502);
    }

    private static @Nullable String text(@NotNull JsonObject object, @NotNull String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }
}
