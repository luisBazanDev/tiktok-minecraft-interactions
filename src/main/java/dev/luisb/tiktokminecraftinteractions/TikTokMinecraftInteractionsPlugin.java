package dev.luisb.tiktokminecraftinteractions;

import org.bukkit.plugin.java.JavaPlugin;

public final class TikTokMinecraftInteractionsPlugin extends JavaPlugin {

    @Override
    public void onEnable() {
        getLogger().info("Plugin enabled.");
    }

    @Override
    public void onDisable() {
        getLogger().info("Plugin disabled.");
    }
}

