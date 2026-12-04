package com.gauntletbot;

import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.MemoryNPCDataStore;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.api.trait.trait.Equipment;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

public final class BotManager {

    public enum Mode {
        IDLE, FOLLOW, ATTACK
    }

    public static final class Bot {
        private final NPC npc;
        private final String name;
        private Mode mode = Mode.IDLE;
        private UUID targetId;

        private Bot(NPC npc, String name) {
            this.npc = npc;
            this.name = name;
        }

        public NPC getNpc() {
            return npc;
        }

        public String getName() {
            return name;
        }

        public Mode getMode() {
            return mode;
        }
    }

    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_]{3,16}");

    private final GauntletBot plugin;
    private final NPCRegistry registry;
    private final Map<String, Bot> bots = new LinkedHashMap<>();
    private BukkitTask task;

    public BotManager(GauntletBot plugin) {
        this.plugin = plugin;
        // An anonymous registry keeps bots separate from the server's own Citizens NPCs
        // and means they are never saved to disk.
        this.registry = CitizensAPI.createAnonymousNPCRegistry(new MemoryNPCDataStore());
    }

    public void start() {
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        destroyAll();
        registry.deregisterAll();
    }

    // ---------------------------------------------------------------- lookup

    public boolean isValidName(String name) {
        return NAME_PATTERN.matcher(name).matches() && !name.equalsIgnoreCase("all");
    }

    public Bot get(String name) {
        return bots.get(name.toLowerCase(Locale.ROOT));
    }

    public Collection<Bot> all() {
        return bots.values();
    }

    public int count() {
        return bots.size();
    }

    public String nextName() {
        int i = 1;
        while (bots.containsKey(("bot_" + i).toLowerCase(Locale.ROOT))) {
            i++;
        }
        return "Bot_" + i;
    }

    public Bot find(Entity entity) {
        for (Bot bot : bots.values()) {
            if (bot.npc.isSpawned() && bot.npc.getEntity().equals(entity)) {
                return bot;
            }
        }
        return null;
    }

    // ------------------------------------------------------------- lifecycle

    public Bot spawn(String name, Location location) {
        FileConfiguration config = plugin.getConfig();

        NPC npc = registry.createNPC(EntityType.PLAYER, name);
        npc.setProtected(false);
        npc.getNavigator().getLocalParameters().speedModifier((float) config.getDouble("bot.speed", 1.0));

        Material weapon = Material.matchMaterial(config.getString("bot.weapon", "IRON_SWORD"));
        if (weapon != null && !weapon.isAir()) {
            npc.getOrAddTrait(Equipment.class).set(Equipment.EquipmentSlot.HAND, new ItemStack(weapon));
        }

        if (!npc.spawn(location)) {
            npc.destroy();
            return null;
        }

        Bot bot = new Bot(npc, name);
        bots.put(name.toLowerCase(Locale.ROOT), bot);
        return bot;
    }

    public void destroy(Bot bot) {
        bots.remove(bot.name.toLowerCase(Locale.ROOT));
        if (bot.npc.isSpawned()) {
            bot.npc.getNavigator().cancelNavigation();
        }
        bot.npc.destroy();
    }

    public int destroyAll() {
        int count = bots.size();
        for (Bot bot : new ArrayList<>(bots.values())) {
            destroy(bot);
        }
        return count;
    }

    // -------------------------------------------------------------- behavior

    public void attack(Bot bot, LivingEntity target) {
        if (!bot.npc.isSpawned()) {
            return;
        }
        bot.mode = Mode.ATTACK;
        bot.targetId = target.getUniqueId();
        bot.npc.getNavigator().setTarget(target, true);
    }

    public void follow(Bot bot, Player player) {
        if (!bot.npc.isSpawned()) {
            return;
        }
        bot.mode = Mode.FOLLOW;
        bot.targetId = player.getUniqueId();
        bot.npc.getNavigator().setTarget(player, false);
    }

    public void stop(Bot bot) {
        bot.mode = Mode.IDLE;
        bot.targetId = null;
        if (bot.npc.isSpawned()) {
            bot.npc.getNavigator().cancelNavigation();
        }
    }

    private static boolean canTarget(Player player) {
        GameMode mode = player.getGameMode();
        return player.isOnline() && !player.isDead()
                && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE);
    }

    private void tick() {
        FileConfiguration config = plugin.getConfig();
        boolean autoTarget = config.getBoolean("auto-target.enabled", false);
        double radius = config.getDouble("auto-target.radius", 16.0);

        for (Bot bot : new ArrayList<>(bots.values())) {
            if (!bot.npc.isSpawned()) {
                continue;
            }

            switch (bot.mode) {
                case ATTACK -> {
                    Entity found = bot.targetId == null ? null : Bukkit.getEntity(bot.targetId);
                    LivingEntity target = found instanceof LivingEntity living ? living : null;
                    if (target == null || !target.isValid() || target.isDead()
                            || (target instanceof Player player && !canTarget(player))) {
                        stop(bot);
                    } else if (!bot.npc.getNavigator().isNavigating()) {
                        bot.npc.getNavigator().setTarget(target, true);
                    }
                }
                case FOLLOW -> {
                    Player owner = bot.targetId == null ? null : Bukkit.getPlayer(bot.targetId);
                    if (owner == null || !owner.isOnline()) {
                        stop(bot);
                    } else if (!bot.npc.getNavigator().isNavigating()) {
                        bot.npc.getNavigator().setTarget(owner, false);
                    }
                }
                case IDLE -> {
                    if (autoTarget) {
                        Player nearest = findNearestPlayer(bot.npc.getEntity().getLocation(), radius);
                        if (nearest != null) {
                            attack(bot, nearest);
                        }
                    }
                }
            }
        }
    }

    private Player findNearestPlayer(Location from, double radius) {
        if (from.getWorld() == null) {
            return null;
        }
        Player best = null;
        double bestDistance = radius * radius;
        for (Player player : from.getWorld().getPlayers()) {
            if (!canTarget(player)) {
                continue;
            }
            double distance = player.getLocation().distanceSquared(from);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = player;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- events

    /** Revenge mode: a bot that gets hit by a player starts attacking that player. */
    public void onDamaged(Entity victim, Entity damager) {
        if (!plugin.getConfig().getBoolean("revenge-mode", true)) {
            return;
        }
        Bot bot = find(victim);
        if (bot == null || !(damager instanceof Player player) || !canTarget(player)) {
            return;
        }
        if (bot.mode != Mode.ATTACK) {
            attack(bot, player);
        }
    }

    public void onDeath(EntityDeathEvent event) {
        Bot bot = find(event.getEntity());
        if (bot == null) {
            return;
        }
        if (!plugin.getConfig().getBoolean("bot.drop-items", false)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> destroy(bot));
    }
}
