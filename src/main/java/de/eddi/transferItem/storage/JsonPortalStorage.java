package de.eddi.transferItem.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import de.eddi.transferItem.model.PortalConfig;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * JSON-backed implementation of {@link PortalStorage}.
 */
public class JsonPortalStorage implements PortalStorage {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .create();

    private final JavaPlugin plugin;
    private final Path configPath;
    private PortalConfig config;

    public JsonPortalStorage(JavaPlugin plugin, String fileName) {
        this.plugin = plugin;
        this.configPath = plugin.getDataFolder().toPath().resolve(fileName);
        this.config = new PortalConfig();
    }

    @Override
    public void load() {
        try {
            Files.createDirectories(configPath.getParent());

            if (Files.notExists(configPath)) {
                this.config = new PortalConfig();
                save();
                return;
            }

            String json = Files.readString(configPath, StandardCharsets.UTF_8);
            PortalConfig loaded = GSON.fromJson(json, PortalConfig.class);
            this.config = normalizeConfig(loaded);
        } catch (IOException | JsonSyntaxException e) {
            plugin.getLogger().log(Level.SEVERE, "Konnte JSON-Config nicht laden: " + configPath, e);
            this.config = new PortalConfig();
        }
    }

    @Override
    public void save() {
        String jsonSnapshot = GSON.toJson(config);
        if (!plugin.isEnabled()) {
            writeSnapshot(jsonSnapshot);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeSnapshot(jsonSnapshot));
    }

    @Override
    public void saveSync() {
        writeSnapshot(GSON.toJson(config));
    }

    private synchronized void writeSnapshot(String json) {
        try {
            Files.createDirectories(configPath.getParent());
            createBackupIfNeeded();
            Path tempPath = configPath.resolveSibling(configPath.getFileName() + ".tmp");
            Files.writeString(tempPath, json, StandardCharsets.UTF_8);
            Files.move(tempPath, configPath, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Konnte JSON-Config nicht speichern: " + configPath, e);
        }
    }

    private void createBackupIfNeeded() {
        if (Files.notExists(configPath)) {
            return;
        }
        try {
            Path backupDir = configPath.getParent().resolve("backups");
            Files.createDirectories(backupDir);
            Path dailyBackup = backupDir.resolve("data-" + LocalDate.now() + ".json");
            if (Files.notExists(dailyBackup)) {
                Files.copy(configPath, dailyBackup, StandardCopyOption.REPLACE_EXISTING);
                pruneOldBackups(backupDir, 7);
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Konnte Backup nicht erstellen: " + configPath, e);
        }
    }

    private static void pruneOldBackups(Path backupDir, int maxKeep) throws IOException {
        try (var stream = Files.list(backupDir)) {
            List<Path> backups = stream
                    .filter(p -> p.getFileName().toString().startsWith("data-") && p.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
            for (int i = maxKeep; i < backups.size(); i++) {
                Files.deleteIfExists(backups.get(i));
            }
        }
    }

    @Override
    public PortalConfig getConfig() {
        return config;
    }

    private PortalConfig normalizeConfig(PortalConfig loaded) {
        if (loaded == null) {
            return new PortalConfig();
        }
        if (loaded.getWireframeDurationTicks() <= 0) {
            loaded.setWireframeDurationTicks(100L);
        }

        // Remove null entries or dangling player references while preserving valid data.
        Map<String, PortalConfig.PortalEntry> portals = loaded.getPortals();
        portals.entrySet().removeIf(entry -> entry.getKey() == null || entry.getValue() == null);

        Map<String, List<String>> cleanedPlayers = new HashMap<>();
        for (Map.Entry<String, List<String>> entry : loaded.getPlayers().entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            List<String> validPortals = new ArrayList<>();
            for (String portalName : entry.getValue()) {
                if (portalName != null && portals.containsKey(portalName) && !validPortals.contains(portalName)) {
                    validPortals.add(portalName);
                }
            }
            cleanedPlayers.put(entry.getKey(), validPortals);
        }
        loaded.setPlayers(cleanedPlayers);
        return loaded;
    }
}

