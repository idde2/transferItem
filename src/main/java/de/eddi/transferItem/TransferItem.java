package de.eddi.transferItem;

import de.eddi.transferItem.command.PortalCommand;
import de.eddi.transferItem.command.PortalTabCompleter;
import de.eddi.transferItem.gui.PortalMenuListener;
import de.eddi.transferItem.gui.PortalMenuRenderer;
import de.eddi.transferItem.gui.PortalSetupListener;
import de.eddi.transferItem.model.PluginConstants;
import de.eddi.transferItem.service.PortalService;
import de.eddi.transferItem.service.PortalSetupService;
import de.eddi.transferItem.service.PortalTransferService;
import de.eddi.transferItem.service.WireframeService;
import de.eddi.transferItem.storage.JsonPortalStorage;
import de.eddi.transferItem.storage.PortalStorage;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SingleLineChart;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Plugin entry point and composition root.
 */
public final class TransferItem extends JavaPlugin {

    private PortalStorage storage;
    private WireframeService wireframeService;
    private PortalSetupService setupService;
    private PortalTransferService transferService;

    @Override
    public void onEnable() {
        this.storage = new JsonPortalStorage(this, "data.json");
        this.storage.load();

        PortalService portalService = new PortalService(this.storage);
        this.wireframeService = new WireframeService(this, portalService);
        this.setupService = new PortalSetupService();

        PortalMenuRenderer menuRenderer = new PortalMenuRenderer(portalService, this.setupService);

        this.transferService = new PortalTransferService(this, portalService);

        registerCommand(
                "portal",
                new PortalCommand(portalService, this.wireframeService, menuRenderer, this.transferService),
                new PortalTabCompleter(portalService)
        );

        PluginManager pluginManager = Bukkit.getPluginManager();
        pluginManager.registerEvents(new PortalMenuListener(portalService, this.wireframeService, menuRenderer), this);
        pluginManager.registerEvents(new PortalSetupListener(portalService, this.setupService, this.wireframeService), this);
        pluginManager.registerEvents(this.transferService, this);
        this.transferService.start();

        if (PluginConstants.BSTATS_PLUGIN_ID > 0) {
            try {
                Metrics metrics = new Metrics(this, PluginConstants.BSTATS_PLUGIN_ID);
                metrics.addCustomChart(new SingleLineChart("portals_total", portalService::getTotalPortalCount));
            } catch (IllegalStateException | NoClassDefFoundError ignored) {
                // bStats requires package relocation (Maven Shade / Gradle Shadow); skip when built via IDE artifacts.
            }
        }
    }

    @Override
    public void onDisable() {
        if (this.transferService != null) {
            this.transferService.shutdown();
        }
        if (this.wireframeService != null) {
            this.wireframeService.shutdown();
        }
        if (this.setupService != null) {
            this.setupService.clearAll();
        }
        if (this.storage != null) {
            this.storage.saveSync();
        }
    }

    private void registerCommand(String name, CommandExecutor executor, TabCompleter tabCompleter) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("Command '" + name + "' ist nicht in plugin.yml registriert!");
            return;
        }
        command.setExecutor(executor);
        command.setTabCompleter(tabCompleter);
    }
}
