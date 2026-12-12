package dev.luisb.tiktokminecraftinteractions.bridge;

import dev.luisb.tiktokminecraftinteractions.TikTokMinecraftInteractionsPlugin;
import dev.luisb.tiktokminecraftinteractions.chat.ChatMessage;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.client.TikTokLive;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class TikTokLiveConnector {
    private final TikTokMinecraftInteractionsPlugin plugin;
    private final Consumer<ChatMessage> messageHandler;
    private final AtomicBoolean connecting = new AtomicBoolean();
    private final AtomicBoolean reconnectScheduled = new AtomicBoolean();

    private volatile LiveClient liveClient;
    private volatile boolean closed;

    public TikTokLiveConnector(
            TikTokMinecraftInteractionsPlugin plugin,
            Consumer<ChatMessage> messageHandler
    ) {
        this.plugin = plugin;
        this.messageHandler = messageHandler;
    }

    public void start() {
        String username = plugin.getConfig().getString("tiktok.username", "").trim().replaceFirst("^@", "");
        if (username.isBlank()) {
            plugin.getLogger().warning("TikTok is not configured; set tiktok.username in config.yml.");
            return;
        }

        String apiKey = plugin.getConfig().getString("tiktok.api-key", "").trim();
        try {
            liveClient = TikTokLive.newClient(username)
                    .configure(settings -> {
                        settings.setPrintToConsole(false);
                        if (!apiKey.isBlank()) settings.setApiKey(apiKey);
                    })
                    .onConnected((client, event) ->
                            plugin.getLogger().info("Connected directly to TikTok LIVE @" + username + "."))
                    .onComment((client, event) -> {
                        if (event.getUser() == null) return;
                        String tiktokUsername = event.getUser().getName();
                        String displayName = event.getUser().getProfileName();
                        String text = cleanText(event.getText());
                        if (tiktokUsername == null || tiktokUsername.isBlank() || text.isBlank()) return;

                        ChatMessage message = new ChatMessage(
                                "chat",
                                "tiktok",
                                tiktokUsername.replaceFirst("^@", ""),
                                displayName == null || displayName.isBlank() ? tiktokUsername : displayName,
                                text
                        );
                        plugin.getServer().getScheduler().runTask(
                                plugin,
                                () -> messageHandler.accept(message)
                        );
                    })
                    .onDisconnected((client, event) -> scheduleReconnect(client))
                    .onError((client, event) -> {
                        Throwable error = event.getException();
                        String errorType = error == null ? "unknown error" : error.getClass().getSimpleName();
                        plugin.getLogger().warning("TikTok LIVE reported " + errorType
                                + "; detailed error text is hidden to protect credentials.");
                    })
                    .build();

            connect(liveClient);
        } catch (RuntimeException ignored) {
            plugin.getLogger().severe("Could not initialize the TikTok LIVE client.");
        }
    }

    private void connect(LiveClient client) {
        if (closed || !connecting.compareAndSet(false, true)) return;
        client.connectAsync().whenComplete((connectedClient, error) -> {
            connecting.set(false);
            if (closed) return;
            if (error != null) {
                plugin.getLogger().warning("TikTok LIVE connection failed ("
                        + error.getClass().getSimpleName()
                        + "); check the LIVE username and signing configuration.");
                scheduleReconnect(client);
            } else {
                liveClient = connectedClient;
                reconnectScheduled.set(false);
            }
        });
    }

    private void scheduleReconnect(LiveClient client) {
        if (closed || !reconnectScheduled.compareAndSet(false, true)) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            reconnectScheduled.set(false);
            connect(client);
        }, 600L);
    }

    private String cleanText(String value) {
        if (value == null) return "";
        String text = value.replaceAll("[\\p{Cntrl}]+", " ").trim();
        return text.length() > 500 ? text.substring(0, 500) : text;
    }

    public void close() {
        closed = true;
        LiveClient current = liveClient;
        if (current != null) current.disconnect();
    }
}
