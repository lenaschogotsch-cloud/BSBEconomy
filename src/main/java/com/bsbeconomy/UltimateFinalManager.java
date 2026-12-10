package com.bsbeconomy;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;

/** Final server-side security/event features. All rewards and permissions are checked on the server. */
public final class UltimateFinalManager {
    private UltimateFinalManager() {}
    private static final String K = "final:";
    private static final long MAX_MONEY = 1_000_000_000_000L;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private static UltimateData data(MinecraftServer s) { return UltimateManager.data(s); }

    private static void tell(ServerPlayer p, String key, Object... args) {
        p.sendSystemMessage(Component.translatable("bsbeconomy.chat.prefix", Component.translatable(key, args)));
    }

    private static boolean isStaff(MinecraftServer s, UUID id) {
        if (id.equals(BSBEconomy.OWNER_UUID)) return true;
        ServerPlayer online = s.getPlayerList().getPlayer(id);
        return online != null && online.permissions().hasPermission(Permissions.COMMANDS_ADMIN);
    }

    private static String role(MinecraftServer s, UUID id) {
        if (id.equals(BSBEconomy.OWNER_UUID)) return "owner";
        String stored = data(s).get(K + "role:" + id, "");
        if (!stored.isBlank()) return stored;
        return isStaff(s, id) ? "admin" : "player";
    }

    private static boolean canModerate(MinecraftServer s, UUID id) {
        String r = role(s, id); return r.equals("owner") || r.equals("admin") || r.equals("mod");
    }

