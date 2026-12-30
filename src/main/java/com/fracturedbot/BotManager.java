package com.fracturedbot;

import com.destroystokyo.paper.profile.PlayerProfile;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

public final class BotManager {
  private static final MiniMessage MINI = MiniMessage.miniMessage();

  private final FracturedBotPlugin plugin;
  private final NamespacedKey botKey;
  private final Map<UUID, Bot> botsByEntity = new ConcurrentHashMap<>();
  private final Map<UUID, FormationType> ownerFormations = new ConcurrentHashMap<>();
  private final Map<UUID, ThreatRecord> ownerThreats = new ConcurrentHashMap<>();
  private final Map<UUID, ThreatRecord> ownerAssistTargets = new ConcurrentHashMap<>();
  private final Map<String, PlayerProfile> skinCache = new ConcurrentHashMap<>();
  private final Random random = new Random();
  private BukkitTask aiTask;
  private long tickCounter;

  private record ThreatRecord(UUID targetId, long expiresAtMillis) {}

  public BotManager(FracturedBotPlugin plugin) {
    this.plugin = plugin;
    this.botKey = new NamespacedKey(plugin, "fractured_bot");
  }

  public void start() {
    stopTask();
    long interval = Math.max(1L, plugin.getConfig().getLong("tick-interval-ticks", 4L));
    aiTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, interval, interval);
  }

  public void stopTask() {
    if (aiTask != null) {
      aiTask.cancel();
      aiTask = null;
    }
  }

  public void shutdown() {
    stopTask();
    removeAllBots();
  }

  public void reload() {
    plugin.reloadConfig();
    start();
  }

  public boolean isBlockedWorld(World world) {
    if (world == null) {
      return true;
    }
    String name = world.getName().toLowerCase(Locale.ROOT);
    for (String blocked : plugin.getConfig().getStringList("blocked-worlds")) {
      if (blocked != null && blocked.trim().toLowerCase(Locale.ROOT).equals(name)) {
        return true;
      }
    }
    return false;
  }

  public int spawnBots(Player owner, int requestedCount, String customName, String customSkin) {
    if (isBlockedWorld(owner.getWorld())) {
      return -1;
    }
    int maxPerPlayer = plugin.getConfig().getInt("max-bots-per-player", 8);
    int maxServer = plugin.getConfig().getInt("max-server-bots", 64);
    boolean bypass = owner.hasPermission("fracturedbot.bypass.limit");
    int currentOwned = getBotsOf(owner.getUniqueId()).size();
    int allowed = bypass ? requestedCount : Math.min(requestedCount, maxPerPlayer - currentOwned);
    allowed = Math.min(allowed, maxServer - botsByEntity.size());
    if (allowed <= 0) {
      return 0;
    }

    double maxHealth = Math.max(2.0, plugin.getConfig().getDouble("bot-max-health", 20.0));
    boolean defaultGlow = plugin.getConfig().getBoolean("glowing", true);
    String skinMode = plugin.getConfig().getString("skin-mode", "PRESET").toUpperCase(Locale.ROOT);

    int spawned = 0;
    for (int i = 0; i < allowed; i++) {
      String botName =
          (customName != null && !customName.isBlank())
              ? (allowed == 1 ? customName : customName + "_" + (i + 1))
              : pickRandomName();
      String skinSource;
      if (customSkin != null && !customSkin.isBlank()) {
        skinSource = customSkin;
      } else if ("OWNER".equals(skinMode)) {
        skinSource = "owner";
      } else {
        skinSource = pickRandomSkinPreset();
      }

      Location spawnLoc = owner.getLocation().clone().add(randomOffset(), 0.0, randomOffset());
      Mannequin mannequin =
          owner
              .getWorld()
              .spawn(
                  spawnLoc,
                  Mannequin.class,
                  CreatureSpawnEvent.SpawnReason.CUSTOM,
                  entity -> {
                    entity.setAI(false);
                    entity.setCollidable(true);
                    entity.setRemoveWhenFarAway(false);
                    entity.setPersistent(false);
                    entity.setGlowing(defaultGlow);
                    entity.customName(formatBotName(botName));
                    entity.setCustomNameVisible(true);
                    entity.getPersistentDataContainer().set(botKey, PersistentDataType.BYTE, (byte) 1);
                    AttributeInstance attr = entity.getAttribute(Attribute.MAX_HEALTH);
                    if (attr != null) {
                      attr.setBaseValue(maxHealth);
                    }
                    entity.setHealth(maxHealth);
                  });

      Bot bot =
          new Bot(
              mannequin.getUniqueId(),
              owner.getUniqueId(),
              botName,
              skinSource,
              mannequin,
              BotMode.FOLLOW,
              defaultGlow);
      botsByEntity.put(mannequin.getUniqueId(), bot);
      applySkin(mannequin, owner, skinSource);
      updateVisualTag(bot);
      owner.getWorld().spawnParticle(
          Particle.END_ROD, spawnLoc.clone().add(0, 1.1, 0), 10, 0.3, 0.5, 0.3, 0.03);
      spawned++;
    }
    if (spawned > 0) {
      owner.playSound(owner.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
    }
    return spawned;
  }

  private Component formatBotName(String rawName) {
    String template =
        plugin
            .getConfig()
            .getString("name-format", "<gradient:#00E5FF:#7C5CFF><bold>✦ {name}</bold></gradient>");
    String safe = MINI.escapeTags(rawName);
    return MINI.deserialize(template.replace("{name}", safe));
  }

  private void applySkin(Mannequin mannequin, Player owner, String skinTarget) {
    if (mannequin == null || mannequin.isDead()) {
      return;
    }
    if (skinTarget == null || skinTarget.isBlank() || skinTarget.equalsIgnoreCase("owner")) {
      if (owner != null && owner.isOnline()) {
        PlayerProfile ownerProfile = owner.getPlayerProfile();
        if (ownerProfile.hasTextures()) {
          mannequin.setProfile(ResolvableProfile.resolvableProfile(ownerProfile));
          return;
        }
        resolveAndApplyAsync(mannequin, owner.getName());
      }
      return;
    }
    Player onlineMatch = Bukkit.getPlayerExact(skinTarget);
    if (onlineMatch != null && onlineMatch.getPlayerProfile().hasTextures()) {
      mannequin.setProfile(ResolvableProfile.resolvableProfile(onlineMatch.getPlayerProfile()));
      return;
    }
    resolveAndApplyAsync(mannequin, skinTarget);
  }

  private void resolveAndApplyAsync(Mannequin mannequin, String username) {
    if (username == null || username.isBlank()) {
      return;
    }
    String safeName = username.trim();
    if (safeName.length() > 16) {
      safeName = safeName.substring(0, 16);
    }
    String cacheKey = safeName.toLowerCase(Locale.ROOT);
    PlayerProfile cached = skinCache.get(cacheKey);
    if (cached != null) {
      mannequin.setProfile(ResolvableProfile.resolvableProfile(cached));
      return;
    }
    try {
      PlayerProfile initial = Bukkit.createProfile(safeName);
      initial
          .update()
          .thenAccept(
              completed -> {
                if (completed != null && completed.hasTextures()) {
                  skinCache.put(cacheKey, completed);
                  Bukkit.getScheduler()
                      .runTask(
                          plugin,
                          () -> {
                            if (mannequin.isValid() && !mannequin.isDead()) {
                              mannequin.setProfile(ResolvableProfile.resolvableProfile(completed));
                            }
                          });
                }
              })
          .exceptionally(ignored -> null);
    } catch (RuntimeException ignored) {
      // Keep default profile if lookup fails.
    }
  }

  public int setGlow(Player owner, boolean glowing) {
    int count = 0;
    for (Bot bot : getBotsOf(owner.getUniqueId())) {
      bot.setGlowing(glowing);
      bot.getEntity().setGlowing(glowing);
      count++;
    }
    return count;
  }

  public boolean isSquadGlowing(UUID ownerId) {
    List<Bot> owned = getBotsOf(ownerId);
    return owned.isEmpty()
        ? plugin.getConfig().getBoolean("glowing", true)
        : owned.getFirst().isGlowing();
  }

  public int setSkinForSquad(Player owner, String skinTarget) {
    int count = 0;
    for (Bot bot : getBotsOf(owner.getUniqueId())) {
      bot.setSkinName(skinTarget);
      if (bot.getEntity() instanceof Mannequin mannequin) {
        applySkin(mannequin, owner, skinTarget);
      }
      count++;
    }
    return count;
  }

  public int renameBots(Player owner, String selector, String newName) {
    int count = 0;
    List<Bot> owned = getBotsOf(owner.getUniqueId());
    boolean all = selector == null || selector.equalsIgnoreCase("all");
    int idx = 1;
    for (Bot bot : owned) {
      if (all || bot.getName().equalsIgnoreCase(selector)) {
        String assigned = (all && owned.size() > 1) ? newName + "_" + idx : newName;
        bot.setName(assigned);
        bot.getEntity().customName(formatBotName(assigned));
        bot.getEntity().setCustomNameVisible(true);
        count++;
        idx++;
      }
    }
    return count;
  }

  public int removeBots(Player owner, String selector) {
    List<Bot> owned = getBotsOf(owner.getUniqueId());
    if (owned.isEmpty()) {
      return 0;
    }
    int removed = 0;
    if (selector == null || selector.isBlank() || selector.equalsIgnoreCase("all")) {
      for (Bot bot : owned) {
        despawn(bot);
        removed++;
      }
      return removed;
    }
    for (Bot bot : owned) {
      if (bot.getName().equalsIgnoreCase(selector)
          || bot.getId().toString().startsWith(selector)) {
        despawn(bot);
        removed++;
      }
    }
    return removed;
  }

  public int removeAllBots() {
    int count = 0;
    for (Bot bot : new ArrayList<>(botsByEntity.values())) {
      despawn(bot);
      count++;
    }
    botsByEntity.clear();
    return count;
  }

  public void removeBotsOf(UUID ownerId) {
    for (Bot bot : getBotsOf(ownerId)) {
      despawn(bot);
    }
  }

  private void despawn(Bot bot) {
    botsByEntity.remove(bot.getId());
    LivingEntity entity = bot.getEntity();
    if (entity != null && !entity.isDead()) {
      entity.remove();
    }
  }

  public List<Bot> getBotsOf(UUID ownerId) {
    List<Bot> list = new ArrayList<>();
    for (Bot bot : botsByEntity.values()) {
      if (bot.getOwner().equals(ownerId)) {
        list.add(bot);
      }
    }
    list.sort(Comparator.comparing(Bot::getName));
    return list;
  }

  public Bot getBot(UUID entityId) {
    return botsByEntity.get(entityId);
  }

  public int totalBotCount() {
    return botsByEntity.size();
  }

  public boolean isBot(Entity entity) {
    return entity != null && botsByEntity.containsKey(entity.getUniqueId());
  }

  public boolean isFriendly(Entity a, Entity b) {
    if (a == null || b == null) {
      return false;
    }
    if (plugin.getConfig().getBoolean("friendly-fire", false)) {
      return false;
    }
    Bot botA = botsByEntity.get(a.getUniqueId());
    Bot botB = botsByEntity.get(b.getUniqueId());
    if (botA != null && botB != null) {
      return botA.getOwner().equals(botB.getOwner());
    }
    if (botA != null && b instanceof Player player) {
      return botA.getOwner().equals(player.getUniqueId());
    }
    if (botB != null && a instanceof Player player) {
      return botB.getOwner().equals(player.getUniqueId());
    }
    return false;
  }

  public void setMode(Player owner, BotMode mode, Player chargeTarget) {
    for (Bot bot : getBotsOf(owner.getUniqueId())) {
      bot.setMode(mode);
      bot.setChargeTarget(chargeTarget == null ? null : chargeTarget.getUniqueId());
      if (mode == BotMode.PATROL) {
        bot.setPatrolAnchor(bot.getEntity().getLocation());
      }
      updateVisualTag(bot);
    }
  }

  public BotMode getPrimaryMode(UUID ownerId) {
    List<Bot> owned = getBotsOf(ownerId);
    return owned.isEmpty() ? BotMode.FOLLOW : owned.getFirst().getMode();
  }

  public FormationType getFormation(UUID ownerId) {
    return ownerFormations.getOrDefault(ownerId, FormationType.LINE);
  }

  public void setFormation(UUID ownerId, FormationType formation) {
    ownerFormations.put(ownerId, formation);
  }

  public int teleportBots(Player owner) {
    if (isBlockedWorld(owner.getWorld())) {
      return -1;
    }
    List<Bot> owned = getBotsOf(owner.getUniqueId());
    int count = 0;
    for (int i = 0; i < owned.size(); i++) {
      Bot bot = owned.get(i);
      Location target = computeFormationSlot(owner, getFormation(owner.getUniqueId()), i, owned.size());
      bot.getEntity().teleport(target);
      count++;
    }
    return count;
  }

  public int healBots(Player owner) {
    int count = 0;
    for (Bot bot : getBotsOf(owner.getUniqueId())) {
      LivingEntity entity = bot.getEntity();
      AttributeInstance attr = entity.getAttribute(Attribute.MAX_HEALTH);
      double maxHp = attr != null ? attr.getValue() : 20.0;
      entity.setHealth(maxHp);
      updateVisualTag(bot);
      entity.getWorld().spawnParticle(
          Particle.HEART, entity.getLocation().add(0, 1.8, 0), 3, 0.2, 0.2, 0.2, 0.0);
      count++;
    }
    return count;
  }

  public int syncGear(Player owner, String part) {
    List<Bot> owned = getBotsOf(owner.getUniqueId());
    PlayerInventory inv = owner.getInventory();
    int count = 0;
    for (Bot bot : owned) {
      EntityEquipment eq = bot.getEntity().getEquipment();
      if (eq == null) {
        continue;
      }
      switch (part.toLowerCase(Locale.ROOT)) {
        case "hand" -> eq.setItemInMainHand(cloneOrAir(inv.getItemInMainHand()));
        case "offhand" -> eq.setItemInOffHand(cloneOrAir(inv.getItemInOffHand()));
        case "armor" -> copyArmor(inv, eq);
        case "all" -> {
          eq.setItemInMainHand(cloneOrAir(inv.getItemInMainHand()));
          eq.setItemInOffHand(cloneOrAir(inv.getItemInOffHand()));
          copyArmor(inv, eq);
        }
        case "clear" -> eq.clear();
        default -> {
          return 0;
        }
      }
      count++;
    }
    return count;
  }

  private void copyArmor(PlayerInventory inv, EntityEquipment eq) {
    eq.setHelmet(cloneOrAir(inv.getHelmet()));
    eq.setChestplate(cloneOrAir(inv.getChestplate()));
    eq.setLeggings(cloneOrAir(inv.getLeggings()));
    eq.setBoots(cloneOrAir(inv.getBoots()));
  }

  private ItemStack cloneOrAir(ItemStack item) {
    return item == null ? new ItemStack(Material.AIR) : item.clone();
  }

  public void recordThreat(UUID ownerId, UUID attackerId) {
    long timeoutMs = plugin.getConfig().getLong("threat-timeout-seconds", 15L) * 1000L;
    ownerThreats.put(ownerId, new ThreatRecord(attackerId, System.currentTimeMillis() + timeoutMs));
  }

  public void recordAssistTarget(UUID ownerId, UUID targetId) {
    long timeoutMs = plugin.getConfig().getLong("threat-timeout-seconds", 15L) * 1000L;
    ownerAssistTargets.put(ownerId, new ThreatRecord(targetId, System.currentTimeMillis() + timeoutMs));
  }

  public void handleBotDeath(UUID entityId) {
    botsByEntity.remove(entityId);
  }

  private void tickAll() {
    tickCounter++;
    double speed = plugin.getConfig().getDouble("movement-speed", 0.38);
    double attackRange = plugin.getConfig().getDouble("attack-range", 2.8);
    double guardDist = plugin.getConfig().getDouble("guard-distance", 6.0);
    double patrolRadius = plugin.getConfig().getDouble("patrol-radius", 5.0);
    double teleportDist = plugin.getConfig().getDouble("teleport-distance", 28.0);
    long attackCooldown = plugin.getConfig().getLong("attack-cooldown-ticks", 10L);
    long regenDelayMs = plugin.getConfig().getLong("out-of-combat-regen-seconds", 8L) * 1000L;
    double regenAmount = plugin.getConfig().getDouble("regen-amount-per-tick", 0.5);
    double retreatThreshold = plugin.getConfig().getDouble("retreat-health-threshold", 6.0);

    Map<UUID, List<Bot>> grouped = new HashMap<>();
    for (Bot bot : new ArrayList<>(botsByEntity.values())) {
      LivingEntity entity = bot.getEntity();
      if (entity == null || entity.isDead() || !entity.isValid()) {
        botsByEntity.remove(bot.getId());
        continue;
      }
      grouped.computeIfAbsent(bot.getOwner(), ignored -> new ArrayList<>()).add(bot);
    }

    long now = System.currentTimeMillis();
    for (Map.Entry<UUID, List<Bot>> entry : grouped.entrySet()) {
      Player owner = Bukkit.getPlayer(entry.getKey());
      if (owner == null || !owner.isOnline()) {
        continue;
      }
      boolean ownerInBlockedWorld = isBlockedWorld(owner.getWorld());
      List<Bot> squad = entry.getValue();
      squad.sort(Comparator.comparing(Bot::getName));
      FormationType formation = getFormation(owner.getUniqueId());

      for (int i = 0; i < squad.size(); i++) {
        Bot bot = squad.get(i);
        LivingEntity entity = bot.getEntity();
        if (isBlockedWorld(entity.getWorld())) {
          despawn(bot);
          continue;
        }
        if (!entity.getWorld().equals(owner.getWorld())) {
          if (!ownerInBlockedWorld
              && bot.getMode() != BotMode.HOLD
              && bot.getMode() != BotMode.PATROL) {
            entity.teleport(computeFormationSlot(owner, formation, i, squad.size()));
          }
          continue;
        }

        AttributeInstance maxHpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
        if (entity.getHealth() < maxHp && (now - bot.getLastCombatMillis()) >= regenDelayMs) {
          entity.setHealth(Math.min(maxHp, entity.getHealth() + regenAmount));
        }

        BotMode effectiveMode =
            (bot.getMode() != BotMode.HOLD && entity.getHealth() <= retreatThreshold)
                ? BotMode.RETREAT
                : bot.getMode();

        LivingEntity target = resolveTarget(bot, owner, effectiveMode, guardDist);
        if (target != null && !target.isDead() && target.getWorld().equals(entity.getWorld())) {
          double dist = entity.getLocation().distance(target.getLocation());
          if (dist <= attackRange) {
            faceTowards(entity, target.getLocation());
            if ((tickCounter - bot.getLastAttackTick()) >= attackCooldown) {
              performAttack(bot, target);
              bot.setLastAttackTick(tickCounter);
            }
          } else {
            moveTowards(entity, target.getLocation(), speed * 1.15);
          }
        } else {
          switch (effectiveMode) {
            case FOLLOW, GUARD, ASSIST, CHARGE -> {
              Location slot = computeFormationSlot(owner, formation, i, squad.size());
              double dist = entity.getLocation().distance(slot);
              if (dist > teleportDist) {
                entity.teleport(slot);
              } else if (dist > 0.75) {
                moveTowards(entity, slot, speed);
              } else {
                faceTowards(
                    entity, owner.getLocation().add(owner.getLocation().getDirection().multiply(4)));
              }
            }
            case RETREAT -> {
              Vector behind = owner.getLocation().getDirection().setY(0).normalize().multiply(-3.2);
              Location safeSpot = owner.getLocation().clone().add(behind);
              if (entity.getLocation().distance(safeSpot) > 1.0) {
                moveTowards(entity, safeSpot, speed * 1.2);
              }
            }
            case PATROL -> {
              Location anchor = bot.getPatrolAnchor() != null ? bot.getPatrolAnchor() : owner.getLocation();
              double nextAngle = bot.getPatrolAngle() + 0.18;
              bot.setPatrolAngle(nextAngle);
              Location waypoint =
                  anchor.clone().add(
                      Math.cos(nextAngle) * patrolRadius, 0.0, Math.sin(nextAngle) * patrolRadius);
              moveTowards(entity, waypoint, speed * 0.75);
            }
            case HOLD -> {
              // Stay in place.
            }
          }
        }

        if (tickCounter % 3 == 0) {
          updateVisualTag(bot);
        }
      }
    }
  }

  private LivingEntity resolveTarget(Bot bot, Player owner, BotMode mode, double guardDist) {
    if (mode == BotMode.RETREAT || mode == BotMode.FOLLOW) {
      return null;
    }
    if (mode == BotMode.CHARGE) {
      if (bot.getChargeTarget() != null) {
        Entity e = Bukkit.getEntity(bot.getChargeTarget());
        if (e instanceof LivingEntity living && !living.isDead() && !isFriendly(bot.getEntity(), living)) {
          return living;
        }
      }
      return findNearestHostile(bot.getEntity(), 14.0);
    }
    if (mode == BotMode.ASSIST) {
      LivingEntity assisted = getActiveRecordTarget(ownerAssistTargets, owner.getUniqueId());
      if (assisted != null && !isFriendly(bot.getEntity(), assisted)) {
        return assisted;
      }
      return null;
    }
    if (mode == BotMode.GUARD || mode == BotMode.PATROL || mode == BotMode.HOLD) {
      LivingEntity threat = getActiveRecordTarget(ownerThreats, owner.getUniqueId());
      if (threat != null && !isFriendly(bot.getEntity(), threat)) {
        return threat;
      }
      double radius = mode == BotMode.HOLD ? 4.0 : guardDist;
      return findNearestHostile(bot.getEntity(), radius);
    }
    return null;
  }

  private LivingEntity getActiveRecordTarget(Map<UUID, ThreatRecord> map, UUID ownerId) {
    ThreatRecord record = map.get(ownerId);
    if (record == null) {
      return null;
    }
    if (System.currentTimeMillis() > record.expiresAtMillis()) {
      map.remove(ownerId);
      return null;
    }
    Entity entity = Bukkit.getEntity(record.targetId());
    if (entity instanceof LivingEntity living && !living.isDead()) {
      return living;
    }
    return null;
  }

  private LivingEntity findNearestHostile(LivingEntity origin, double radius) {
    LivingEntity best = null;
    double bestDistSq = radius * radius;
    for (Entity nearby : origin.getNearbyEntities(radius, radius, radius)) {
      if (!(nearby instanceof Monster monster) || monster.isDead()) {
        continue;
      }
      if (isFriendly(origin, monster)) {
        continue;
      }
      double distSq = origin.getLocation().distanceSquared(monster.getLocation());
      if (distSq < bestDistSq) {
        bestDistSq = distSq;
        best = monster;
      }
    }
    return best;
  }

  private void performAttack(Bot bot, LivingEntity target) {
    LivingEntity entity = bot.getEntity();
    double damage =
        weaponDamage(entity.getEquipment() != null ? entity.getEquipment().getItemInMainHand() : null);
    entity.swingMainHand();
    target.damage(damage, entity);
    Vector knock = target.getLocation().toVector().subtract(entity.getLocation().toVector()).setY(0.18);
    if (knock.lengthSquared() > 0.001) {
      target.setVelocity(target.getVelocity().add(knock.normalize().multiply(0.32)));
    }
    bot.markCombat();
  }

  private double weaponDamage(ItemStack weapon) {
    if (weapon == null || weapon.getType() == Material.AIR) {
      return 3.0;
    }
    return switch (weapon.getType()) {
      case NETHERITE_SWORD, NETHERITE_AXE -> 8.5;
      case DIAMOND_SWORD, DIAMOND_AXE -> 7.5;
      case IRON_SWORD, IRON_AXE -> 6.0;
      case STONE_SWORD, STONE_AXE -> 5.0;
      case GOLDEN_SWORD, WOODEN_SWORD -> 4.0;
      default -> 3.5;
    };
  }

  private void moveTowards(LivingEntity entity, Location target, double speed) {
    Vector delta = target.toVector().subtract(entity.getLocation().toVector());
    double horizLen = Math.hypot(delta.getX(), delta.getZ());
    if (horizLen < 0.05) {
      return;
    }
    double nx = (delta.getX() / horizLen) * speed;
    double nz = (delta.getZ() / horizLen) * speed;
    double ny = entity.getVelocity().getY();
    boolean blockedAhead =
        entity
            .getLocation()
            .clone()
            .add(delta.getX() / horizLen, 0.2, delta.getZ() / horizLen)
            .getBlock()
            .getType()
            .isSolid();
    if (blockedAhead || target.getY() > entity.getLocation().getY() + 0.5) {
      ny = Math.max(ny, 0.42);
    }
    entity.setVelocity(new Vector(nx, ny, nz));
    faceTowards(entity, target);
  }

  private void faceTowards(LivingEntity entity, Location target) {
    Vector dir = target.toVector().subtract(entity.getLocation().toVector());
    if (dir.lengthSquared() < 0.001) {
      return;
    }
    Location loc = entity.getLocation();
    loc.setDirection(dir);
    entity.setRotation(loc.getYaw(), Math.max(-45f, Math.min(45f, loc.getPitch())));
  }

  private Location computeFormationSlot(Player owner, FormationType formation, int index, int total) {
    double spacing = plugin.getConfig().getDouble("formation-spacing", 1.7);
    double followDist = plugin.getConfig().getDouble("follow-distance", 2.5);
    Location base = owner.getLocation();
    Vector forward = base.getDirection().setY(0);
    if (forward.lengthSquared() < 0.001) {
      forward = new Vector(0, 0, 1);
    }
    forward.normalize();
    Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();

    double sideOffset = 0.0;
    double backOffset = followDist;
    switch (formation) {
      case NONE -> {
        double angle = (2.0 * Math.PI * index) / Math.max(1, total);
        sideOffset = Math.cos(angle) * followDist;
        backOffset = Math.sin(angle) * followDist;
      }
      case LINE -> {
        double center = (total - 1) / 2.0;
        sideOffset = (index - center) * spacing;
        backOffset = followDist;
      }
      case COLUMN -> {
        sideOffset = 0.0;
        backOffset = followDist + (index * spacing);
      }
      case WEDGE -> {
        int rank = (index / 2) + 1;
        int sign = (index % 2 == 0) ? 1 : -1;
        sideOffset = sign * rank * spacing;
        backOffset = followDist + (rank * spacing * 0.85);
      }
      case CIRCLE -> {
        double angle = (2.0 * Math.PI * index) / Math.max(1, total);
        double radius = Math.max(followDist, spacing * total / (2.0 * Math.PI));
        return base.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
      }
      case PHALANX -> {
        int row = index / 4;
        int col = index % 4;
        sideOffset = (col - 1.5) * (spacing * 0.85);
        backOffset = -(followDist * 0.9) - (row * spacing * 0.9);
      }
      case SCATTER -> {
        double angle = (2.0 * Math.PI * index) / Math.max(1, total);
        double radius = followDist + spacing * 1.8;
        return base.clone().add(Math.cos(angle) * radius, 0.0, Math.sin(angle) * radius);
      }
    }
    return base.clone()
        .add(right.multiply(sideOffset))
        .subtract(forward.multiply(backOffset));
  }

  private void updateVisualTag(Bot bot) {
    if (!plugin.getConfig().getBoolean("show-health-tag", true)) {
      return;
    }
    if (bot.getEntity() instanceof Mannequin mannequin) {
      int hp = (int) Math.ceil(mannequin.getHealth());
      AttributeInstance maxAttr = mannequin.getAttribute(Attribute.MAX_HEALTH);
      int maxHp = maxAttr != null ? (int) Math.ceil(maxAttr.getValue()) : 20;
      Component desc =
          Component.text(bot.getMode().name(), NamedTextColor.GOLD)
              .append(Component.text(" | ", NamedTextColor.DARK_GRAY))
              .append(Component.text("HP " + hp + "/" + maxHp, NamedTextColor.RED));
      mannequin.setDescription(desc);
    }
  }

  private String pickRandomName() {
    List<String> names = plugin.getConfig().getStringList("random-names");
    if (names.isEmpty()) {
      return "FBot-" + (100 + random.nextInt(900));
    }
    return names.get(random.nextInt(names.size()));
  }

  private String pickRandomSkinPreset() {
    List<String> skins = plugin.getConfig().getStringList("skin-presets");
    if (skins.isEmpty()) {
      return "owner";
    }
    return skins.get(random.nextInt(skins.size()));
  }

  private double randomOffset() {
    return (random.nextDouble() * 2.0 - 1.0) * 1.5;
  }
}
