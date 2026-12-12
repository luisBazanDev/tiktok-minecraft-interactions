package dev.luisb.tiktokminecraftinteractions.chat;

import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class ChatCommandRouter {
    private final Map<String, ChatCommand> commands;

    public ChatCommandRouter(Collection<ChatCommand> commands) {
        this.commands = commands.stream().collect(Collectors.toUnmodifiableMap(
                command -> command.name().toLowerCase(Locale.ROOT),
                Function.identity()
        ));
    }

    public boolean isCommand(String message) {
        return message.stripLeading().startsWith("!");
    }

    public void execute(ChatMessage message) {
        String[] parts = message.message().strip().split("\\s+");
        String name = parts[0].substring(1).toLowerCase(Locale.ROOT);
        ChatCommand command = commands.get(name);
        if (command == null) {
            // Unknown !commands are intentionally not mirrored into Minecraft chat.
            return;
        }
        command.execute(message, Arrays.asList(parts).subList(1, parts.length));
    }
}
