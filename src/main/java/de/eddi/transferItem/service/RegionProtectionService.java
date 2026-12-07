package de.eddi.transferItem.service;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Optional soft-depend region protection bridge for WorldGuard and GriefPrevention.
 * Uses reflection so no compile-time dependency on external protection plugins is required.
 */
public class RegionProtectionService {

    private final boolean worldGuardPresent;
    private final boolean griefPreventionPresent;

    public RegionProtectionService() {
        this.worldGuardPresent = isPluginEnabled("WorldGuard");
        this.griefPreventionPresent = isPluginEnabled("GriefPrevention");
    }

    private static boolean isPluginEnabled(String name) {
        if (Bukkit.getServer() == null) {
            return false;
        }
        Plugin plugin = Bukkit.getPluginManager().getPlugin(name);
        return plugin != null && plugin.isEnabled();
    }

    public boolean canAccess(UUID ownerId, Location location) {
        if (ownerId == null || location == null || location.getWorld() == null) {
            return true;
        }
        if (worldGuardPresent && !checkWorldGuard(ownerId, location)) {
            return false;
        }
        if (griefPreventionPresent && !checkGriefPrevention(ownerId, location)) {
            return false;
        }
        return true;
    }

    private boolean checkWorldGuard(UUID ownerId, Location location) {
        try {
            Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard");
            Object wg = wgClass.getMethod("getInstance").invoke(null);
            Object platform = wgClass.getMethod("getPlatform").invoke(wg);
            Object regionContainer = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            Object query = regionContainer.getClass().getMethod("createQuery").invoke(regionContainer);

            Class<?> bukkitAdapterClass = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Object adaptedLoc = bukkitAdapterClass.getMethod("adapt", Location.class).invoke(null, location);

            Class<?> wgPluginClass = Class.forName("com.sk89q.worldguard.bukkit.WorldGuardPlugin");
            Object wgPlugin = wgPluginClass.getMethod("inst").invoke(null);
            OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(ownerId);
            Object localPlayer = wgPluginClass.getMethod("wrapOfflinePlayer", OfflinePlayer.class).invoke(wgPlugin, offlinePlayer);

            Class<?> flagsClass = Class.forName("com.sk89q.worldguard.protection.flags.Flags");
            Object buildFlag = flagsClass.getField("BUILD").get(null);
            Class<?> stateFlagArrayClass = Class.forName("[Lcom.sk89q.worldguard.protection.flags.StateFlag;");

            Method testState = null;
            for (Method m : query.getClass().getMethods()) {
                if (m.getName().equals("testState") && m.getParameterCount() == 3) {
                    testState = m;
                    break;
                }
            }
            if (testState == null) {
                return true;
            }
            Object flagArray = java.lang.reflect.Array.newInstance(
                    Class.forName("com.sk89q.worldguard.protection.flags.StateFlag"), 1);
            java.lang.reflect.Array.set(flagArray, 0, buildFlag);
            Object result = testState.invoke(query, adaptedLoc, localPlayer, flagArray);
            return !(result instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private boolean checkGriefPrevention(UUID ownerId, Location location) {
        try {
            Class<?> gpClass = Class.forName("me.ryanhamshire.GriefPrevention.GriefPrevention");
            Object gpInstance = gpClass.getField("instance").get(null);
            if (gpInstance == null) {
                return true;
            }
            Object dataStore = gpClass.getField("dataStore").get(gpInstance);
            Method getClaimAt = dataStore.getClass().getMethod("getClaimAt", Location.class, boolean.class,
                    Class.forName("me.ryanhamshire.GriefPrevention.Claim"));
            Object claim = getClaimAt.invoke(dataStore, location, true, null);
            if (claim == null) {
                return true;
            }
            Object claimOwner = claim.getClass().getMethod("getOwnerID").invoke(claim);
            if (ownerId.equals(claimOwner)) {
                return true;
            }
            Player online = Bukkit.getPlayer(ownerId);
            if (online != null) {
                Object denyReason = claim.getClass().getMethod("allowBuild", Player.class, Material.class)
                        .invoke(claim, online, Material.AIR);
                return denyReason == null;
            }
            return false;
        } catch (Throwable ignored) {
            return true;
        }
    }
}

