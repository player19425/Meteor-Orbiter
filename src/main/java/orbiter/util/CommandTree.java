package orbiter.util;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.SuggestionBox;
import orbiter.mixin.CommandBoxAccessor;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Access to the server command tree the client received.
 * Since Minecraft 26.4 the packet listener no longer exposes a CommandDispatcher;
 * the tree lives inside the SuggestionBox (CommandBox.dispatcher) instead.
 */
public final class CommandTree {
    private CommandTree() {
    }

    public static CommandDispatcher<?> dispatcher(ClientPacketListener handler) {
        if (handler == null) return null;
        SuggestionBox box = handler.commandSuggestions();
        if (box == null) return null;
        return ((CommandBoxAccessor) box).orbiter$getDispatcher();
    }

    public static RootCommandNode<?> root(ClientPacketListener handler) {
        CommandDispatcher<?> dispatcher = dispatcher(handler);
        return dispatcher == null ? null : dispatcher.getRoot();
    }

    public static boolean hasCommand(ClientPacketListener handler, String name) {
        if (name == null || name.isEmpty()) return false;
        RootCommandNode<?> root = root(handler);
        return root != null && root.getChild(name) != null;
    }

    public static Set<String> rootNames(ClientPacketListener handler) {
        Set<String> names = new HashSet<>();
        RootCommandNode<?> root = root(handler);
        if (root == null) return names;
        for (CommandNode<?> child : root.getChildren()) {
            String name = child.getName();
            if (name != null && !name.isEmpty()) names.add(name.toLowerCase(Locale.ROOT));
        }
        return names;
    }
}
