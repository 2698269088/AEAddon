package top.mcocet.aEAddon.foliafix;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Folia-safe replacement for AdvancedEnchantments' ReallyFastBlockHandler.setType.
 *
 * Block state may only be read/written on the region thread that owns the block.
 * AE's original method uses Bukkit.isPrimaryThread() and falls back to
 * FoliaScheduler.runTask (GlobalRegionScheduler), which fails on Folia because the
 * global tick thread owns no region and cannot access blocks.
 */
public final class AEFoliaBlockHelper {

    private static final int MAX_RESCHEDULE_ATTEMPTS = 5;

    private AEFoliaBlockHelper() {
    }

    public static void setType(Material material, Block[] blocks) {
        if (material == null || blocks == null) {
            return;
        }
        for (Block block : blocks) {
            if (block == null) {
                continue;
            }
            if (!AEFoliaSchedulerHelper.isFolia() || Bukkit.isOwnedByCurrentRegion(block)) {
                applySetType(material, block);
            } else {
                scheduleSetType(material, block, 0);
            }
        }
    }

    private static void scheduleSetType(Material material, Block block, int attempt) {
        Plugin plugin = resolvePlugin();
        if (plugin == null) {
            return;
        }
        Location location = block.getLocation();
        AEFoliaSchedulerHelper.runOnRegion(plugin, location, () -> {
            if (Bukkit.isOwnedByCurrentRegion(block)) {
                applySetType(material, block);
            } else if (attempt < MAX_RESCHEDULE_ATTEMPTS) {
                scheduleSetType(material, block, attempt + 1);
            }
        });
    }

    private static void applySetType(Material material, Block block) {
        if (block.getType() == material) {
            return;
        }
        boolean waterLogged = false;
        int waterLevel = 0;
        BlockData data = block.getBlockData();
        if (data instanceof Waterlogged waterlogged) {
            waterLogged = waterlogged.isWaterlogged();
        }
        String materialName = data.getMaterial().name();
        if ("SEA_PICKLE".equals(materialName)
                || materialName.contains("CORAL")
                || materialName.contains("KELP")
                || materialName.contains("SEAGRASS")) {
            waterLevel = getFluidLevel(block);
        }
        block.setType(material);
        if (waterLogged || waterLevel > 0) {
            block.setType(Material.WATER);
        }
        if (waterLevel > 0) {
            BlockData newData = block.getBlockData();
            if (newData instanceof Levelled levelled) {
                levelled.setLevel(waterLevel);
                block.setBlockData(levelled);
            }
        }
    }

    private static int getFluidLevel(Block block) {
        try {
            Method getFluidData = block.getWorld().getClass().getMethod("getFluidData", Location.class);
            Object fluidData = getFluidData.invoke(block.getWorld(), block.getLocation());
            if (fluidData == null) {
                return 0;
            }
            Method getLevel = fluidData.getClass().getMethod("getLevel");
            Object level = getLevel.invoke(fluidData);
            return level instanceof Integer ? (Integer) level : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Plugin resolvePlugin() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("AdvancedEnchantments");
        if (plugin != null && plugin.isEnabled()) {
            return plugin;
        }
        plugin = Bukkit.getPluginManager().getPlugin("AEAddon");
        return plugin != null && plugin.isEnabled() ? plugin : null;
    }
}
