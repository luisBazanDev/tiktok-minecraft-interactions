package dev.luisb.tiktokminecraftinteractions.bridge;

import dev.luisb.tiktokminecraftinteractions.TikTokMinecraftInteractionsPlugin;
import dev.luisb.tiktokminecraftinteractions.chat.ChatMessage;
import io.github.jwdeveloper.tiktok.api.http.LiveHttpClient;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.client.TikTokLive;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class TikTokLiveConnector {
    private final TikTokMinecraftInteractionsPlugin plugin;
    private final Consumer<ChatMessage> messageHandler;
    private final AtomicBoolean connecting = new AtomicBoolean();
    private final AtomicBoolean checkingStatus = new AtomicBoolean();
    private final AtomicBoolean statusCheckScheduled = new AtomicBoolean();

    private volatile String username;
    private volatile String apiKey;
    private volatile LiveHttpClient statusHttpClient;
    private volatile LiveClient liveClient;
    private volatile boolean connected;
    private volatile boolean offlineStatusLogged;
    private volatile boolean closed;

    public TikTokLiveConnector(
            TikTokMinecraftInteractionsPlugin plugin,
            Consumer<ChatMessage> messageHandler
    ) {
        this.plugin = plugin;
        this.messageHandler = messageHandler;
    }

    public void start() {
        username = plugin.getConfig().getString("tiktok.username", "").trim().replaceFirst("^@", "");
        if (username.isBlank()) {
            plugin.getLogger().warning("TikTok is not configured; set tiktok.username in config.yml.");
            return;
        }

        apiKey = plugin.getConfig().getString("tiktok.api-key", "").trim();
        statusHttpClient = TikTokLive.requests();
        plugin.getLogger().info("Waiting for TikTok LIVE @" + username + "; checking once per minute.");
        checkLiveStatus();
    }

    private void checkLiveStatus() {
        if (closed || connected || connecting.get() || !checkingStatus.compareAndSet(false, true)) return;

        LiveHttpClient httpClient = statusHttpClient;
        if (httpClient == null) {
            checkingStatus.set(false);
            return;
        }

        CompletableFuture.supplyAsync(
                () -> httpClient.fetchLiveUserData(username).isLiveOnline()
        ).whenComplete((online, error) -> {
            checkingStatus.set(false);
            if (closed) return;

            if (error != null) {
                plugin.getLogger().warning("Could not check TikTok LIVE status; retrying in one minute.");
                scheduleStatusCheck();
                return;
            }

            if (Boolean.TRUE.equals(online)) {
                offlineStatusLogged = false;
                connectToLive();
            } else {
                if (!offlineStatusLogged) {
                    plugin.getLogger().info("TikTok LIVE @" + username
                            + " is offline; the plugin will keep checking every minute.");
                    offlineStatusLogged = true;
                }
                scheduleStatusCheck();
            }
        });
    }

    private void connectToLive() {
        if (closed || connecting.get() || connected) return;
        try {
            LiveClient client = liveClient;
            if (client == null) {
                client = TikTokLive.newClient(username)
                        .configure(settings -> {
                            settings.setPrintToConsole(false);
                            if (!apiKey.isBlank()) settings.setApiKey(apiKey);
                        })
                        .onConnected((live, event) -> {
                            if (closed) return;
                            connected = true;
                            plugin.getLogger().info("Connected directly to TikTok LIVE @" + username + ".");
                        })
                        .onComment((live, event) -> {
                            if (event.getUser() == null) return;
                            String tiktokUsername = event.getUser().getName();
                            String displayName = event.getUser().getProfileName();
                            String text = cleanText(event.getText());
                            if (tiktokUsername == null || tiktokUsername.isBlank() || text.isBlank()) return;

                            publishTikTokEvent("chat", tiktokUsername, displayName, text);
                        })
                        .onJoin((live, event) -> {
                            if (event.getUser() == null) return;
                            String tiktokUsername = event.getUser().getName();
                            String displayName = event.getUser().getProfileName();
                            if (tiktokUsername == null || tiktokUsername.isBlank()) return;
                            publishTikTokEvent("join", tiktokUsername, displayName, "");
                        })
                        .onGift((live, event) -> {
                            if (event.getUser() == null || event.getGift() == null) return;
                            String tiktokUsername = event.getUser().getName();
                            String displayName = event.getUser().getProfileName();
                            if (tiktokUsername == null || tiktokUsername.isBlank()) return;

                            String giftName = cleanText(event.getGift().getName());
                            if (giftName.isBlank()) return;
                            int count = Math.max(1, event.getCombo());
                            String giftText = count > 1 ? giftName + " ×" + count : giftName;
                            publishTikTokEvent("gift", tiktokUsername, displayName, giftText);
                        })
                        .onLiveEnded((live, event) -> onDisconnected())
                        .onDisconnected((live, event) -> onDisconnected())
                        .onError((live, event) -> {
                            Throwable connectionError = event.getException();
                            String errorType = connectionError == null
                                    ? "unknown error"
                                    : connectionError.getClass().getSimpleName();
                            plugin.getLogger().warning("TikTok LIVE reported " + errorType
                                    + "; detailed error text is hidden to protect credentials.");
                        })
                        .build();
                liveClient = client;
            }
            connect(client);
        } catch (RuntimeException ignored) {
            plugin.getLogger().severe("Could not initialize the TikTok LIVE client.");
            scheduleStatusCheck();
        }
    }

    private void onDisconnected() {
        connected = false;
        if (!closed) scheduleStatusCheck();
    }

    private void publishTikTokEvent(String type, String username, String displayName, String messageText) {
        ChatMessage message = new ChatMessage(
                type,
                "tiktok",
                username.replaceFirst("^@", ""),
                displayName == null || displayName.isBlank() ? username : displayName,
                messageText
        );
        plugin.getServer().getScheduler().runTask(plugin, () -> messageHandler.accept(message));
    }

    private void connect(LiveClient client) {
        if (closed || !connecting.compareAndSet(false, true)) return;
        client.connectAsync().whenComplete((connectedClient, error) -> {
            connecting.set(false);
            if (error != null) {
                if (closed) return;
                connected = false;
                plugin.getLogger().warning("TikTok LIVE connection failed; checking again in one minute.");
                scheduleStatusCheck();
            } else {
                liveClient = connectedClient;
                if (closed) {
                    try {
                        connectedClient.disconnect();
                    } catch (RuntimeException ignored) {
                        // The client may already have been disconnected during plugin shutdown.
                    }
                    return;
                }
                connected = true;
            }
        });
    }

    private void scheduleStatusCheck() {
        if (closed || !statusCheckScheduled.compareAndSet(false, true)) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            statusCheckScheduled.set(false);
            checkLiveStatus();
        }, 1_200L);
    }

    private String cleanText(String value) {
        if (value == null) return "";
        String text = value.replaceAll("[\\p{Cntrl}]+", " ").trim();
        return text.length() > 500 ? text.substring(0, 500) : text;
    }

    public void close() {
        closed = true;
        connected = false;
        LiveClient current = liveClient;
        liveClient = null;
        statusHttpClient = null;
        if (current != null) {
            try {
                current.disconnect();
            } catch (RuntimeException ignored) {
                // The client may still be starting when Paper disables the plugin.
            }
        }
    }
}
