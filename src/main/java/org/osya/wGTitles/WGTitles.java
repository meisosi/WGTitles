package org.osya.wGTitles;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.util.Ticks;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class WGTitles extends JavaPlugin implements Listener {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final Map<UUID, Set<String>> playerRegions = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("wgtitles")) {
            return false;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("wgtitles.reload") && !sender.isOp()) {
                sender.sendMessage("\u00A7cYou don't have permission to do that.");
                return true;
            }

            try {
                reloadConfig();
                playerRegions.clear();
                sender.sendMessage("\u00A7aWGTitles configuration reloaded.");
            } catch (Exception e) {
                sender.sendMessage("\u00A7cError reloading WGTitles: " + e.getMessage());
                getLogger().warning("Error reloading config: " + e.getMessage());
            }
            return true;
        }

        sender.sendMessage("\u00A76WGTitles plugin - usage: /wgtitles reload");
        return true;
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        UUID uid = player.getUniqueId();

        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionQuery query = container.createQuery();
            ApplicableRegionSet set = query.getApplicableRegions(BukkitAdapter.adapt(player.getLocation()));

            Set<String> now = new HashSet<>();
            for (ProtectedRegion region : set.getRegions()) {
                now.add(region.getId());
            }

            Set<String> before = playerRegions.getOrDefault(uid, Collections.emptySet());

            Set<String> entered = new HashSet<>(now);
            entered.removeAll(before);

            Set<String> left = new HashSet<>(before);
            left.removeAll(now);

            if (!entered.isEmpty()) {
                Optional<ProtectedRegion> top = set.getRegions().stream()
                        .filter(region -> entered.contains(region.getId()))
                        .max(Comparator.comparingInt(ProtectedRegion::getPriority));
                top.ifPresent(region -> sendGreeting(player, region.getId()));
            }

            if (!left.isEmpty()) {
                sendFarewell(player, left.iterator().next());
            }

            playerRegions.put(uid, now);
        } catch (Exception e) {
            getLogger().warning("Error during region check for player " + player.getName() + ": " + e.getMessage());
        }
    }

    private void sendGreeting(Player player, String regionId) {
        RegionTitle title = getRegionTitle(regionId, "greeting");
        if (title != null) {
            sendTitle(player, title);
        }
    }

    private void sendFarewell(Player player, String regionId) {
        RegionTitle title = getRegionTitle(regionId, "farewell");
        if (title == null) {
            title = getRegionTitle(regionId, "fareweel");
        }
        if (title != null) {
            sendTitle(player, title);
        }
    }

    private RegionTitle getRegionTitle(String regionId, String type) {
        FileConfiguration cfg = getConfig();
        String pathBase = "regions." + regionId + "." + type;
        if (!cfg.isConfigurationSection(pathBase)) {
            return null;
        }

        String title = cfg.getString(pathBase + ".title", null);
        String subtitle = cfg.getString(pathBase + ".subtitle", "");
        int fadeIn = cfg.getInt(pathBase + ".fadeIn", 10);
        int stay = cfg.getInt(pathBase + ".stay", 70);
        int fadeOut = cfg.getInt(pathBase + ".fadeOut", 20);
        String sound = cfg.getString(pathBase + ".sound", null);

        if (title == null && (sound == null || sound.isEmpty())) {
            return null;
        }

        return new RegionTitle(title, subtitle, fadeIn, stay, fadeOut, sound);
    }

    private void sendTitle(Player player, RegionTitle title) {
        if (title.title() != null) {
            Component titleComponent = renderMiniMessage(title.title());
            Component subtitleComponent = renderMiniMessage(title.subtitle());
            Title.Times times = Title.Times.times(
                    Ticks.duration(title.fadeIn()),
                    Ticks.duration(title.stay()),
                    Ticks.duration(title.fadeOut())
            );
            player.showTitle(Title.title(titleComponent, subtitleComponent, times));
        }

        if (title.sound() != null && !title.sound().isEmpty()) {
            playSound(player, title.sound());
        }
    }

    private void playSound(Player player, String soundStr) {
        String candidate = soundStr;
        if (candidate.contains(":")) {
            candidate = candidate.substring(candidate.indexOf(":") + 1);
        }
        candidate = candidate.replace('-', '_').replace('.', '_').toUpperCase(Locale.ROOT);
        try {
            Sound sound = Sound.valueOf(candidate);
            player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
        } catch (IllegalArgumentException e) {
            getLogger().warning("Sound not found for name: " + soundStr + " (tried: " + candidate + ")");
        }
    }

    private Component renderMiniMessage(String input) {
        if (input == null || input.isEmpty()) {
            return Component.empty();
        }
        try {
            return MINI_MESSAGE.deserialize(input);
        } catch (Exception e) {
            getLogger().warning("Failed to parse MiniMessage text: '" + input + "' (" + e.getMessage() + ")");
            return Component.text(input);
        }
    }

    private record RegionTitle(String title, String subtitle, int fadeIn, int stay, int fadeOut, String sound) {
    }
}
