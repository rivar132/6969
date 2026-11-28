package dev.commandgate;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Set;

public final class CommandGatePlugin extends JavaPlugin implements Listener {
    private Store store;
    private Gui gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        store = new Store(this);
        store.load();
        gui = new Gui(this, store);
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        if (store != null) store.save();
    }

    /**
     * If the player has a rule matching the command they typed, temporarily give them the
     * permission node(s) that command needs, just for this one dispatch.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPreprocess(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        String line = Store.normalize(e.getMessage());
        if (line.isEmpty() || !store.allowed(p.getUniqueId(), line)) return;

        String label = line.split(" ")[0];
        Set<String> perms = new HashSet<>();
        Command c = Bukkit.getCommandMap().getCommand(label);
        if (c != null) {
            if (c.getPermission() != null)
                for (String s : c.getPermission().split(";")) perms.add(s.trim());
            perms.add("minecraft.command." + c.getName());
        }
        perms.add("minecraft.command." + label);

        PermissionAttachment att = p.addAttachment(this);
        for (String s : perms) att.setPermission(s, true);
        Bukkit.getScheduler().runTask(this, () -> {
            try { p.removeAttachment(att); } catch (IllegalArgumentException ignored) {}
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            store.load();
            sender.sendMessage("CommandGate reloaded.");
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Only players can open the GUI.");
            return true;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("player")) {
            OfflinePlayer t = Bukkit.getPlayerExact(args[1]);
            if (t == null) t = Bukkit.getOfflinePlayer(args[1]);
            if (!t.hasPlayedBefore() && !t.isOnline()) {
                p.sendMessage("That player has never joined this server.");
                return true;
            }
            gui.player(p, t);
            return true;
        }
        gui.main(p);
        return true;
    }
}
