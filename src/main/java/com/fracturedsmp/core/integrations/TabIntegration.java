package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.plugin.Plugin;

/**
 * Coordinates cleanly with NEZNAMY's TAB plugin so tablist headers, nametags,
 * and scoreboards never conflict or flicker when TAB is installed.
 */
public final class TabIntegration {
    private final Plugin plugin;
    private final OptionalPluginBridge bridge;

    public TabIntegration(Plugin plugin, OptionalPluginBridge bridge) {
        this.plugin = plugin;
        this.bridge = bridge;
    }

    public boolean isTabHooked() {
        return bridge.isHooked("TAB");
    }

    /** Returns true when TAB should own the Tablist header/footer instead of FracturedSMP. */
    public boolean yieldTablistToTab() {
        return isTabHooked() && plugin.getConfig().getBoolean("optionalPlugins.tabOverrideInternal", true);
    }

    /** Returns true when TAB should own above-head nametag teams instead of ScoreboardModule. */
    public boolean yieldNametagsToTab() {
        return isTabHooked() && plugin.getConfig().getBoolean("optionalPlugins.tabOverrideNametags", true);
    }
}
