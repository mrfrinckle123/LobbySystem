package com.diamondsmp.lobby;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class LobbyPlugin extends JavaPlugin implements Listener {

    private final Set<UUID> teleporting = new HashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
    }

    public String getLobbyWorld() {
        return getConfig().getString("lobby.world", "world");
    }

    public boolean isLobby(Player p) {
        return p.getWorld().getName().equalsIgnoreCase(getLobbyWorld());
    }

    public Location getLobbyLocation() {
        World w = Bukkit.getWorld(getLobbyWorld());
        if (w == null) return null;
        if (!getConfig().contains("lobby.x")) return w.getSpawnLocation();
        return new Location(
                w,
                getConfig().getDouble("lobby.x"),
                getConfig().getDouble("lobby.y"),
                getConfig().getDouble("lobby.z"),
                (float) getConfig().getDouble("lobby.yaw"),
                (float) getConfig().getDouble("lobby.pitch")
        );
    }

    private void saveSurvivalInventory(Player p) {
        File file = new File(getDataFolder(), "inventories/" + p.getUniqueId() + ".yml");
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("contents", p.getInventory().getContents());
        cfg.set("armor", p.getInventory().getArmorContents());
        cfg.set("offhand", p.getInventory().getItemInOffHand());
        try {
            cfg.save(file);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @SuppressWarnings("unchecked")
    private void loadSurvivalInventory(Player p) {
        File file = new File(getDataFolder(), "inventories/" + p.getUniqueId() + ".yml");
        p.getInventory().clear();
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        List<ItemStack> contents = (List<ItemStack>) cfg.getList("contents");
        List<ItemStack> armor = (List<ItemStack>) cfg.getList("armor");
        if (contents != null) p.getInventory().setContents(contents.toArray(new ItemStack[0]));
        if (armor != null) p.getInventory().setArmorContents(armor.toArray(new ItemStack[0]));
        ItemStack offhand = cfg.getItemStack("offhand");
        if (offhand != null) p.getInventory().setItemInOffHand(offhand);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;

        if (cmd.getName().equalsIgnoreCase("setlobby")) {
            Location loc = p.getLocation();
            getConfig().set("lobby.world", loc.getWorld().getName());
            getConfig().set("lobby.x", loc.getX());
            getConfig().set("lobby.y", loc.getY());
            getConfig().set("lobby.z", loc.getZ());
            getConfig().set("lobby.yaw", loc.getYaw());
            getConfig().set("lobby.pitch", loc.getPitch());
            saveConfig();
            p.sendMessage("§b◆ §aLobby spawn saved in §f" + loc.getWorld().getName() + "§a!");
            return true;
        }

        if (cmd.getName().equalsIgnoreCase("lobby")) {
            Location lobby = getLobbyLocation();
            if (lobby == null) return true;

            if (isLobby(p) || p.hasPermission("lobby.bypass")) {
                p.teleport(lobby);
                p.sendMessage("§b◆ §fTeleported to the §bLobby§f.");
                return true;
            }

            if (teleporting.contains(p.getUniqueId())) return true;
            teleporting.add(p.getUniqueId());
            Location start = p.getLocation();
            p.sendMessage("§b◆ §7Teleporting to Lobby in §b5 seconds§7. Don't move!");

            new BukkitRunnable() {
                int seconds = 5;
                @Override
                public void run() {
                    if (!p.isOnline() || !teleporting.contains(p.getUniqueId())) {
                        cancel();
                        return;
                    }
                    if (p.getLocation().distanceSquared(start) > 0.25) {
                        teleporting.remove(p.getUniqueId());
                        p.sendMessage("§c◆ Teleport cancelled because you moved!");
                        cancel();
                        return;
                    }
                    if (seconds <= 0) {
                        teleporting.remove(p.getUniqueId());
                        p.teleport(lobby);
                        p.sendMessage("§b◆ §fTeleported to the §bLobby§f.");
                        cancel();
                        return;
                    }
                    seconds--;
                }
            }.runTaskTimer(this, 0L, 20L);
            return true;
        }
        return false;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!isLobby(p)) saveSurvivalInventory(p);
        p.getInventory().clear();
        Location lobby = getLobbyLocation();
        if (lobby != null) p.teleport(lobby);
        p.setGameMode(GameMode.ADVENTURE);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!isLobby(p)) saveSurvivalInventory(p);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        String fromWorld = e.getFrom().getName();
        String lobbyWorld = getLobbyWorld();

        if (!fromWorld.equalsIgnoreCase(lobbyWorld) && isLobby(p)) {
            saveSurvivalInventory(p);
            p.getInventory().clear();
            p.setGameMode(GameMode.ADVENTURE);
        } else if (fromWorld.equalsIgnoreCase(lobbyWorld) && !isLobby(p)) {
            loadSurvivalInventory(p);
            p.setGameMode(GameMode.SURVIVAL);
        }
    }

    @EventHandler
    public void onCommandPreprocess(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!isLobby(p) || p.hasPermission("lobby.admin")) return;
        String msg = e.getMessage().toLowerCase();
        if (msg.startsWith("/kit") || msg.startsWith("/tpa") || msg.startsWith("/string")) {
            e.setCancelled(true);
            p.sendMessage("§c◆ You can only use SMP commands inside the Survival world!");
        }
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            if (isLobby(p)) e.setCancelled(true);
            if (teleporting.remove(p.getUniqueId())) {
                p.sendMessage("§c◆ Teleport cancelled because you took damage!");
            }
        }
    }

    @EventHandler
    public void onHunger(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && isLobby(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (isLobby(e.getPlayer()) && !e.getPlayer().hasPermission("lobby.admin")) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (isLobby(e.getPlayer()) && !e.getPlayer().hasPermission("lobby.admin")) e.setCancelled(true);
    }
}
