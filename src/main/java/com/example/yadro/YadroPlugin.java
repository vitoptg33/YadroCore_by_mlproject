package com.example.yadro;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class YadroPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {

    private String tagName;
    private int radius;
    private Material centerMat, verticesMat, innerRingMat, defaultMat;
    private int blockBrightness, skyBrightness;
    private double defaultSpeed;

    @Override
    public void onEnable() {
        // Сохраняем дефолтную конфигурацию
        saveDefaultConfig();

        // Загружаем настройки
        loadConfig();

        // Регистрируем команду и автодополнение
        getCommand("yadro").setExecutor(this);
        getCommand("yadro").setTabCompleter(this);
        getLogger().info("Yadro plugin enabled!");
    }

    private void loadConfig() {
        tagName = getConfig().getString("entity.tag", "yadro");
        radius = getConfig().getInt("core.radius", 3);
        centerMat = Material.valueOf(getConfig().getString("core.materials.center", "WAXED_COPPER_BLOCK"));
        verticesMat = Material.valueOf(getConfig().getString("core.materials.vertices", "WAXED_COPPER_BLOCK"));
        innerRingMat = Material.valueOf(getConfig().getString("core.materials.inner_ring", "WAXED_COPPER_BLOCK"));
        defaultMat = Material.valueOf(getConfig().getString("core.materials.default", "SEA_LANTERN"));
        blockBrightness = getConfig().getInt("core.brightness.block", 15);
        skyBrightness = getConfig().getInt("core.brightness.sky", 0);
        defaultSpeed = getConfig().getDouble("movement.default_speed", 0.5);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Проверка прав (только OP/admin)
        if (!sender.isOp() && !sender.hasPermission("yadro.admin")) {
            // Молча игнорируем или пишем кратко, если хочешь
            return true;
        }

        if (args.length == 0) return false;

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "create":
                handleCreate(sender);
                break;
            case "delete":
                handleDelete(sender);
                break;
            case "move":
                handleMove(sender, args);
                break;
            case "spawn":
                handleSpawn(sender, args);
                break;
            default:
                // Если команда неверная, ничего не пишем в чат, как просили
                break;
        }

        return true;
    }

    // --- ЛОГИКА СОЗДАНИЯ (CREATE) ---
    private void handleCreate(CommandSender sender) {
        if (!(sender instanceof Player)) return;
        Player player = (Player) sender;
        Location center = player.getLocation();

        // Выравниваем центр по сетке блоков, чтобы было ровно
        center.setX(Math.floor(center.getX()) + 0.5);
        center.setY(Math.floor(center.getY()) + 0.5);
        center.setZ(Math.floor(center.getZ()) + 0.5);

        createCoreAt(center);
    }

    private void createCoreAt(Location center) {
        // Сначала удаляем старые ядра
        deleteOldCores(center.getWorld());

        for (int x = -this.radius; x <= this.radius; x++) {
            for (int y = -this.radius; y <= this.radius; y++) {
                for (int z = -this.radius; z <= this.radius; z++) {

                    // Формула октаэдра (ромбической сферы): |x| + |y| + |z| <= radius
                    int distance = Math.abs(x) + Math.abs(y) + Math.abs(z);

                    if (distance <= this.radius) {
                        Location spawnLoc = center.clone().add(x, y, z);

                        // Определяем материал по узору
                        Material mat = getMaterialForPattern(x, y, z, distance);

                        spawnBlockDisplay(spawnLoc, mat);
                    }
                }
            }
        }
        // Никаких сообщений в чат ("Успешно" и т.д.) — полная тишина.
    }

    // --- ЛОГИКА СПАВНА ПО КООРДИНАТАМ (SPAWN) ---
    private void handleSpawn(CommandSender sender, String[] args) {
        if (args.length < 4) return;

        try {
            int x = Integer.parseInt(args[1]);
            int y = Integer.parseInt(args[2]);
            int z = Integer.parseInt(args[3]);

            World world;
            if (sender instanceof Player) {
                world = ((Player) sender).getWorld();
            } else {
                world = getServer().getWorlds().get(0); // default world
            }

            Location center = new Location(world, x + 0.5, y + 0.5, z + 0.5);
            createCoreAt(center);

        } catch (NumberFormatException e) {
            // Ошибка формата цифр - молчим
        }
    }

    // --- ЛОГИКА УДАЛЕНИЯ (DELETE) ---
    private void handleDelete(CommandSender sender) {
        if (sender instanceof Player) {
            deleteOldCores(((Player) sender).getWorld());
        } else {
            // Если из консоли, чистим во всех мирах
            for (World w : Bukkit.getWorlds()) {
                deleteOldCores(w);
            }
        }
    }

    // --- ЛОГИКА ПЕРЕМЕЩЕНИЯ (MOVE) ---
    private void handleMove(CommandSender sender, String[] args) {
        // Ожидаем: /yadro move x y z speed [world]
        // Для консоли world обязателен

        if (args.length < 5) return;

        try {
            double toX = Double.parseDouble(args[1]);
            double toY = Double.parseDouble(args[2]);
            double toZ = Double.parseDouble(args[3]);

            double speed = args.length >= 5 ? Double.parseDouble(args[4]) : defaultSpeed; // Блоков за тик

            World world;
            if (sender instanceof Player) {
                world = ((Player) sender).getWorld();
            } else {
                if (args.length >= 6) {
                    String worldName = args[5];
                    world = getServer().getWorld(worldName);
                    if (world == null) return;
                } else {
                    world = getServer().getWorlds().get(0); // default world
                }
            }

            Location toLoc = new Location(world, toX, toY, toZ);

            moveCore(world, toLoc, speed);

        } catch (NumberFormatException e) {
            // Ошибка формата цифр - молчим или логируем в консоль
        }
    }

    // --- ВСПОМОГАТЕЛЬНЫЕ МЕТОДЫ ---

    // Определение материала на основе координат (Узор)
    private Material getMaterialForPattern(int x, int y, int z, int distance) {
        // Центр
        if (x == 0 && y == 0 && z == 0) return centerMat;

        // Вершины (концы ромба)
        if (distance == radius) return verticesMat;

        // Внутреннее кольцо (на y=0, диагонали)
        if (y == 0 && Math.abs(x) == 1 && Math.abs(z) == 1) return innerRingMat;

        // Остальное
        return defaultMat;
    }

    private void deleteOldCores(World world) {
        for (Entity e : world.getEntities()) {
            if (e.getScoreboardTags().contains(tagName)) {
                e.remove();
            }
        }
    }

    private void spawnBlockDisplay(Location loc, Material mat) {
        BlockDisplay bd = (BlockDisplay) loc.getWorld().spawnEntity(loc, EntityType.BLOCK_DISPLAY);
        bd.setBlock(Bukkit.createBlockData(mat));
        bd.addScoreboardTag(tagName);

        // Настройка яркости из конфига
        bd.setBrightness(new BlockDisplay.Brightness(blockBrightness, skyBrightness));

        // Включаем интерполяцию телепортации для плавного перемещения
        bd.setTeleportDuration(2);

        // ВАЖНО: Убираем поворот, чтобы блоки стояли ровно по сетке
        // Scale 1, Rotation 0.
        bd.setTransformation(new Transformation(
            new Vector3f(0f, 0f, 0f),       // Translation (смещение внутри блока)
            new AxisAngle4f(0f, 0f, 0f, 1f), // Left Rotation (нет поворота)
            new Vector3f(1f, 1f, 1f),       // Scale (размер 1 к 1)
            new AxisAngle4f(0f, 0f, 0f, 1f)  // Right Rotation
        ));

        // Принудительно ставим yaw/pitch в 0, чтобы сущность смотрела ровно
        loc.setYaw(0);
        loc.setPitch(0);
        bd.teleport(loc);
    }

    private void moveCore(World world, Location toCenter, double speed) {
        // Собираем все части ядра в мире
        List<BlockDisplay> coreParts = new ArrayList<>();

        for (Entity e : world.getEntities()) {
            if (e instanceof BlockDisplay && e.getScoreboardTags().contains(tagName)) {
                coreParts.add((BlockDisplay) e);
            }
        }

        if (coreParts.isEmpty()) return;

        // Вычисляем текущий центр ядра как среднее положение всех частей
        double sumX = 0, sumY = 0, sumZ = 0;
        for (BlockDisplay bd : coreParts) {
            Location loc = bd.getLocation();
            sumX += loc.getX();
            sumY += loc.getY();
            sumZ += loc.getZ();
        }
        Location fromCenter = new Location(world, sumX / coreParts.size(), sumY / coreParts.size(), sumZ / coreParts.size());

        // Вектор движения
        Vector direction = toCenter.toVector().subtract(fromCenter.toVector());
        double totalDistance = direction.length();
        Vector velocity = direction.normalize().multiply(speed); // Смещение за 1 тик

        new BukkitRunnable() {
            double traveled = 0;

            @Override
            public void run() {
                if (traveled >= totalDistance || coreParts.isEmpty()) {
                    this.cancel();
                    return;
                }

                // Если остался маленький кусочек пути, двигаем ровно на него
                Vector step = velocity;
                if (traveled + speed > totalDistance) {
                    step = direction.normalize().multiply(totalDistance - traveled);
                }

                for (BlockDisplay bd : coreParts) {
                    if (bd.isValid()) {
                        Location newLoc = bd.getLocation().add(step);
                        bd.teleport(newLoc);
                    }
                }

                traveled += speed;
            }
        }.runTaskTimer(this, 0L, 1L); // Запускаем каждый тик (20 раз в секунду)
    }

    // --- TAB COMPLETION (ПОДСКАЗКИ) ---
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        
        if (args.length == 1) {
            completions.add("create");
            completions.add("delete");
            completions.add("move");
            completions.add("spawn");
        }
        else if (args.length > 1 && args[0].equalsIgnoreCase("move")) {
            if (!(sender instanceof Player)) return completions;
            Player p = (Player) sender;

            // Подсказываем координаты блока, на который смотрит игрок
            Location target = p.getTargetBlock(null, 10).getLocation();

            // move [x] [y] [z] [speed]
            if (args.length >= 2 && args.length <= 4) {
                // Подсказка КУДА
                if (args.length == 2) completions.add(String.valueOf(target.getBlockX()));
                if (args.length == 3) completions.add(String.valueOf(target.getBlockY()));
                if (args.length == 4) completions.add(String.valueOf(target.getBlockZ()));
            }
            if (args.length == 5) {
                completions.add(String.valueOf(defaultSpeed)); // Скорость по умолчанию
                completions.add("0.5");
                completions.add("1.0");
            }
        }
        return completions;
    }
}