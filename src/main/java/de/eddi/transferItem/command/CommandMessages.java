package de.eddi.transferItem.command;

import de.eddi.transferItem.service.PortalActionResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.CommandSender;

/**
 * Shared formatting helpers for command responses using Adventure components.
 */
public final class CommandMessages {

    private CommandMessages() {
    }

    public static void sendResult(CommandSender sender, PortalActionResult result) {
        if (result.success()) {
            sendSuccess(sender, result.message());
        } else {
            sendError(sender, result.message());
        }
    }

    public static void sendSuccess(CommandSender sender, String message) {
        sender.sendMessage(Component.text(message, NamedTextColor.GREEN));
    }

    public static void sendError(CommandSender sender, String message) {
        sender.sendMessage(Component.text(message, NamedTextColor.RED));
    }

    public static void sendInfo(CommandSender sender, String message) {
        sender.sendMessage(Component.text(message, NamedTextColor.YELLOW));
    }

    public static void sendPlayerOnly(CommandSender sender) {
        sendError(sender, "Dieser Befehl kann nur von Spielern verwendet werden!");
    }
}

