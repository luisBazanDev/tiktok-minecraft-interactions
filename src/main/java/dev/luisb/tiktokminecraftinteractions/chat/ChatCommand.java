package dev.luisb.tiktokminecraftinteractions.chat;

import java.util.List;

public interface ChatCommand {
    String name();

    void execute(ChatMessage message, List<String> arguments);
}
