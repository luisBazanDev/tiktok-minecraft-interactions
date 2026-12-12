package dev.luisb.tiktokminecraftinteractions.chat.commands;

import dev.luisb.tiktokminecraftinteractions.TikTokMinecraftInteractionsPlugin;
import dev.luisb.tiktokminecraftinteractions.chat.ChatCommand;
import dev.luisb.tiktokminecraftinteractions.chat.ChatMessage;
import dev.luisb.tiktokminecraftinteractions.data.WhitelistRepository;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class RegisterCommand implements ChatCommand {
    private static final Pattern TIKTOK_USERNAME = Pattern.compile("[A-Za-z0-9._]{1,24}");

    private final TikTokMinecraftInteractionsPlugin plugin;
    private final WhitelistRepository repository;

    public RegisterCommand(TikTokMinecraftInteractionsPlugin plugin, WhitelistRepository repository) {
        this.plugin = plugin;
        this.repository = repository;
    }

    @Override
    public String name() {
        return "registrar";
    }

    @Override
    public void execute(ChatMessage message, List<String> arguments) {
        String tiktokUsername = message.username().replaceFirst("^@", "").trim();
        if (!TIKTOK_USERNAME.matcher(tiktokUsername).matches()) {
            plugin.getLogger().warning("Ignored !registrar: TikTok username is missing or invalid.");
            return;
        }
        if (arguments.size() != 1 || !plugin.isValidMinecraftUsername(arguments.getFirst())) {
            plugin.getLogger().warning(
                    "Ignored !registrar from @" + tiktokUsername + ": expected !registrar <MinecraftUsername>."
            );
            return;
        }

        String canonicalTikTokUsername = tiktokUsername.toLowerCase(Locale.ROOT);
        String minecraftUsername = arguments.getFirst();
        try {
            WhitelistRepository.Registration result =
                    repository.register(canonicalTikTokUsername, minecraftUsername);
            if (result.conflict()) {
                plugin.getLogger().warning(
                        "Could not register @" + tiktokUsername + ": Minecraft username "
                                + minecraftUsername + " is linked to another TikTok account."
                );
                return;
            }

            if (!plugin.applyWhitelistCommand("add", minecraftUsername)) {
                try {
                    repository.restore(canonicalTikTokUsername, result);
                } catch (SQLException rollbackException) {
                    plugin.getLogger().severe(
                            "Could not roll back whitelist registration: " + rollbackException.getMessage()
                    );
                }
                return;
            }

            if (result.previousMinecraftUsername() != null
                    && !result.previousMinecraftUsername().equalsIgnoreCase(minecraftUsername)) {
                plugin.applyWhitelistCommand("remove", result.previousMinecraftUsername());
            }

            if (result.created()) {
                plugin.announceFirstRegistration(tiktokUsername, minecraftUsername);
                plugin.getLogger().info(
                        "Added whitelist registration: TikTok @" + tiktokUsername
                                + " -> Minecraft " + minecraftUsername + "."
                );
            } else if (result.previousMinecraftUsername() != null
                    && !result.previousMinecraftUsername().equalsIgnoreCase(minecraftUsername)) {
                plugin.getLogger().info(
                        "Updated whitelist registration: TikTok @" + tiktokUsername
                                + " -> Minecraft " + minecraftUsername + " (removed "
                                + result.previousMinecraftUsername() + ")."
                );
            } else {
                plugin.getLogger().info(
                        "Whitelist registration already current: TikTok @" + tiktokUsername
                                + " -> Minecraft " + minecraftUsername + "."
                );
            }
        } catch (SQLException exception) {
            plugin.getLogger().severe("Could not save whitelist registration: " + exception.getMessage());
        }
    }
}
