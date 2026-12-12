package dev.luisb.tiktokminecraftinteractions.chat;

public record ChatMessage(
        String type,
        String platform,
        String username,
        String displayName,
        String message
) {
}
