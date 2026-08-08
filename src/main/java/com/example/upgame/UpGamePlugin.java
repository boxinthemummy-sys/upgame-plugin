package com.example.upgame;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public class UpGamePlugin extends JavaPlugin implements Listener, TabExecutor {

    private boolean gameRunning = false;
    private Player playerA = null;
    private Player playerB = null;
    private BukkitRunnable gameTask = null;

    // 인벤토리 동기화용 플래그 (이벤트 재귀 방지)
    private boolean syncingInventory = false;

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        getCommand("upgame").setExecutor(this);
        getCommand("upgame").setTabCompleter(this);
        getLogger().info("UpGame 플러그인이 활성화되었습니다.");
    }

    @Override
    public void onDisable() {
        stopGame();
        getLogger().info("UpGame 플러그인이 비활성화되었습니다.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("§c사용법: /upgame <start|stop|set|status>");
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "set":
                if (args.length < 3) {
                    sender.sendMessage("§c사용법: /upgame set <플레이어A> <플레이어B>");
                    return true;
                }
                Player targetA = Bukkit.getPlayerExact(args[1]);
                Player targetB = Bukkit.getPlayerExact(args[2]);
                if (targetA == null || targetB == null) {
                    sender.sendMessage("§c플레이어를 찾을 수 없습니다.");
                    return true;
                }
                if (targetA.equals(targetB)) {
                    sender.sendMessage("§c같은 플레이어를 A와 B로 지정할 수 없습니다.");
                    return true;
                }
                playerA = targetA;
                playerB = targetB;
                sender.sendMessage("§a플레이어 A: " + playerA.getName() + ", 플레이어 B: " + playerB.getName() + " 로 설정되었습니다.");
                break;

            case "start":
                if (playerA == null || playerB == null) {
                    sender.sendMessage("§c먼저 /upgame set <A> <B> 로 플레이어를 설정하세요.");
                    return true;
                }
                if (gameRunning) {
                    sender.sendMessage("§c이미 게임이 진행 중입니다.");
                    return true;
                }
                startGame();
                Bukkit.broadcastMessage("§6[UpGame] §e게임이 시작되었습니다! " + playerA.getName() + "(A) & " + playerB.getName() + "(B)");
                break;

            case "stop":
                if (!gameRunning) {
                    sender.sendMessage("§c게임이 진행 중이 아닙니다.");
                    return true;
                }
                stopGame();
                Bukkit.broadcastMessage("§6[UpGame] §c게임이 종료되었습니다.");
                break;

            case "status":
                if (playerA == null || playerB == null) {
                    sender.sendMessage("§e설정된 플레이어가 없습니다.");
                } else {
                    sender.sendMessage("§eA: " + playerA.getName() + ", B: " + playerB.getName() +
                            (gameRunning ? " §a[진행중]" : " §7[대기중]"));
                }
                break;

            default:
                sender.sendMessage("§c알 수 없는 명령어입니다. 사용법: /upgame <start|stop|set|status>");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length == 1) {
            list.addAll(Arrays.asList("start", "stop", "set", "status"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                list.add(p.getName());
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("set")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                list.add(p.getName());
            }
        }
        return list;
    }

    private void startGame() {
        gameRunning = true;

        // B에게 중력 제거 (떨어지지 않도록)
        playerB.setGravity(false);
        playerB.setAllowFlight(true);
        playerB.setFlying(true);

        // 인벤토리 초기 동기화 (A 기준)
        syncInventoryFromA();

        gameTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!gameRunning || playerA == null || playerB == null) {
                    stopGame();
                    return;
                }
                if (!playerA.isOnline() || !playerB.isOnline()) {
                    Bukkit.broadcastMessage("§6[UpGame] §c플레이어가 접속을 종료하여 게임을 중단합니다.");
                    stopGame();
                    return;
                }

                // B를 A 위 3칸으로 이동
                Location aLoc = playerA.getLocation();
                Location targetLoc = aLoc.clone().add(0, 3.0, 0);
                targetLoc.setYaw(aLoc.getYaw());
                targetLoc.setPitch(aLoc.getPitch());

                // 부드러운 이동을 위해 teleport 사용
                playerB.teleport(targetLoc);

                // 체력 동기화 (A 기준으로 B 맞춤)
                if (playerA.getHealth() != playerB.getHealth()) {
                    playerB.setHealth(Math.min(playerA.getHealth(), playerB.getMaxHealth()));
                }
                // 허기 동기화
                if (playerA.getFoodLevel() != playerB.getFoodLevel()) {
                    playerB.setFoodLevel(playerA.getFoodLevel());
                }
                playerB.setSaturation(playerA.getSaturation());
            }
        };
        gameTask.runTaskTimer(this, 0L, 1L); // 매 틱(1/20초)마다 실행
    }

    private void stopGame() {
        gameRunning = false;
        if (gameTask != null) {
            gameTask.cancel();
            gameTask = null;
        }
        if (playerB != null && playerB.isOnline()) {
            playerB.setGravity(true);
            playerB.setAllowFlight(false);
            playerB.setFlying(false);
        }
        playerA = null;
        playerB = null;
    }

    // A의 인벤토리를 B에 복사
    private void syncInventoryFromA() {
        if (playerA == null || playerB == null) return;
        syncingInventory = true;
        try {
            ItemStack[] contents = playerA.getInventory().getContents();
            playerB.getInventory().setContents(contents.clone());
        } finally {
            syncingInventory = false;
        }
    }

    // B의 인벤토리를 A에 복사
    private void syncInventoryFromB() {
        if (playerA == null || playerB == null) return;
        syncingInventory = true;
        try {
            ItemStack[] contents = playerB.getInventory().getContents();
            playerA.getInventory().setContents(contents.clone());
        } finally {
            syncingInventory = false;
        }
    }

    // ========== 이벤트 핸들러 ==========

    // 플레이어 A는 블록 부수기 불가
    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (!gameRunning) return;
        if (event.getPlayer().equals(playerA)) {
            event.setCancelled(true);
            playerA.sendMessage("§c당신은 블록을 부술 수 없습니다! B만 부술 수 있습니다.");
        }
    }

    // 체력 공유 - A가 데미지 받으면 B도 동일 데미지
    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (!gameRunning) return;
        if (!(event.getEntity() instanceof Player)) return;

        Player damaged = (Player) event.getEntity();
        double damage = event.getFinalDamage();

        if (damaged.equals(playerA) && playerB != null && playerB.isOnline()) {
            // A가 맞으면 B도 맞음 (단, 중복 데미지 방지를 위해 B가 맞은 경우는 제외)
            Bukkit.getScheduler().runTask(this, () -> {
                if (playerB != null && playerB.isOnline()) {
                    double newHealth = playerB.getHealth() - damage;
                    playerB.setHealth(Math.max(newHealth, 0));
                }
            });
        } else if (damaged.equals(playerB) && playerA != null && playerA.isOnline()) {
            // B가 맞으면 A도 맞음
            Bukkit.getScheduler().runTask(this, () -> {
                if (playerA != null && playerA.isOnline()) {
                    double newHealth = playerA.getHealth() - damage;
                    playerA.setHealth(Math.max(newHealth, 0));
                }
            });
        }
    }

    // 허기 공유
    @EventHandler
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!gameRunning) return;
        if (!(event.getEntity() instanceof Player)) return;

        Player p = (Player) event.getEntity();
        int newLevel = event.getFoodLevel();

        if (p.equals(playerA) && playerB != null) {
            playerB.setFoodLevel(newLevel);
        } else if (p.equals(playerB) && playerA != null) {
            playerA.setFoodLevel(newLevel);
        }
    }

    // 인벤토리 변경 시 동기화
    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!gameRunning || syncingInventory) return;
        if (!(event.getWhoClicked() instanceof Player)) return;

        Player p = (Player) event.getWhoClicked();
        if (p.equals(playerA)) {
            Bukkit.getScheduler().runTaskLater(this, this::syncInventoryFromA, 1L);
        } else if (p.equals(playerB)) {
            Bukkit.getScheduler().runTaskLater(this, this::syncInventoryFromB, 1L);
        }
    }

    @EventHandler
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (!gameRunning) return;
        Player p = event.getPlayer();
        if (p.equals(playerA)) {
            Bukkit.getScheduler().runTaskLater(this, this::syncInventoryFromA, 1L);
        } else if (p.equals(playerB)) {
            Bukkit.getScheduler().runTaskLater(this, this::syncInventoryFromB, 1L);
        }
    }

    @EventHandler
    public void onPlayerPickupItem(org.bukkit.event.entity.EntityPickupItemEvent event) {
        if (!gameRunning) return;
        if (!(event.getEntity() instanceof Player)) return;
        Player p = (Player) event.getEntity();
        if (p.equals(playerA)) {
            Bukkit.getScheduler().runTaskLater(this, this::syncInventoryFromA, 1L);
        } else if (p.equals(playerB)) {
            Bukkit.getScheduler().runTaskLater(this, this::syncInventoryFromB, 1L);
        }
    }

    @EventHandler
    public void onPlayerSwapHandItems(PlayerSwapHandItemsEvent event) {
        if (!gameRunning) return;
        Player p = event.getPlayer();
        if (p.equals(playerA)) {
            Bukkit.getScheduler().runTaskLater(this, this::syncInventoryFromA, 1L);
        } else if (p.equals(playerB)) {
            Bukkit.getScheduler().runTaskLater(this, this::syncInventoryFromB, 1L);
        }
    }

    @EventHandler
    public void onPlayerItemHeld(PlayerItemHeldEvent event) {
        if (!gameRunning) return;
        Player p = event.getPlayer();
        if (p.equals(playerA) && playerB != null) {
            playerB.getInventory().setHeldItemSlot(event.getNewSlot());
        } else if (p.equals(playerB) && playerA != null) {
            playerA.getInventory().setHeldItemSlot(event.getNewSlot());
        }
    }
}
