package dev.luisb.tiktokminecraftinteractions;

import dev.luisb.tiktokminecraftinteractions.bridge.TikTokLiveConnector;
import dev.luisb.tiktokminecraftinteractions.chat.ChatMessage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;

public final class TikTokMinecraftInteractionsPlugin extends JavaPlugin {
    private TikTokLiveConnector tiktokLiveConnector;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        tiktokLiveConnector = new TikTokLiveConnector(this, this::onIncomingChat);
        tiktokLiveConnector.start();

        getLogger().info("Plugin enabled; TikTok LIVE connects directly from the plugin.");
    }

    private void onIncomingChat(ChatMessage message) {
        if ("tiktok".equalsIgnoreCase(message.platform()) && "join".equals(message.type())) {
            String username = safeLabel(message.username(), message.displayName());
            getLogger().info("TikTok LIVE: @" + username + " se unió al chat.");
            Component announcement = formatTikTokJoin(message);
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.sendActionBar(announcement);
            }
            return;
        }
        if ("tiktok".equalsIgnoreCase(message.platform()) && "gift".equals(message.type())) {
            announceTikTokGift(message);
            return;
        }
        if (!"chat".equals(message.type()) || message.message().isBlank()) return;

        Bukkit.broadcast(formatTikTokChat(message));
    }

    private Component formatTikTokChat(ChatMessage message) {
        String username = safeLabel(message.username(), message.displayName());
        return Component.text("[TK]", NamedTextColor.AQUA)
                .decorate(TextDecoration.BOLD)
                .append(Component.text(" @" + username, NamedTextColor.WHITE))
                .append(Component.text(" › ", NamedTextColor.DARK_GRAY))
                .append(Component.text(message.message(), NamedTextColor.GRAY));
    }

    private Component formatTikTokJoin(ChatMessage message) {
        String username = safeLabel(message.username(), message.displayName());
        return Component.text("[TK]", NamedTextColor.GRAY)
                .append(Component.text(" + ", NamedTextColor.DARK_GREEN))
                .append(Component.text("@" + username, NamedTextColor.GRAY))
                .append(Component.text(" se unió al chat", NamedTextColor.GRAY));
    }

    private Component formatTikTokGift(ChatMessage message) {
        String username = safeLabel(message.username(), message.displayName());
        return Component.text("[TK]", NamedTextColor.AQUA)
                .decorate(TextDecoration.BOLD)
                .append(Component.text(" ✦ ", NamedTextColor.LIGHT_PURPLE))
                .append(Component.text("@" + username, NamedTextColor.WHITE)
                        .decorate(TextDecoration.BOLD))
                .append(Component.text(" envió ", NamedTextColor.GRAY))
                .append(Component.text(message.message(), NamedTextColor.LIGHT_PURPLE));
    }

    private void announceTikTokGift(ChatMessage message) {
        Bukkit.broadcast(formatTikTokGift(message));

        String username = safeLabel(message.username(), message.displayName());
        Title title = Title.title(
                Component.text("@" + username, NamedTextColor.AQUA).decorate(TextDecoration.BOLD),
                Component.text("✦ " + message.message(), NamedTextColor.LIGHT_PURPLE),
                Title.Times.times(
                        Duration.ofMillis(200),
                        Duration.ofSeconds(3),
                        Duration.ofMillis(500)
                )
        );

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showTitle(title);
            player.playSound(
                    player.getLocation(),
                    Sound.UI_TOAST_CHALLENGE_COMPLETE,
                    SoundCategory.MASTER,
                    0.8f,
                    1.0f
            );
        }
    }

    private String safeLabel(String value, String fallback) {
        if (value == null || value.isBlank()) return fallback;
        return value.replaceAll("[\\p{Cntrl}]", "").trim();
    }

    @Override
    public void onDisable() {
        if (tiktokLiveConnector != null) tiktokLiveConnector.close();
    }
}

