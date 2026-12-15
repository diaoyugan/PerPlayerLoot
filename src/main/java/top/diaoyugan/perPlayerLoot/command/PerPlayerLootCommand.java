package top.diaoyugan.perPlayerLoot.command;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.NonNull;
import top.diaoyugan.perPlayerLoot.PerPlayerLoot;
import top.diaoyugan.perPlayerLoot.listener.LootListener;
import top.diaoyugan.perPlayerLoot.message.Messages;
import top.diaoyugan.perPlayerLoot.storage.LootStorage;

public final class PerPlayerLootCommand implements BasicCommand {

    private final PerPlayerLoot plugin;
    private final LootListener lootListener;

    private final LootStorage storage;
    private CompletableFuture<Path> export;

    public PerPlayerLootCommand(
        final PerPlayerLoot plugin, final LootListener lootListener, final LootStorage storage
    ) {
        this.plugin = plugin;
        this.lootListener = lootListener;
        this.storage = storage;
    }

    @Override
    public void execute(final @NotNull CommandSourceStack source, final @NotNull String @NonNull [] args) {
        CommandSender sender = source.getSender();
        if (args.length == 1 && args[0].equalsIgnoreCase("decrypt")) {
            if (!isLocalConsole(source)) {
                sender.sendMessage(Component.text("Only the local server console can export a decrypted loot database."));
                return;
            }
            if (this.export != null && !this.export.isDone()) {
                sender.sendMessage(Component.text("A loot database export is already running."));
                return;
            }
            sender.sendMessage(Component.text("Exporting a plaintext loot database snapshot."));
            this.export = this.storage.exportPlaintext();
            this.export.whenComplete((file, failure) -> {
                if (failure != null) {
                    this.plugin.getLogger().log(Level.SEVERE, "Could not export the plaintext loot database.", failure);
                } else {
                    this.plugin.getLogger().info("Plaintext loot database exported to " + file);
                }
            });
            return;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            try {
                this.plugin.reloadPluginConfiguration();
                Messages.send(sender, Messages.RELOAD_SUCCESS);
            } catch (IllegalStateException exception) {
                this.plugin.getLogger().log(Level.WARNING, "Could not reload PerPlayerLoot.", exception);
                sender.sendMessage(Component.text("PerPlayerLoot reload failed. Check the server log."));
            }
            return;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("cleanup") && args[1].equalsIgnoreCase("containers")) {
            if (!sender.hasPermission("perplayerloot.admin")) {
                sender.sendMessage(Component.text("You do not have permission to clean up stored container data."));
                return;
            }
            sender.sendMessage(Component.text("Container cleanup started."));
            this.lootListener.cleanupOrphanContainerDataForLoadedChunks(removed -> {
                if (removed < 0) {
                    sender.sendMessage(Component.text("Container cleanup failed; check the server log."));
                    return;
                }
                sender.sendMessage(Component.text("Removed " + removed + " orphaned loot container storage entr"
                    + (removed == 1 ? "y." : "ies.")));
            });
            return;
        }

        Messages.send(sender, Messages.RELOAD_USAGE);
        if (isLocalConsole(source)) sender.sendMessage("Export a plaintext loot database with /perplayerloot decrypt.");
    }

    @Override
    public @NotNull Collection<String> suggest(final @NotNull CommandSourceStack source, final @NotNull String @NonNull [] args) {
        if (args.length == 1) {
            List<String> suggestions;
            if (isLocalConsole(source)) {
                suggestions = List.of("reload", "cleanup", "decrypt");
            } else {
                suggestions = source.getSender().hasPermission("perplayerloot.admin")
                    ? List.of("reload", "cleanup")
                    : List.of("reload");
            }
            return suggestions.stream()
                .filter(suggestion -> suggestion.startsWith(args[0].toLowerCase(Locale.ROOT)))
                .toList();
        }
        if (args.length == 2 && source.getSender().hasPermission("perplayerloot.admin")
            && args[0].equalsIgnoreCase("cleanup") && "containers".startsWith(args[1].toLowerCase(Locale.ROOT))) {
            return List.of("containers");
        }
        return List.of();
    }

    private static boolean isLocalConsole(final CommandSourceStack source) {
        return source.getSender() instanceof ConsoleCommandSender
            && !(source.getSender() instanceof RemoteConsoleCommandSender)
            && source.getExecutor() == null;
    }

    @Override
    public @NotNull String permission() {
        return "perplayerloot.reload";
    }
}

