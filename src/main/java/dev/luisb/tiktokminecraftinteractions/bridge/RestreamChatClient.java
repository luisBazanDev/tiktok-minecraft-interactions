package dev.luisb.tiktokminecraftinteractions.bridge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luisb.tiktokminecraftinteractions.TikTokMinecraftInteractionsPlugin;
import dev.luisb.tiktokminecraftinteractions.chat.ChatMessage;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class RestreamChatClient implements WebSocket.Listener {
    private static final int MAX_MESSAGE_LENGTH = 16_384;
    private static final Map<Integer, String> PLATFORMS = Map.ofEntries(
            Map.entry(2, "Twitch"),
            Map.entry(13, "YouTube"),
            Map.entry(19, "Facebook"),
            Map.entry(20, "Facebook"),
            Map.entry(24, "DLive"),
            Map.entry(25, "Discord"),
            Map.entry(26, "LinkedIn"),
            Map.entry(27, "Trovo"),
            Map.entry(28, "X"),
            Map.entry(29, "Kick"),
            Map.entry(33, "Rumble")
    );

    private final TikTokMinecraftInteractionsPlugin plugin;
    private final Consumer<ChatMessage> messageHandler;
    private final HttpClient httpClient;
    private final Path tokenFile;
    private final String clientId;
    private final String clientSecret;
    private final AtomicBoolean connecting = new AtomicBoolean();
    private final AtomicBoolean reconnectScheduled = new AtomicBoolean();
    private final StringBuilder fragments = new StringBuilder();

    private volatile WebSocket socket;
    private volatile boolean closed;
    private volatile String accessToken = "";
    private volatile String refreshToken = "";
    private volatile long accessTokenExpiresAt;
    private volatile long lastHeartbeatAt;

    public RestreamChatClient(
            TikTokMinecraftInteractionsPlugin plugin,
            Consumer<ChatMessage> messageHandler
    ) {
        this.plugin = plugin;
        this.messageHandler = messageHandler;
        this.clientId = plugin.getConfig().getString("restream.client-id", "").trim();
        this.clientSecret = plugin.getConfig().getString("restream.client-secret", "").trim();
        this.tokenFile = plugin.getDataFolder().toPath().resolve("restream-tokens.json");
        this.accessToken = plugin.getConfig().getString("restream.access-token", "").trim();
        this.refreshToken = plugin.getConfig().getString("restream.refresh-token", "").trim();
        this.accessTokenExpiresAt = plugin.getConfig().getLong("restream.expires-at", 0);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        loadTokens();
    }

    public void connect() {
        if (closed || socket != null || !connecting.compareAndSet(false, true)) return;
        CompletableFuture.runAsync(() -> {
            try {
                String token = usableAccessToken();
                if (token.isBlank()) {
                    plugin.getLogger().warning(
                            "Restream is not authenticated; configure its OAuth client and tokens in config.yml."
                    );
                    connecting.set(false);
                    return;
                }

                URI uri = URI.create(
                        "wss://chat.api.restream.io/ws?accessToken="
                                + URLEncoder.encode(token, StandardCharsets.UTF_8)
                );
                httpClient.newWebSocketBuilder()
                        .connectTimeout(Duration.ofSeconds(10))
                        .buildAsync(uri, this)
                        .whenComplete((connectedSocket, error) -> {
                            connecting.set(false);
                            if (error != null) {
                                plugin.getLogger().warning("Restream connection failed; retrying.");
                                scheduleReconnect();
                            } else {
                                socket = connectedSocket;
                                reconnectScheduled.set(false);
                            }
                        });
            } catch (Exception exception) {
                connecting.set(false);
                plugin.getLogger().warning("Could not prepare Restream connection.");
                if (!refreshToken.isBlank()) scheduleReconnect();
            }
        });
    }

    private String usableAccessToken() throws Exception {
        if (!accessToken.isBlank()
                && accessTokenExpiresAt > 0
                && accessTokenExpiresAt - System.currentTimeMillis() > 90_000) {
            return accessToken;
        }
        if (refreshToken.isBlank() || clientId.isBlank() || clientSecret.isBlank()) {
            return !accessToken.isBlank()
                    && (accessTokenExpiresAt == 0 || accessTokenExpiresAt > System.currentTimeMillis())
                    ? accessToken
                    : "";
        }
        refreshAccessToken();
        return accessToken;
    }

    private synchronized void refreshAccessToken() throws Exception {
        String basic = Base64.getEncoder().encodeToString(
                (clientId + ":" + clientSecret).getBytes(StandardCharsets.UTF_8)
        );
        String body = "grant_type=refresh_token&refresh_token="
                + URLEncoder.encode(refreshToken, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.restream.io/oauth/token"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Basic " + basic)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Restream token refresh returned HTTP " + response.statusCode() + ".");
        }

        JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
        accessToken = stringValue(json, "access_token", stringValue(json, "accessToken", ""));
        refreshToken = stringValue(json, "refresh_token", stringValue(json, "refreshToken", refreshToken));
        if (accessToken.isBlank()) throw new IOException("Restream returned no access token.");

        long expiresIn = longValue(json, "expires_in", longValue(json, "accessTokenExpiresIn", 3600));
        long expires = longValue(json, "expires", 0);
        accessTokenExpiresAt = expires > 0 ? expires * 1000 : System.currentTimeMillis() + expiresIn * 1000;
        saveTokens();
    }

    private void loadTokens() {
        if (!Files.isRegularFile(tokenFile)) return;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(tokenFile)).getAsJsonObject();
            String savedAccessToken = stringValue(json, "accessToken", "");
            String savedRefreshToken = stringValue(json, "refreshToken", "");
            if (!savedAccessToken.isBlank()) accessToken = savedAccessToken;
            if (!savedRefreshToken.isBlank()) refreshToken = savedRefreshToken;
            long savedExpiry = longValue(json, "expiresAt", 0);
            if (savedExpiry > 0) accessTokenExpiresAt = savedExpiry;
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not read Restream token file: " + exception.getMessage());
        }
    }

    private void saveTokens() throws IOException {
        Files.createDirectories(tokenFile.getParent());
        JsonObject json = new JsonObject();
        json.addProperty("accessToken", accessToken);
        json.addProperty("refreshToken", refreshToken);
        json.addProperty("expiresAt", accessTokenExpiresAt);
        Path temporaryFile = tokenFile.resolveSibling(tokenFile.getFileName() + ".tmp");
        Files.writeString(temporaryFile, json.toString(), StandardCharsets.UTF_8);
        try {
            Files.setPosixFilePermissions(temporaryFile, EnumSet.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
            ));
        } catch (UnsupportedOperationException ignored) {
            // Some filesystems do not support POSIX file permissions.
        }
        try {
            Files.move(temporaryFile, tokenFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporaryFile, tokenFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        socket = webSocket;
        lastHeartbeatAt = System.currentTimeMillis();
        reconnectScheduled.set(false);
        plugin.getLogger().info("Connected directly to Restream Chat.");
        monitorHeartbeat(webSocket);
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        synchronized (fragments) {
            if (fragments.length() + data.length() > MAX_MESSAGE_LENGTH) {
                fragments.setLength(0);
                webSocket.request(1);
                return null;
            }
            fragments.append(data);
            if (last) {
                handleFrame(fragments.toString());
                fragments.setLength(0);
            }
        }
        webSocket.request(1);
        return null;
    }

    private void handleFrame(String frame) {
        try {
            JsonObject action = JsonParser.parseString(frame).getAsJsonObject();
            String actionType = stringValue(action, "action", "");
            if ("heartbeat".equals(actionType)) {
                lastHeartbeatAt = System.currentTimeMillis();
                return;
            }
            if (!"event".equals(actionType)) return;
            JsonObject payload = objectValue(action, "payload");
            JsonObject event = objectValue(payload, "eventPayload");
            JsonObject author = objectValue(event, "author");
            if (author == null || booleanValue(event, "bot")) return;

            String text = cleanText(stringValue(event, "text", stringValue(event, "message", "")));
            if (text.isBlank()) return;

            int sourceId = (int) longValue(payload, "eventSourceId", 0);
            String platform = PLATFORMS.getOrDefault(sourceId, "Restream");
            String displayName = firstNonBlank(
                    stringValue(author, "displayName", ""),
                    stringValue(author, "nickname", ""),
                    stringValue(author, "name", ""),
                    stringValue(author, "username", "")
            );
            String username = firstNonBlank(
                    stringValue(author, "username", ""),
                    stringValue(author, "id", "")
            );
            if (displayName.isBlank()) displayName = "usuario";

            ChatMessage message = new ChatMessage("chat", platform, username, displayName, text);
            plugin.getServer().getScheduler().runTask(plugin, () -> messageHandler.accept(message));
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Ignoring an invalid Restream message.");
        }
    }

    private static JsonObject objectValue(JsonObject object, String key) {
        if (object == null || !object.has(key) || !object.get(key).isJsonObject()) return null;
        return object.getAsJsonObject(key);
    }

    private static String stringValue(JsonObject object, String key, String fallback) {
        if (object == null || !object.has(key)) return fallback;
        JsonElement element = object.get(key);
        return element.isJsonPrimitive() ? element.getAsString() : fallback;
    }

    private static long longValue(JsonObject object, String key, long fallback) {
        if (object == null || !object.has(key)) return fallback;
        try {
            return object.get(key).getAsLong();
        } catch (RuntimeException exception) {
            return fallback;
        }
    }

    private static boolean booleanValue(JsonObject object, String key) {
        return object != null && object.has(key) && object.get(key).isJsonPrimitive()
                && object.get(key).getAsBoolean();
    }

    private static String cleanText(String text) {
        return text.replaceAll("[\\p{Cntrl}]+", " ").trim();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) return value.trim();
        }
        return "";
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        socket = null;
        if (!closed) {
            plugin.getLogger().warning("Restream disconnected (" + statusCode + ").");
            scheduleReconnect();
        }
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        if (!closed) {
            plugin.getLogger().warning("Restream connection error; retrying.");
            scheduleReconnect();
        }
    }

    private void scheduleReconnect() {
        if (closed || !reconnectScheduled.compareAndSet(false, true)) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            reconnectScheduled.set(false);
            connect();
        }, 600L);
    }

    private void monitorHeartbeat(WebSocket connection) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (closed || socket != connection) return;
            if (System.currentTimeMillis() - lastHeartbeatAt > 65_000) {
                connection.abort();
                return;
            }
            monitorHeartbeat(connection);
        }, 300L);
    }

    public void close() {
        closed = true;
        WebSocket currentSocket = socket;
        if (currentSocket != null) currentSocket.sendClose(WebSocket.NORMAL_CLOSURE, "Plugin disabled");
    }
}
