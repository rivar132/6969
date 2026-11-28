package dev.commandgate;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.function.Consumer;

public final class Gui implements Listener {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private final CommandGatePlugin pl;
    private final Store st;
    private final Map<UUID, Consumer<String>> prompts = new HashMap<>();

    public Gui(CommandGatePlugin pl, Store st) {
        this.pl = pl;
        this.st = st;
    }

    // ---------- helpers ----------
    private static final class Menu implements InventoryHolder {
        Inventory inv;
        final Map<Integer, Consumer<InventoryClickEvent>> acts = new HashMap<>();
        @Override public Inventory getInventory() { return inv; }
    }

    private Menu menu(String title, int rows) {
        Menu m = new Menu();
        m.inv = Bukkit.createInventory(m, rows * 9, MM.deserialize(title));
        return m;
    }

    private static Component c(String s) {
        return MM.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    private static String esc(String s) { return MM.escapeTags(s); }

    private ItemStack item(Material mat, String name, boolean glow, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta im = it.getItemMeta();
        im.displayName(c(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(c(s));
        im.lore(l);
        if (glow) im.setEnchantmentGlintOverride(true);
        it.setItemMeta(im);
        return it;
    }

    private void set(Menu m, int slot, ItemStack it, Consumer<InventoryClickEvent> a) {
        m.inv.setItem(slot, it);
        if (a != null) m.acts.put(slot, a);
    }

    private void prompt(Player p, String msg, Consumer<String> then) {
        p.closeInventory();
        p.sendMessage(c(msg));
        p.sendMessage(c("<gray>Type <white>cancel</white> to abort."));
        prompts.put(p.getUniqueId(), then);
    }

    // ---------- menus ----------
    public void main(Player p) {
        Menu m = menu("<dark_gray>CommandGate", 3);
        set(m, 11, item(Material.WRITABLE_BOOK, "<gold>Presets", false,
                "<gray>Create & edit permission presets"), e -> presets(p));
        set(m, 15, item(Material.PLAYER_HEAD, "<aqua>Players", false,
                "<gray>Give presets / commands to players"), e -> players(p));
        p.openInventory(m.inv);
    }

    private void presets(Player p) {
        Menu m = menu("<dark_gray>Presets", 6);
        int i = 0;
        for (var en : st.presets.entrySet()) {
            if (i >= 45) break;
            String name = en.getKey();
            set(m, i++, item(Material.BOOK, "<yellow>" + name, false,
                    "<gray>" + en.getValue().size() + " rule(s)",
                    "<green>Click: edit rules",
                    "<red>Shift + right-click: delete"), e -> {
                if (e.getClick() == ClickType.SHIFT_RIGHT) {
                    st.deletePreset(name);
                    presets(p);
                } else {
                    editRules(p, "Preset: " + name, st.presets.get(name), () -> presets(p));
                }
            });
        }
        set(m, 45, item(Material.ARROW, "<gray>Back", false), e -> main(p));
        set(m, 49, item(Material.EMERALD, "<green>Create preset", false), e ->
                prompt(p, "<yellow>Type a name for the new preset (letters, numbers, - and _):", s -> {
                    if (s != null) {
                        String n = s.toLowerCase(Locale.ROOT);
                        if (n.matches("[a-z0-9_-]{1,24}")) {
                            st.presets.computeIfAbsent(n, k -> new LinkedHashSet<>());
                            st.save();
                            editRules(p, "Preset: " + n, st.presets.get(n), () -> presets(p));
                            return;
                        }
                        p.sendMessage(c("<red>Invalid name."));
                    }
                    presets(p);
                }));
        p.openInventory(m.inv);
    }

    private void editRules(Player p, String title, Set<String> rules, Runnable back) {
        Menu m = menu("<dark_gray>" + esc(title), 6);
        int i = 0;
        for (String r : List.copyOf(rules)) {
            if (i >= 45) break;
            set(m, i++, item(Material.PAPER, "<white>/" + esc(r), false, "<red>Click to remove"), e -> {
                rules.remove(r);
                st.save();
                editRules(p, title, rules, back);
            });
        }
        set(m, 45, item(Material.ARROW, "<gray>Back", false), e -> back.run());
        set(m, 48, item(Material.CHEST, "<aqua>Add from catalog", false,
                "<gray>Pick from common commands"), e -> catalog(p, title, rules, back));
        set(m, 50, item(Material.NAME_TAG, "<gold>Type a custom rule", false,
                "<gray>Any vanilla or plugin command,", "<gray>e.g. <white>gamemode creative</white>"), e ->
                prompt(p, "<yellow>Type the command rule (no slash needed), e.g. <white>gamemode creative</white>:", s -> {
                    if (s != null) {
                        String r = Store.normalize(s);
                        if (!r.isEmpty()) { rules.add(r); st.save(); }
                    }
                    editRules(p, title, rules, back);
                }));
        p.openInventory(m.inv);
    }

    private void catalog(Player p, String title, Set<String> rules, Runnable back) {
        Menu m = menu("<dark_gray>Catalog", 6);
        List<String> cat = pl.getConfig().getStringList("catalog");
        for (int i = 0; i < Math.min(45, cat.size()); i++) {
            String r = Store.normalize(cat.get(i));
            boolean has = rules.contains(r);
            set(m, i, item(has ? Material.LIME_DYE : Material.GRAY_DYE,
                    (has ? "<green>/" : "<gray>/") + esc(r), has,
                    has ? "<red>Click to remove" : "<green>Click to add"), e -> {
                if (!rules.remove(r)) rules.add(r);
                st.save();
                catalog(p, title, rules, back);
            });
        }
        set(m, 49, item(Material.ARROW, "<gray>Done", false), e -> editRules(p, title, rules, back));
        p.openInventory(m.inv);
    }

    private void players(Player p) {
        Menu m = menu("<dark_gray>Players", 6);
        int i = 0;
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (i >= 45) break;
            Store.PData d = st.players.get(t.getUniqueId());
            String info = d == null ? "No presets" : d.presets.size() + " preset(s), " + d.rules.size() + " direct rule(s)";
            ItemStack it = item(Material.PLAYER_HEAD, "<yellow>" + t.getName(), false,
                    "<gray>" + info, "<green>Click to edit");
            SkullMeta sm = (SkullMeta) it.getItemMeta();
            sm.setOwningPlayer(t);
            it.setItemMeta(sm);
            set(m, i++, it, e -> player(p, t));
        }
        set(m, 45, item(Material.ARROW, "<gray>Back", false), e -> main(p));
        set(m, 49, item(Material.PAPER, "<gray>Offline player?", false,
                "<gray>Use <white>/cg player <name></white>"), null);
        p.openInventory(m.inv);
    }

    public void player(Player p, OfflinePlayer t) {
        String name = t.getName() == null ? "unknown" : t.getName();
        Store.PData d = st.data(t.getUniqueId(), name);
        Menu m = menu("<dark_gray>" + esc(name), 5);
        int i = 0;
        for (var en : st.presets.entrySet()) {
            if (i >= 36) break;
            String pr = en.getKey();
            boolean on = d.presets.contains(pr);
            set(m, i++, item(on ? Material.ENCHANTED_BOOK : Material.BOOK,
                    (on ? "<green>✔ " : "<gray>") + pr, on,
                    "<gray>" + en.getValue().size() + " rule(s)", "<yellow>Click to toggle"), e -> {
                if (!d.presets.remove(pr)) d.presets.add(pr);
                st.save();
                player(p, t);
            });
        }
        if (st.presets.isEmpty())
            set(m, 22, item(Material.BARRIER, "<red>No presets yet", false, "<gray>Create some in the Presets menu"), null);
        set(m, 36, item(Material.ARROW, "<gray>Back", false), e -> players(p));
        set(m, 40, item(Material.NAME_TAG, "<gold>Individual rules", false,
                "<gray>" + d.rules.size() + " rule(s) just for " + name), e ->
                editRules(p, "Rules: " + name, d.rules, () -> player(p, t)));
        p.openInventory(m.inv);
    }

    // ---------- events ----------
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        var a = m.acts.get(e.getSlot());
        if (a != null) a.accept(e);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler
    public void onChat(AsyncChatEvent e) {
        Consumer<String> cb = prompts.remove(e.getPlayer().getUniqueId());
        if (cb == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(pl, () -> cb.accept(text.equalsIgnoreCase("cancel") ? null : text));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        prompts.remove(e.getPlayer().getUniqueId());
    }
}
