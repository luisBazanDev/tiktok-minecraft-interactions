package dev.luisb.tiktokminecraftinteractions;

import dev.luisb.tiktokminecraftinteractions.bridge.RestreamChatClient;
import dev.luisb.tiktokminecraftinteractions.bridge.TikTokLiveConnector;
import dev.luisb.tiktokminecraftinteractions.chat.ChatCommandRouter;
import dev.luisb.tiktokminecraftinteractions.chat.ChatMessage;
import dev.luisb.tiktokminecraftinteractions.chat.commands.RegisterCommand;
import dev.luisb.tiktokminecraftinteractions.data.WhitelistRepository;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.util.List;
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
        if (!"chat".equals(message.type()) || message.message().isBlank()) return;

        if ("tiktok".equalsIgnoreCase(message.platform())
                && commandRouter.isCommand(message.message())) {
            commandRouter.execute(message);
            return;
        }

        String sender = "tiktok".equalsIgnoreCase(message.platform())
                ? "TikTok @" + safeLabel(message.username(), message.displayName())
                : safeLabel(message.platform(), "Restream") + " / " + safeLabel(message.displayName(), "usuario");
        Bukkit.broadcast(Component.text("[" + sender + "] " + message.message()));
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

