package com.gauntletbot;

import net.citizensnpcs.api.CitizensAPI;
import org.bukkit.plugin.java.JavaPlugin;

public final class GauntletBot extends JavaPlugin {

    private LanguageManager languageManager;
    private BotManager botManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        languageManager = new LanguageManager(this);
        languageManager.load();

        if (!CitizensAPI.hasImplementation()) {
            getLogger().severe("Citizens is not available. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        botManager = new BotManager(this);
        botManager.start();
        getServer().getPluginManager().registerEvents(new BotListener(botManager), this);

        var gauntlet = getCommand("gauntlet");
        if (gauntlet == null) {
            getLogger().severe("Command 'gauntlet' is missing from plugin.yml. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        GauntletCommand handler = new GauntletCommand(this);
        gauntlet.setExecutor(handler);
        gauntlet.setTabCompleter(handler);

        getLogger().info("GauntletBot enabled.");
    }

    @Override
    public void onDisable() {
        if (botManager != null) {
            botManager.shutdown();
        }
        if (languageManager != null) {
            languageManager.save();
        }
        getLogger().info("GauntletBot disabled.");
    }

    public LanguageManager getLanguageManager() {
        return languageManager;
    }

    public BotManager getBotManager() {
        return botManager;
    }
}
