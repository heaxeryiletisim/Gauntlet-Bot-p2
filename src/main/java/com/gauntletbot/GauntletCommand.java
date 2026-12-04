package com.gauntletbot;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class GauntletCommand implements TabExecutor {

    private static final String ADMIN = "gauntletbot.admin";
    private static final List<String> ADMIN_SUBCOMMANDS =
            List.of("spawn", "remove", "removeall", "list", "attack", "follow", "stop");

    private final GauntletBot plugin;

    public GauntletCommand(GauntletBot plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        LanguageManager lang = plugin.getLanguageManager();
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("help")) {
            sendHelp(sender);
            return true;
        }

        if (sub.equals("language")) {
            handleLanguage(sender, args);
            return true;
        }

        if (ADMIN_SUBCOMMANDS.contains(sub)) {
            if (!sender.hasPermission(ADMIN)) {
                lang.send(sender, "no-permission");
                return true;
            }
            switch (sub) {
                case "spawn" -> handleSpawn(sender, args);
                case "remove" -> handleRemove(sender, args);
                case "removeall" -> handleRemoveAll(sender);
                case "list" -> handleList(sender);
                case "attack" -> handleAttack(sender, args);
                case "follow" -> handleFollow(sender, args);
                case "stop" -> handleStop(sender, args);
                default -> {
                }
            }
            return true;
        }

        lang.send(sender, "unknown-command", Placeholder.unparsed("label", label));
        return true;
    }

    // ------------------------------------------------------------------ help

    private void sendHelp(CommandSender sender) {
        LanguageManager lang = plugin.getLanguageManager();
        lang.send(sender, "help.header");
        lang.send(sender, "help.language");
        if (sender.hasPermission(ADMIN)) {
            for (String sub : ADMIN_SUBCOMMANDS) {
                lang.send(sender, "help." + sub);
            }
        }
    }

    // -------------------------------------------------------------- language

    private void handleLanguage(CommandSender sender, String[] args) {
        LanguageManager lang = plugin.getLanguageManager();

        if (!(sender instanceof Player player)) {
            lang.send(sender, "players-only");
            return;
        }

        if (!player.hasPermission("gauntletbot.language")) {
            lang.send(player, "no-permission");
            return;
        }

        if (args.length < 2) {
            LanguageManager.Language current = lang.get(lang.languageOf(player));
            lang.send(player, "language.current",
                    Placeholder.unparsed("language", current.nativeName()));
            lang.send(player, "language.usage",
                    Placeholder.unparsed("languages", lang.availableNames()));
            return;
        }

        Optional<String> code = lang.resolve(args[1]);
        if (code.isEmpty()) {
            lang.send(player, "language.unknown",
                    Placeholder.unparsed("input", args[1]),
                    Placeholder.unparsed("languages", lang.availableNames()));
            return;
        }

        lang.setLanguage(player, code.get());
        lang.send(player, "language.changed",
                Placeholder.unparsed("language", lang.get(code.get()).nativeName()));
    }

    // ------------------------------------------------------------------ bots

    private void handleSpawn(CommandSender sender, String[] args) {
        LanguageManager lang = plugin.getLanguageManager();
        BotManager bots = plugin.getBotManager();

        if (!(sender instanceof Player player)) {
            lang.send(sender, "players-only");
            return;
        }

        String name = args.length > 1 ? args[1] : bots.nextName();
        if (!bots.isValidName(name)) {
            lang.send(sender, "bot.invalid-name");
            return;
        }
        if (bots.get(name) != null) {
            lang.send(sender, "bot.name-taken", Placeholder.unparsed("name", name));
            return;
        }

        int max = plugin.getConfig().getInt("max-bots", 20);
        if (bots.count() >= max) {
            lang.send(sender, "bot.limit", Placeholder.unparsed("max", String.valueOf(max)));
            return;
        }

        BotManager.Bot bot = bots.spawn(name, player.getLocation());
        if (bot == null) {
            lang.send(sender, "bot.spawn-failed");
            return;
        }
        lang.send(sender, "bot.spawned", Placeholder.unparsed("name", bot.getName()));
    }

    private void handleRemove(CommandSender sender, String[] args) {
        LanguageManager lang = plugin.getLanguageManager();
        BotManager bots = plugin.getBotManager();

        if (args.length < 2) {
            lang.send(sender, "usage.remove");
            return;
        }
        BotManager.Bot bot = bots.get(args[1]);
        if (bot == null) {
            lang.send(sender, "bot.not-found", Placeholder.unparsed("name", args[1]));
            return;
        }
        String name = bot.getName();
        bots.destroy(bot);
        lang.send(sender, "bot.removed", Placeholder.unparsed("name", name));
    }

    private void handleRemoveAll(CommandSender sender) {
        LanguageManager lang = plugin.getLanguageManager();
        int removed = plugin.getBotManager().destroyAll();
        lang.send(sender, "bot.removed-all", Placeholder.unparsed("count", String.valueOf(removed)));
    }

    private void handleList(CommandSender sender) {
        LanguageManager lang = plugin.getLanguageManager();
        BotManager bots = plugin.getBotManager();

        if (bots.count() == 0) {
            lang.send(sender, "bot.none");
            return;
        }
        lang.send(sender, "bot.list-header", Placeholder.unparsed("count", String.valueOf(bots.count())));
        for (BotManager.Bot bot : bots.all()) {
            String mode = lang.plain(sender, "mode." + bot.getMode().name().toLowerCase(Locale.ROOT));
            lang.send(sender, "bot.list-entry",
                    Placeholder.unparsed("name", bot.getName()),
                    Placeholder.unparsed("mode", mode));
        }
    }

    private void handleAttack(CommandSender sender, String[] args) {
        LanguageManager lang = plugin.getLanguageManager();
        BotManager bots = plugin.getBotManager();

        if (args.length < 3) {
            lang.send(sender, "usage.attack");
            return;
        }
        List<BotManager.Bot> targets = resolve(args[1]);
        if (targets.isEmpty()) {
            sendNoBots(sender, args[1]);
            return;
        }
        Player victim = Bukkit.getPlayerExact(args[2]);
        if (victim == null) {
            lang.send(sender, "bot.player-not-found", Placeholder.unparsed("input", args[2]));
            return;
        }
        for (BotManager.Bot bot : targets) {
            bots.attack(bot, victim);
        }
        if (args[1].equalsIgnoreCase("all")) {
            lang.send(sender, "bot.attacking-all",
                    Placeholder.unparsed("count", String.valueOf(targets.size())),
                    Placeholder.unparsed("target", victim.getName()));
        } else {
            lang.send(sender, "bot.attacking",
                    Placeholder.unparsed("name", targets.get(0).getName()),
                    Placeholder.unparsed("target", victim.getName()));
        }
    }

    private void handleFollow(CommandSender sender, String[] args) {
        LanguageManager lang = plugin.getLanguageManager();
        BotManager bots = plugin.getBotManager();

        if (!(sender instanceof Player player)) {
            lang.send(sender, "players-only");
            return;
        }
        if (args.length < 2) {
            lang.send(sender, "usage.follow");
            return;
        }
        List<BotManager.Bot> targets = resolve(args[1]);
        if (targets.isEmpty()) {
            sendNoBots(sender, args[1]);
            return;
        }
        for (BotManager.Bot bot : targets) {
            bots.follow(bot, player);
        }
        if (args[1].equalsIgnoreCase("all")) {
            lang.send(sender, "bot.following-all",
                    Placeholder.unparsed("count", String.valueOf(targets.size())));
        } else {
            lang.send(sender, "bot.following",
                    Placeholder.unparsed("name", targets.get(0).getName()));
        }
    }

    private void handleStop(CommandSender sender, String[] args) {
        LanguageManager lang = plugin.getLanguageManager();
        BotManager bots = plugin.getBotManager();

        if (args.length < 2) {
            lang.send(sender, "usage.stop");
            return;
        }
        List<BotManager.Bot> targets = resolve(args[1]);
        if (targets.isEmpty()) {
            sendNoBots(sender, args[1]);
            return;
        }
        for (BotManager.Bot bot : targets) {
            bots.stop(bot);
        }
        if (args[1].equalsIgnoreCase("all")) {
            lang.send(sender, "bot.stopped-all",
                    Placeholder.unparsed("count", String.valueOf(targets.size())));
        } else {
            lang.send(sender, "bot.stopped",
                    Placeholder.unparsed("name", targets.get(0).getName()));
        }
    }

    private List<BotManager.Bot> resolve(String arg) {
        BotManager bots = plugin.getBotManager();
        if (arg.equalsIgnoreCase("all")) {
            return new ArrayList<>(bots.all());
        }
        BotManager.Bot bot = bots.get(arg);
        return bot == null ? List.of() : List.of(bot);
    }

    private void sendNoBots(CommandSender sender, String arg) {
        LanguageManager lang = plugin.getLanguageManager();
        if (arg.equalsIgnoreCase("all")) {
            lang.send(sender, "bot.none");
        } else {
            lang.send(sender, "bot.not-found", Placeholder.unparsed("name", arg));
        }
    }

    // ------------------------------------------------------------ tab complete

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission(ADMIN);

        if (args.length == 1) {
            List<String> options = new ArrayList<>(List.of("help", "language"));
            if (admin) {
                options.addAll(ADMIN_SUBCOMMANDS);
            }
            return filter(options, args[0]);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (args.length == 2 && sub.equals("language")) {
            List<String> options = new ArrayList<>();
            for (LanguageManager.Language language : plugin.getLanguageManager().all()) {
                options.add(language.englishName().toLowerCase(Locale.ROOT));
            }
            return filter(options, args[1]);
        }

        if (!admin) {
            return List.of();
        }

        if (args.length == 2) {
            List<String> options = new ArrayList<>();
            for (BotManager.Bot bot : plugin.getBotManager().all()) {
                options.add(bot.getName());
            }
            switch (sub) {
                case "remove" -> {
                    return filter(options, args[1]);
                }
                case "attack", "follow", "stop" -> {
                    options.add("all");
                    return filter(options, args[1]);
                }
                default -> {
                    return List.of();
                }
            }
        }

        if (args.length == 3 && sub.equals("attack")) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                names.add(player.getName());
            }
            return filter(names, args[2]);
        }

        return List.of();
    }

    private static List<String> filter(List<String> options, String typed) {
        String lower = typed.toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower))
                .toList();
    }
}