    private static boolean canAdmin(MinecraftServer s, UUID id) {
        String r = role(s, id); return r.equals("owner") || r.equals("admin");
    }

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            dispatcher.register(Commands.literal("bsbsecurity")
                .then(Commands.literal("role")
                    .then(Commands.literal("set").requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                        .then(Commands.argument("player", EntityArgument.player())
                            .then(Commands.argument("role", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("player", "mod", "admin"), b))
                                .executes(c -> setRole(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player"), StringArgumentType.getString(c,"role"))))))
                    .then(Commands.literal("show").then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> showRole(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player"))))))
                .then(Commands.literal("maintenance")
                    .then(Commands.literal("on").requires(src -> src.getEntity() instanceof ServerPlayer p && canAdmin(src.getServer(), p.getUUID())).executes(c -> maintenance(c.getSource().getServer(), c.getSource().getPlayerOrException(), true)))
                    .then(Commands.literal("off").requires(src -> src.getEntity() instanceof ServerPlayer p && canAdmin(src.getServer(), p.getUUID())).executes(c -> maintenance(c.getSource().getServer(), c.getSource().getPlayerOrException(), false)))
                    .then(Commands.literal("status").executes(c -> maintenanceStatus(c.getSource().getServer(), c.getSource().getPlayerOrException()))))
                .then(Commands.literal("backup").requires(src -> src.getEntity() instanceof ServerPlayer p && canAdmin(src.getServer(), p.getUUID())).executes(c -> backup(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                .then(Commands.literal("warn").requires(src -> src.getEntity() instanceof ServerPlayer p && canModerate(src.getServer(), p.getUUID()))
                    .then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("reason", StringArgumentType.greedyString())
                        .executes(c -> warn(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player"), StringArgumentType.getString(c,"reason"))))))
                .then(Commands.literal("kick").requires(src -> src.getEntity() instanceof ServerPlayer p && canModerate(src.getServer(), p.getUUID()))
                    .then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("reason", StringArgumentType.greedyString())
                        .executes(c -> kick(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player"), StringArgumentType.getString(c,"reason"))))))
                .then(Commands.literal("balance").requires(src -> src.getEntity() instanceof ServerPlayer p && canAdmin(src.getServer(), p.getUUID()))
                    .then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("amount", LongArgumentType.longArg(0,MAX_MONEY))
                        .executes(c -> setBalance(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player"), LongArgumentType.getLong(c,"amount")))))));

            dispatcher.register(Commands.literal("playershop")
                .then(Commands.literal("create").then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .then(Commands.argument("price", LongArgumentType.longArg(1,MAX_MONEY))
                        .executes(c -> createChestShop(c.getSource().getServer(), c.getSource().getPlayerOrException(), BlockPosArgument.getLoadedBlockPos(c,"pos"), LongArgumentType.getLong(c,"price"))))))
                .then(Commands.literal("remove").then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .executes(c -> removeChestShop(c.getSource().getServer(), c.getSource().getPlayerOrException(), BlockPosArgument.getLoadedBlockPos(c,"pos"))))));

            dispatcher.register(Commands.literal("bsevent")
                .then(Commands.literal("boss")
                    .then(Commands.literal("spawn").requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                        .then(Commands.argument("reward", LongArgumentType.longArg(1, MAX_MONEY))
                            .executes(c -> spawnBoss(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c,"reward"))))))
                .then(Commands.literal("tournament")
                    .then(Commands.literal("start").requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                        .then(Commands.argument("minutes", LongArgumentType.longArg(1, 10080))
                            .then(Commands.argument("prize", LongArgumentType.longArg(1, MAX_MONEY))
                                .executes(c -> startTournament(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c,"minutes"), LongArgumentType.getLong(c,"prize"))))))));
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if ("1".equals(data(server).get(K + "maintenance", "0")) && !canAdmin(server, handler.getPlayer().getUUID())) {
                handler.disconnect(Component.translatable("bsbeconomy.msg.security.maintenance_join_kick"));
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            MinecraftServer server = entity.level().getServer();
            if (server != null && entity.getUUID().toString().equals(data(server).get(K + "boss:entity"))) {
                rewardBoss(server, source.getEntity() instanceof ServerPlayer killer ? Optional.of(killer) : Optional.empty());
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(UltimateFinalManager::tick);
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> handleChestShop(player, world, hit));
    }

    private static String shopKey(ServerLevel level, BlockPos pos) {
        return K + "chestshop:" + level.dimension().identifier() + ":" + pos.getX() + ":" + pos.getY() + ":" + pos.getZ();
    }

    private static int createChestShop(MinecraftServer s, ServerPlayer owner, BlockPos pos, long price) {
        if (!(owner.level() instanceof ServerLevel level) || !(level.getBlockEntity(pos) instanceof Container container)) {
            tell(owner, "bsbeconomy.msg.chestshop.no_container"); return 0;
        }
        ItemStack sample = ItemStack.EMPTY;
        for (int i = 0; i < container.getContainerSize(); i++) if (!container.getItem(i).isEmpty()) { sample = container.getItem(i); break; }
        if (sample.isEmpty()) { tell(owner, "bsbeconomy.msg.chestshop.empty"); return 0; }
        String key = shopKey(level, pos); UltimateData d = data(s);
        d.put(key + ":owner", owner.getUUID().toString());
        d.put(key + ":item", BuiltInRegistries.ITEM.getKey(sample.getItem()).toString());
        d.put(key + ":price", Long.toString(price));
        tell(owner, "bsbeconomy.msg.chestshop.created", sample.getHoverName(), Money.format(price)); return 1;
    }

    private static int removeChestShop(MinecraftServer s, ServerPlayer owner, BlockPos pos) {
        if (!(owner.level() instanceof ServerLevel level)) return 0;
        String key = shopKey(level, pos); UltimateData d = data(s);
        if (!owner.getUUID().toString().equals(d.get(key + ":owner")) && !canAdmin(s, owner.getUUID())) {
            tell(owner, "bsbeconomy.msg.chestshop.no_perm"); return 0;
        }
        d.remove(key + ":owner"); d.remove(key + ":item"); d.remove(key + ":price");
        tell(owner, "bsbeconomy.msg.chestshop.removed"); return 1;
    }

    private static InteractionResult handleChestShop(Player player, Level world, BlockHitResult hit) {
        if (world.isClientSide() || !(player instanceof ServerPlayer buyer) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
        String key = shopKey(level, hit.getBlockPos()); UltimateData d = data(level.getServer());
        String ownerText = d.get(key + ":owner"); if (ownerText == null) return InteractionResult.PASS;
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (!(level.getBlockEntity(hit.getBlockPos()) instanceof Container container)) { tell(buyer, "bsbeconomy.msg.chestshop.missing_container"); return InteractionResult.SUCCESS; }
        UUID owner; try { owner = UUID.fromString(ownerText); } catch (Exception ex) { tell(buyer, "bsbeconomy.msg.chestshop.invalid"); return InteractionResult.SUCCESS; }
        long price = parse(d.get(key + ":price", "0"));
        EconomyData eco = EconomyManager.data(level.getServer());
        if (price <= 0 || eco.get(buyer.getUUID()) < price) { tell(buyer, "bsbeconomy.msg.chestshop.not_enough"); return InteractionResult.SUCCESS; }
        String wanted = d.get(key + ":item", ""); int slot = -1;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(wanted)) { slot = i; break; }
        }
        if (slot < 0) { tell(buyer, "bsbeconomy.msg.chestshop.sold_out"); return InteractionResult.SUCCESS; }
        ItemStack stored = container.getItem(slot); ItemStack sold = container.removeItem(slot, stored.getCount()); container.setChanged();
        eco.set(buyer.getUUID(), eco.get(buyer.getUUID()) - price); eco.set(owner, Math.min(MAX_MONEY, eco.get(owner) + price));
        if (!buyer.getInventory().add(sold.copy())) buyer.drop(sold.copy(), false, Prediction.SERVER_ONLY);
        EconomyManager.sendBalance(level.getServer(), buyer);
        ServerPlayer online = level.getServer().getPlayerList().getPlayer(owner); if (online != null) EconomyManager.sendBalance(level.getServer(), online);
        tell(buyer, "bsbeconomy.msg.chestshop.bought", sold.getCount(), sold.getHoverName(), Money.format(price));
        return InteractionResult.SUCCESS;
    }

    private static int warn(MinecraftServer s, ServerPlayer actor, ServerPlayer target, String reason) {
        String key = K + "warnings:" + target.getUUID(); String old = data(s).get(key, "");
        String entry = LocalDateTime.now() + " | " + actor.getName().getString() + " | " + reason;
        data(s).put(key, old.isEmpty() ? entry : old + "\n" + entry);
        tell(actor, "bsbeconomy.msg.admin.warn_saved", target.getName().getString());
        tell(target, "bsbeconomy.msg.admin.warn_received", reason); return 1;
    }

    private static int kick(ServerPlayer actor, ServerPlayer target, String reason) {
        target.connection.disconnect(Component.translatable("bsbeconomy.msg.security.kick", reason));
        tell(actor, "bsbeconomy.msg.security.kicked", target.getName().getString()); return 1;
    }

    private static int setBalance(MinecraftServer s, ServerPlayer actor, ServerPlayer target, long amount) {
        EconomyData eco = EconomyManager.data(s);
        UltimateExpansionManager.recordBalance(s, target.getUUID(), "Admin set by " + actor.getName().getString());
        eco.set(target.getUUID(), amount); EconomyManager.sendBalance(s, target);
        tell(actor, "bsbeconomy.msg.admin.balance_set", target.getName().getString(), Money.format(amount)); return 1;
    }

    private static int setRole(MinecraftServer s, ServerPlayer actor, ServerPlayer target, String requested) {
        String r = requested.toLowerCase(Locale.ROOT);
        if (!List.of("player", "mod", "admin").contains(r)) { tell(actor, "bsbeconomy.msg.security.roles"); return 0; }
        if (target.getUUID().equals(BSBEconomy.OWNER_UUID)) { tell(actor, "bsbeconomy.msg.security.owner_locked"); return 0; }
        data(s).put(K + "role:" + target.getUUID(), r);
        tell(actor, "bsbeconomy.msg.security.role_set", target.getName().getString(), r);
        tell(target, "bsbeconomy.msg.security.role_yours", r); return 1;
    }

    private static int showRole(MinecraftServer s, ServerPlayer actor, ServerPlayer target) {
        tell(actor, "bsbeconomy.msg.security.role_show", target.getName().getString(), role(s, target.getUUID())); return 1;
    }

    private static int maintenance(MinecraftServer s, ServerPlayer actor, boolean enabled) {
        if (!canAdmin(s, actor.getUUID())) { tell(actor, "bsbeconomy.msg.security.no_admin"); return 0; }
        data(s).put(K + "maintenance", enabled ? "1" : "0");
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (enabled && !canAdmin(s, p.getUUID())) p.connection.disconnect(Component.translatable("bsbeconomy.msg.security.maintenance_kick"));
            else tell(p, enabled ? "bsbeconomy.msg.security.maint_on" : "bsbeconomy.msg.security.maint_off");
        }
        return 1;
    }

    private static int maintenanceStatus(MinecraftServer s, ServerPlayer p) {
        boolean on = "1".equals(data(s).get(K + "maintenance", "0"));
        tell(p, on ? "bsbeconomy.msg.security.maint_status_on" : "bsbeconomy.msg.security.maint_status_off"); return 1;
    }

    /** Creates a ZIP snapshot of the mod's SavedData files in the world's backups folder. */
    private static int backup(MinecraftServer s, ServerPlayer actor) {
        if (!canAdmin(s, actor.getUUID())) { tell(actor, "bsbeconomy.msg.security.no_admin"); return 0; }
        Path world = s.getWorldPath(LevelResource.ROOT);
        Path dataDir = world.resolve("data");
        Path backupDir = world.resolve("backups").resolve("bsbeconomy");
        String stamp = LocalDateTime.now().format(STAMP);
        Path target = backupDir.resolve("BSBEconomy-" + stamp + ".zip");
        try {
            Files.createDirectories(backupDir);
            int copied = 0;
            try (OutputStream file = Files.newOutputStream(target); ZipOutputStream zip = new ZipOutputStream(file)) {
                if (Files.isDirectory(dataDir)) {
                    try (var stream = Files.list(dataDir)) {
                        for (Path source : stream.filter(Files::isRegularFile)
                                .filter(p -> p.getFileName().toString().startsWith("bsbeconomy"))
                                .toList()) {
                            zip.putNextEntry(new ZipEntry(source.getFileName().toString()));
                            Files.copy(source, zip); zip.closeEntry(); copied++;
                        }
                    }
                }
            }
            if (copied == 0) { Files.deleteIfExists(target); tell(actor, "bsbeconomy.msg.security.backup_none"); return 0; }
            tell(actor, "bsbeconomy.msg.security.backup_done", stamp, copied);
            BSBEconomy.LOGGER.info("BSBEconomy backup created at {}", target.toAbsolutePath());
            return 1;
        } catch (IOException ex) {
            BSBEconomy.LOGGER.error("BSBEconomy backup failed", ex);
            tell(actor, "bsbeconomy.msg.security.backup_failed"); return 0;
        }
    }

    private static int spawnBoss(MinecraftServer s, ServerPlayer admin, long reward) {
        ServerLevel level = (ServerLevel) admin.level();
        BlockPos pos = admin.blockPosition().offset(3, 0, 3);
        var boss = EntityTypes.WARDEN.spawn(level, pos, EntitySpawnReason.EVENT);
        if (boss == null) { tell(admin, "bsbeconomy.msg.event.boss_spawn_fail"); return 0; }
        boss.setCustomName(Component.translatable("bsbeconomy.boss.name").withStyle(ChatFormatting.GOLD));
        boss.setCustomNameVisible(true);
        data(s).put(K + "boss:entity", boss.getUUID().toString());
        data(s).put(K + "boss:reward", Long.toString(reward));
        data(s).put(K + "boss:dimension", level.dimension().identifier().toString());
        for (ServerPlayer p : s.getPlayerList().getPlayers()) tell(p, "bsbeconomy.msg.event.boss_spawned", Money.format(reward));
        return 1;
    }

    private static void rewardBoss(MinecraftServer s, Optional<ServerPlayer> maybeKiller) {
        UltimateData d = data(s); String tracked = d.get(K + "boss:entity");
        if (tracked == null) return;
        long reward = parse(d.get(K + "boss:reward", "0"));
        ServerPlayer killer = maybeKiller.orElse(null);
        if (killer != null) {
            EconomyData eco = EconomyManager.data(s); eco.set(killer.getUUID(), Math.min(MAX_MONEY, eco.get(killer.getUUID()) + reward));
            EconomyManager.sendBalance(s, killer); tell(killer, "bsbeconomy.msg.event.boss_slain_killer", Money.format(reward));
        }
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p != killer) {
                if (killer == null) tell(p, "bsbeconomy.msg.event.boss_slain");
                else tell(p, "bsbeconomy.msg.event.boss_slain_by", killer.getName().getString());
            }
        }
        d.remove(K + "boss:entity"); d.remove(K + "boss:reward");
    }

    private static int startTournament(MinecraftServer s, ServerPlayer admin, long minutes, long prize) {
        UltimateData d = data(s);
        d.put(K + "tournament:ends", Long.toString(s.overworld().getGameTime() + minutes * 1200L));
        d.put(K + "tournament:prize", Long.toString(prize));
        d.put(K + "tournament:active", "1");
        for (ServerPlayer p : s.getPlayerList().getPlayers()) tell(p, "bsbeconomy.msg.event.tournament_started", minutes, Money.format(prize));
        tell(admin, "bsbeconomy.msg.event.tournament_timer"); return 1;
    }

    private static void tick(MinecraftServer s) {
        UltimateData d = data(s);
        String treasureDim = d.get("ux:treasure:dimension");
        if (treasureDim != null) {
            double tx = parseDouble(d.get("ux:treasure:x", "0")), ty = parseDouble(d.get("ux:treasure:y", "0")), tz = parseDouble(d.get("ux:treasure:z", "0"));
            for (ServerPlayer player : s.getPlayerList().getPlayers()) {
                if (player.level().dimension().identifier().toString().equals(treasureDim) && player.distanceToSqr(tx, ty, tz) <= 9.0) {
                    long reward = 1000; EconomyData eco = EconomyManager.data(s);
                    eco.set(player.getUUID(), Math.min(MAX_MONEY, eco.get(player.getUUID()) + reward));
                    EconomyManager.sendBalance(s, player); tell(player, "bsbeconomy.msg.event.treasure_found", Money.format(reward));
                    for (ServerPlayer online : s.getPlayerList().getPlayers()) if (online != player) tell(online, "bsbeconomy.msg.event.treasure_found_other", player.getName().getString());
                    d.remove("ux:treasure:dimension"); d.remove("ux:treasure:x"); d.remove("ux:treasure:y"); d.remove("ux:treasure:z");
                    d.remove("ux:treasure:code"); d.remove("ux:treasure:hint"); break;
                }
            }
        }
        if ("1".equals(d.get(K + "tournament:active", "0")) && s.overworld().getGameTime() >= parse(d.get(K + "tournament:ends", "0"))) finishTournament(s);
    }

    private static void finishTournament(MinecraftServer s) {
        UltimateData d = data(s); long prize = parse(d.get(K + "tournament:prize", "0"));
        List<Map.Entry<String, String>> ranking = d.entries().entrySet().stream()
                .filter(e -> e.getKey().startsWith("ux:tournament:score:"))
                .sorted(Comparator.comparingLong((Map.Entry<String, String> e) -> parse(e.getValue())).reversed()).limit(3).toList();
        int[] shares = {60, 30, 10}; int paid = 0;
        for (int i = 0; i < ranking.size(); i++) {
            try {
                UUID id = UUID.fromString(ranking.get(i).getKey().substring("ux:tournament:score:".length()));
                long amount = prize * shares[i] / 100; EconomyData eco = EconomyManager.data(s);
                eco.set(id, Math.min(MAX_MONEY, eco.get(id) + amount));
                ServerPlayer online = s.getPlayerList().getPlayer(id);
                if (online != null) { EconomyManager.sendBalance(s, online); tell(online, "bsbeconomy.msg.event.tournament_place", i + 1, Money.format(amount)); }
                paid++;
            } catch (Exception ignored) {}
        }
        d.put(K + "tournament:active", "0");
        for (ServerPlayer p : s.getPlayerList().getPlayers()) tell(p, "bsbeconomy.msg.event.tournament_finished", paid);
    }

    private static long parse(String s) { try { return Long.parseLong(s); } catch (Exception e) { return 0; } }
    private static double parseDouble(String s) { try { return Double.parseDouble(s); } catch (Exception e) { return 0; } }
}
