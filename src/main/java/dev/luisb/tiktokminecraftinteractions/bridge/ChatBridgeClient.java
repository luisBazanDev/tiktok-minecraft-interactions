package dev.luisb.tiktokminecraftinteractions.bridge;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luisb.tiktokminecraftinteractions.TikTokMinecraftInteractionsPlugin;
import dev.luisb.tiktokminecraftinteractions.chat.ChatMessage;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class ChatBridgeClient implements WebSocket.Listener {
    private static final int MAX_MESSAGE_LENGTH = 16_384;

    private final TikTokMinecraftInteractionsPlugin plugin;
    private final URI uri;
    private final String token;
    private final Consumer<ChatMessage> messageHandler;
    private final HttpClient httpClient;
    private final AtomicBoolean reconnectScheduled = new AtomicBoolean();
    private final StringBuilder fragments = new StringBuilder();

    private volatile WebSocket socket;
    private volatile boolean closed;

    public ChatBridgeClient(
            TikTokMinecraftInteractionsPlugin plugin,
            String url,
            String token,
            Consumer<ChatMessage> messageHandler
    ) {
        this.plugin = plugin;
        this.uri = URI.create(url);
        this.token = token;
        this.messageHandler = messageHandler;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public void connect() {
        if (closed) return;
        httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .header("Authorization", "Bearer " + token)
                .buildAsync(uri, this)
                .whenComplete((connectedSocket, error) -> {
                    if (error != null) {
                        plugin.getLogger().warning("Chat bridge connection failed: " + error.getMessage());
                        scheduleReconnect();
                    } else {
                        socket = connectedSocket;
                        reconnectScheduled.set(false);
                    }
                });
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        socket = webSocket;
        reconnectScheduled.set(false);
        plugin.getLogger().info("Connected to the TikTok/Restream chat bridge.");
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
            JsonObject json = JsonParser.parseString(frame).getAsJsonObject();
            ChatMessage message = new ChatMessage(
                    readString(json, "type"),
                    readString(json, "platform"),
                    readString(json, "username"),
                    readString(json, "displayName"),
                    readString(json, "message")
            );
            plugin.getServer().getScheduler().runTask(plugin, () -> messageHandler.accept(message));
        } catch (RuntimeException exception) {
            plugin.getLogger().warning("Ignoring an invalid chat bridge message.");
        }
    }

    private String readString(JsonObject json, String key) {
        return json.has(key) && json.get(key).isJsonPrimitive()
                ? json.get(key).getAsString()
                : "";
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        socket = null;
        if (!closed) {
            plugin.getLogger().warning("Chat bridge disconnected (" + statusCode + ").");
            scheduleReconnect();
        }
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        if (!closed) {
            plugin.getLogger().warning("Chat bridge error: " + error.getMessage());
            scheduleReconnect();
        }
    }

    private void scheduleReconnect() {
        if (closed || !reconnectScheduled.compareAndSet(false, true)) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            reconnectScheduled.set(false);
            connect();
        }, 100L);
    }

    public void close() {
        closed = true;
        WebSocket currentSocket = socket;
        if (currentSocket != null) currentSocket.sendClose(WebSocket.NORMAL_CLOSURE, "Plugin disabled");
    }
}
