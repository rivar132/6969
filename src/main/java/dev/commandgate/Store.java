package dev.commandgate;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Holds presets and per-player assignments, persisted to data.yml. */
public final class Store {
    public static final class PData {
        public String name = "unknown";
        public final Set<String> presets = new LinkedHashSet<>();
        public final Set<String> rules = new LinkedHashSet<>();
    }

    private final JavaPlugin plugin;
    private final File file;
    public final Map<String, Set<String>> presets = new TreeMap<>();
    public final Map<UUID, PData> players = new HashMap<>();

    public Store(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public static String normalize(String s) {
        s = s.trim().toLowerCase(Locale.ROOT);
        while (s.startsWith("/")) s = s.substring(1);
        s = s.trim().replaceAll("\\s+", " ");
        if (s.startsWith("minecraft:")) s = s.substring(10);
        return s;
    }

    public static boolean match(String rule, String line) {
        String[] r = rule.split(" "), l = line.split(" ");
        if (l.length < r.length) return false;
        for (int i = 0; i < r.length; i++) if (!r[i].equals(l[i])) return false;
        return true;
    }

    public boolean allowed(UUID id, String line) {
        PData d = players.get(id);
        if (d == null) return false;
        for (String r : d.rules) if (match(r, line)) return true;
        for (String p : d.presets) {
            Set<String> set = presets.get(p);
            if (set != null) for (String r : set) if (match(r, line)) return true;
        }
        return false;
    }

    public PData data(UUID id, String name) {
        PData d = players.computeIfAbsent(id, k -> new PData());
        if (name != null) d.name = name;
        return d;
    }

    public void deletePreset(String name) {
        presets.remove(name);
        for (PData d : players.values()) d.presets.remove(name);
        save();
    }

    public void load() {
        presets.clear();
        players.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection ps = y.getConfigurationSection("presets");
        if (ps != null) for (String k : ps.getKeys(false))
            presets.put(k, new LinkedHashSet<>(ps.getStringList(k)));
        ConfigurationSection pl = y.getConfigurationSection("players");
        if (pl != null) for (String k : pl.getKeys(false)) {
            try {
                PData d = new PData();
                d.name = pl.getString(k + ".name", "unknown");
                d.presets.addAll(pl.getStringList(k + ".presets"));
                d.rules.addAll(pl.getStringList(k + ".rules"));
                players.put(UUID.fromString(k), d);
            } catch (IllegalArgumentException ignored) {}
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (var e : presets.entrySet()) y.set("presets." + e.getKey(), new ArrayList<>(e.getValue()));
        for (var e : players.entrySet()) {
            PData d = e.getValue();
            if (d.presets.isEmpty() && d.rules.isEmpty()) continue;
            String b = "players." + e.getKey();
            y.set(b + ".name", d.name);
            y.set(b + ".presets", new ArrayList<>(d.presets));
            y.set(b + ".rules", new ArrayList<>(d.rules));
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Could not save data.yml: " + ex.getMessage());
        }
    }
}
