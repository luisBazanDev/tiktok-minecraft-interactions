package dev.luisb.tiktokminecraftinteractions;

import dev.luisb.tiktokminecraftinteractions.bridge.RestreamChatClient;
import dev.luisb.tiktokminecraftinteractions.bridge.TikTokLiveConnector;
import dev.luisb.tiktokminecraftinteractions.chat.ChatCommandRouter;
import dev.luisb.tiktokminecraftinteractions.chat.ChatMessage;
import dev.luisb.tiktokminecraftinteractions.chat.commands.RegisterCommand;
import dev.luisb.tiktokminecraftinteractions.data.WhitelistRepository;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class TikTokMinecraftInteractionsPlugin extends JavaPlugin {
    private static final Pattern MINECRAFT_USERNAME = Pattern.compile("[A-Za-z0-9_]{3,16}");

    private WhitelistRepository whitelistRepository;
    private RestreamChatClient restreamChatClient;
    private TikTokLiveConnector tiktokLiveConnector;
    private ChatCommandRouter commandRouter;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            whitelistRepository = new WhitelistRepository(
                    getDataFolder().toPath().resolve("registrations.sqlite")
            );
            Bukkit.setWhitelist(true);
            for (String username : whitelistRepository.getMinecraftUsernames()) {
                applyWhitelistCommand("add", username);
            }
        } catch (Exception exception) {
            getLogger().severe("Could not initialize the local whitelist database: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        commandRouter = new ChatCommandRouter(List.of(new RegisterCommand(this, whitelistRepository)));
        restreamChatClient = new RestreamChatClient(this, this::onIncomingChat);
        restreamChatClient.connect();

        tiktokLiveConnector = new TikTokLiveConnector(this, this::onIncomingChat);
        tiktokLiveConnector.start();

        getLogger().info("Plugin enabled; chat sources connect from the plugin and registrations use SQLite.");
    }

    private void onIncomingChat(ChatMessage message) {
        if ("tiktok".equalsIgnoreCase(message.platform()) && "join".equals(message.type())) {
            Bukkit.broadcast(formatTikTokJoin(message));
            return;
        }
        if ("tiktok".equalsIgnoreCase(message.platform()) && "gift".equals(message.type())) {
            announceTikTokGift(message);
            return;
        }
        if (!"chat".equals(message.type()) || message.message().isBlank()) return;

        if ("tiktok".equalsIgnoreCase(message.platform())
                && commandRouter.isCommand(message.message())) {
            commandRouter.execute(message);
            return;
        }

        Bukkit.broadcast("tiktok".equalsIgnoreCase(message.platform())
                ? formatTikTokChat(message)
                : formatRestreamChat(message));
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
        return Component.text("[TK]", NamedTextColor.AQUA)
                .decorate(TextDecoration.BOLD)
                .append(Component.text(" + ", NamedTextColor.GREEN))
                .append(Component.text("@" + username, NamedTextColor.WHITE)
                        .decorate(TextDecoration.BOLD))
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

    private Component formatRestreamChat(ChatMessage message) {
        String platform = safeLabel(message.platform(), "Restream").toUpperCase(Locale.ROOT);
        String username = safeLabel(message.displayName(), "usuario");
        return Component.text("[" + platform + "]", NamedTextColor.DARK_AQUA)
                .decorate(TextDecoration.BOLD)
                .append(Component.text(" " + username, NamedTextColor.WHITE))
                .append(Component.text(" › ", NamedTextColor.DARK_GRAY))
                .append(Component.text(message.message(), NamedTextColor.GRAY));
    }

    public boolean isValidMinecraftUsername(String username) {
        return MINECRAFT_USERNAME.matcher(username).matches();
    }

    public boolean applyWhitelistCommand(String action, String username) {
        if (!isValidMinecraftUsername(username)) return false;
        boolean dispatched = Bukkit.dispatchCommand(
                Bukkit.getConsoleSender(),
                "whitelist " + action + " " + username
        );
        if (!dispatched) {
            getLogger().severe("Could not run whitelist " + action + " for " + username + ".");
        }
        return dispatched;
    }

    public void announceFirstRegistration(String tiktokUsername, String minecraftUsername) {
        Bukkit.broadcast(Component.text(
                "[Whitelist] @" + tiktokUsername + " registró a " + minecraftUsername + "."
        ));
    }

    private String safeLabel(String value, String fallback) {
        if (value == null || value.isBlank()) return fallback;
        return value.replaceAll("[\\p{Cntrl}]", "").trim();
    }

    @Override
    public void onDisable() {
        if (restreamChatClient != null) restreamChatClient.close();
        if (tiktokLiveConnector != null) tiktokLiveConnector.close();
        if (whitelistRepository != null) {
            try {
                whitelistRepository.close();
            } catch (IOException exception) {
                getLogger().warning("Could not close the SQLite database: " + exception.getMessage());
            }
        }
    }
}

