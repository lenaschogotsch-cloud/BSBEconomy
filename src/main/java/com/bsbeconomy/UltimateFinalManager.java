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
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

/** Final server-side security/event features. All rewards and permissions are checked on the server. */
public final class UltimateFinalManager {
    private UltimateFinalManager() {}
    private static final String K = "final:";
    private static final long MAX_MONEY = 1_000_000_000_000L;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private static UltimateData data(MinecraftServer s) { return UltimateManager.data(s); }
    private static void tell(ServerPlayer p, String text) { p.sendSystemMessage(Component.literal("§6[BSBEconomy] §f" + text)); }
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
                                .suggests((c,b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("player","mod","admin"), b))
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

            dispatcher.register(Commands.literal("bsbadmin")
                .then(Commands.literal("tp")
                    .requires(src -> src.getEntity() instanceof ServerPlayer p && (p.getUUID().equals(BSBEconomy.OWNER_UUID) || p.permissions().hasPermission(Permissions.COMMANDS_ADMIN)))
                    .then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> adminTeleport(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player"))))));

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
            if ("1".equals(data(server).get(K + "maintenance", "0")) && !canAdmin(server, handler.player.getUUID())) {
                handler.disconnect(Component.literal("BSBEconomy: Der Server befindet sich im Wartungsmodus. Bitte versuche es später erneut."));
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            MinecraftServer server = entity.level().getServer();
            if (server != null && entity.getUUID().toString().equals(data(server).get(K + "boss:entity"))) {
                rewardBoss(server, source.getEntity() instanceof ServerPlayer killer ? killer : null);
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(UltimateFinalManager::tick);
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> handleChestShop(player, world, hit));
    }


    private static int adminTeleport(ServerPlayer admin, ServerPlayer target) {
        if (admin == target) { tell(admin, "Du kannst dich nicht zu dir selbst teleportieren."); return 0; }
        admin.teleportTo((ServerLevel) target.level(), target.getX(), target.getY(), target.getZ(), java.util.Set.of(), target.getYRot(), target.getXRot(), true);
        admin.setGameMode(GameType.SPECTATOR);
        tell(admin, "Teleportiert zu " + target.getName().getString() + ". Zuschauermodus aktiviert.");
        return 1;
    }

    private static String shopKey(ServerLevel level, BlockPos pos) {
        return K + "chestshop:" + level.dimension().identifier() + ":" + pos.getX() + ":" + pos.getY() + ":" + pos.getZ();
    }
    private static int createChestShop(MinecraftServer s, ServerPlayer owner, BlockPos pos, long price) {
        if (!(owner.level() instanceof ServerLevel level) || !(level.getBlockEntity(pos) instanceof Container container)) {
            tell(owner,"An dieser Position steht keine Kiste oder kein Container."); return 0;
        }
        ItemStack sample=ItemStack.EMPTY;
        for(int i=0;i<container.getContainerSize();i++) if(!container.getItem(i).isEmpty()){sample=container.getItem(i);break;}
        if(sample.isEmpty()){tell(owner,"Lege zuerst das Verkaufsitem in die Kiste.");return 0;}
        String key=shopKey(level,pos); UltimateData d=data(s);
        d.put(key+":owner",owner.getUUID().toString());
        d.put(key+":item",BuiltInRegistries.ITEM.getKey(sample.getItem()).toString());
        d.put(key+":price",Long.toString(price));
        tell(owner,"Spieler-Kistenshop erstellt: "+sample.getHoverName().getString()+" für "+Money.format(price)+" pro Stack. Rechtsklick auf die Kiste verkauft einen Stack."); return 1;
    }
    private static int removeChestShop(MinecraftServer s, ServerPlayer owner, BlockPos pos) {
        if (!(owner.level() instanceof ServerLevel level)) return 0;
        String key=shopKey(level,pos); UltimateData d=data(s);
        if(!owner.getUUID().toString().equals(d.get(key+":owner")) && !canAdmin(s,owner.getUUID())) {tell(owner,"Nur der Besitzer oder ein Admin kann diesen Shop entfernen.");return 0;}
        d.remove(key+":owner");d.remove(key+":item");d.remove(key+":price");tell(owner,"Kistenshop entfernt.");return 1;
    }
    private static InteractionResult handleChestShop(Player player, Level world, BlockHitResult hit) {
        if (world.isClientSide() || !(player instanceof ServerPlayer buyer) || !(world instanceof ServerLevel level)) return InteractionResult.PASS;
        String key=shopKey(level,hit.getBlockPos()); UltimateData d=data(level.getServer());
        String ownerText=d.get(key+":owner"); if(ownerText==null) return InteractionResult.PASS;
        if(player.isShiftKeyDown()) return InteractionResult.PASS;
        if(!(level.getBlockEntity(hit.getBlockPos()) instanceof Container container)) {tell(buyer,"Der Shop-Container fehlt.");return InteractionResult.SUCCESS;}
        UUID owner; try{owner=UUID.fromString(ownerText);}catch(Exception ex){tell(buyer,"Shopdaten sind ungültig.");return InteractionResult.SUCCESS;}
        long price=parse(d.get(key+":price","0"));
        EconomyData eco=EconomyManager.data(level.getServer());
        if(price<=0 || eco.get(buyer.getUUID())<price){tell(buyer,"Nicht genug Guthaben für diesen Kistenshop.");return InteractionResult.SUCCESS;}
        String wanted=d.get(key+":item",""); int slot=-1;
        for(int i=0;i<container.getContainerSize();i++){
            ItemStack stack=container.getItem(i);
            if(!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(wanted)){slot=i;break;}
        }
        if(slot<0){tell(buyer,"Der Shop ist ausverkauft.");return InteractionResult.SUCCESS;}
        ItemStack stored=container.getItem(slot); ItemStack sold=container.removeItem(slot,stored.getCount()); container.setChanged();
        eco.set(buyer.getUUID(),eco.get(buyer.getUUID())-price); eco.set(owner,Math.min(MAX_MONEY,eco.get(owner)+price));
        if(!buyer.getInventory().add(sold.copy())) buyer.drop(sold.copy(),false,null);
        EconomyManager.sendBalance(level.getServer(),buyer);
        ServerPlayer online=level.getServer().getPlayerList().getPlayer(owner); if(online!=null) EconomyManager.sendBalance(level.getServer(),online);
        tell(buyer,"Gekauft: "+sold.getCount()+"x "+sold.getHoverName().getString()+" für "+Money.format(price)+".");
        return InteractionResult.SUCCESS;
    }

    private static int warn(MinecraftServer s, ServerPlayer actor, ServerPlayer target, String reason) {
        String key=K+"warnings:"+target.getUUID(); String old=data(s).get(key,"");
        String entry=LocalDateTime.now()+" | "+actor.getName().getString()+" | "+reason;
        data(s).put(key,old.isEmpty()?entry:old+"\n"+entry);
        tell(actor,"Verwarnung für "+target.getName().getString()+" gespeichert."); tell(target,"Du hast eine Verwarnung erhalten: "+reason); return 1;
    }
    private static int kick(ServerPlayer actor, ServerPlayer target, String reason) {
        target.connection.disconnect(Component.literal("BSBEconomy-Moderation: "+reason));
        tell(actor,target.getName().getString()+" wurde gekickt."); return 1;
    }
    private static int setBalance(MinecraftServer s, ServerPlayer actor, ServerPlayer target, long amount) {
        EconomyData eco=EconomyManager.data(s); UltimateExpansionManager.recordBalance(s,target.getUUID(),"Admin-Korrektur durch "+actor.getName().getString());
        eco.set(target.getUUID(),amount); EconomyManager.sendBalance(s,target); tell(actor,"Kontostand von "+target.getName().getString()+" auf "+Money.format(amount)+" gesetzt."); return 1;
    }

    private static int setRole(MinecraftServer s, ServerPlayer actor, ServerPlayer target, String requested) {
        String r = requested.toLowerCase();
        if (!List.of("player", "mod", "admin").contains(r)) { tell(actor,"Rollen: player, mod, admin."); return 0; }
        if (target.getUUID().equals(BSBEconomy.OWNER_UUID)) { tell(actor,"Der Owner-Rang kann nicht geändert werden."); return 0; }
        data(s).put(K + "role:" + target.getUUID(), r);
        tell(actor,"Rolle von " + target.getName().getString() + " auf " + r + " gesetzt.");
        tell(target,"Deine BSBEconomy-Rolle ist jetzt: " + r + "."); return 1;
    }
    private static int showRole(MinecraftServer s, ServerPlayer actor, ServerPlayer target) {
        tell(actor,target.getName().getString() + " hat die Rolle: " + role(s,target.getUUID())); return 1;
    }
    private static int maintenance(MinecraftServer s, ServerPlayer actor, boolean enabled) {
        if (!canAdmin(s, actor.getUUID())) { tell(actor,"Dafür brauchst du Admin-Rechte."); return 0; }
        data(s).put(K + "maintenance", enabled ? "1" : "0");
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (enabled && !canAdmin(s,p.getUUID())) p.connection.disconnect(Component.literal("BSBEconomy: Wartungsmodus wurde aktiviert."));
            else tell(p, enabled ? "Wartungsmodus aktiviert." : "Wartungsmodus beendet.");
        }
        return 1;
    }
    private static int maintenanceStatus(MinecraftServer s, ServerPlayer p) {
        tell(p,"Wartungsmodus: " + ("1".equals(data(s).get(K+"maintenance","0")) ? "AKTIV" : "aus")); return 1;
    }

    /** Creates a ZIP snapshot of the mod's SavedData files in the world's backups folder. */
    private static int backup(MinecraftServer s, ServerPlayer actor) {
        if (!canAdmin(s, actor.getUUID())) { tell(actor,"Dafür brauchst du Admin-Rechte."); return 0; }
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
            if (copied == 0) { Files.deleteIfExists(target); tell(actor,"Keine BSBEconomy-Speicherdateien gefunden. Bitte nach einem Speichervorgang erneut versuchen."); return 0; }
            tell(actor,"Backup erstellt: world/backups/bsbeconomy/BSBEconomy-" + stamp + ".zip (" + copied + " Dateien).");
            BSBEconomy.LOGGER.info("BSBEconomy backup created at {}", target.toAbsolutePath());
            return 1;
        } catch (IOException ex) {
            BSBEconomy.LOGGER.error("BSBEconomy backup failed", ex);
            tell(actor,"Backup fehlgeschlagen. Details stehen im Server-Log."); return 0;
        }
    }

    private static int spawnBoss(MinecraftServer s, ServerPlayer admin, long reward) {
        ServerLevel level = (ServerLevel) admin.level();
        BlockPos pos = admin.blockPosition().offset(3,0,3);
        var boss = EntityTypes.WARDEN.spawn(level, pos, EntitySpawnReason.EVENT);
        if (boss == null) { tell(admin,"Boss konnte nicht gespawnt werden."); return 0; }
        boss.setCustomName(Component.literal("§6BSBEconomy Event-Boss"));
        boss.setCustomNameVisible(true);
        data(s).put(K+"boss:entity",boss.getUUID().toString());
        data(s).put(K+"boss:reward",Long.toString(reward));
        data(s).put(K+"boss:dimension",level.dimension().identifier().toString());
        for (ServerPlayer p : s.getPlayerList().getPlayers()) tell(p,"Event-Boss ist erschienen! Besiege ihn. Belohnung: " + Money.format(reward));
        return 1;
    }

    private static void rewardBoss(MinecraftServer s, ServerPlayer killer) {
        UltimateData d=data(s); String tracked=d.get(K+"boss:entity");
        if (tracked==null) return;
        long reward=parse(d.get(K+"boss:reward","0"));
        if (killer != null) {
            EconomyData eco=EconomyManager.data(s); eco.set(killer.getUUID(),Math.min(MAX_MONEY,eco.get(killer.getUUID())+reward));
            EconomyManager.sendBalance(s,killer); tell(killer,"Event-Boss besiegt! Belohnung: +"+Money.format(reward));
        }
        for (ServerPlayer p:s.getPlayerList().getPlayers()) if (p != killer) tell(p,"Der Event-Boss wurde besiegt" + (killer == null ? "." : " von " + killer.getName().getString() + "."));
        d.remove(K+"boss:entity"); d.remove(K+"boss:reward");
    }

    private static int startTournament(MinecraftServer s, ServerPlayer admin, long minutes, long prize) {
        UltimateData d=data(s);
        d.put(K+"tournament:ends",Long.toString(s.overworld().getGameTime()+minutes*1200L));
        d.put(K+"tournament:prize",Long.toString(prize));
        d.put(K+"tournament:active","1");
        for (ServerPlayer p : s.getPlayerList().getPlayers()) tell(p,"Turnier gestartet! Dauer: " + minutes + " Minuten. Preisgeld: " + Money.format(prize) + ". /bsevent tournament join");
        tell(admin,"Turnier-Timer gestartet."); return 1;
    }

    private static void tick(MinecraftServer s) {
        UltimateData d=data(s);
        // Schatzsuche: Die erste Person, die den vom Admin gesetzten Fundort erreicht, gewinnt.
        String treasureDim=d.get("ux:treasure:dimension");
        if (treasureDim!=null) {
            double tx=parseDouble(d.get("ux:treasure:x","0")), ty=parseDouble(d.get("ux:treasure:y","0")), tz=parseDouble(d.get("ux:treasure:z","0"));
            for (ServerPlayer player:s.getPlayerList().getPlayers()) {
                if (player.level().dimension().identifier().toString().equals(treasureDim) && player.distanceToSqr(tx,ty,tz)<=9.0) {
                    long reward=1000; EconomyData eco=EconomyManager.data(s);
                    eco.set(player.getUUID(),Math.min(MAX_MONEY,eco.get(player.getUUID())+reward));
                    EconomyManager.sendBalance(s,player); tell(player,"Schatz gefunden! Belohnung: +"+Money.format(reward));
                    for (ServerPlayer online:s.getPlayerList().getPlayers()) if (online!=player) tell(online,player.getName().getString()+" hat den Schatz gefunden!");
                    d.remove("ux:treasure:dimension"); d.remove("ux:treasure:x"); d.remove("ux:treasure:y"); d.remove("ux:treasure:z");
                    d.remove("ux:treasure:code"); d.remove("ux:treasure:hint"); break;
                }
            }
        }
        if ("1".equals(d.get(K+"tournament:active","0")) && s.overworld().getGameTime()>=parse(d.get(K+"tournament:ends","0"))) finishTournament(s);
    }
    private static void finishTournament(MinecraftServer s) {
        UltimateData d=data(s); long prize=parse(d.get(K+"tournament:prize","0"));
        List<Map.Entry<String,String>> ranking=d.entries().entrySet().stream()
            .filter(e->e.getKey().startsWith("ux:tournament:score:"))
            .sorted(Comparator.comparingLong((Map.Entry<String,String> e)->parse(e.getValue())).reversed()).limit(3).toList();
        int[] shares={60,30,10}; int paid=0;
        for(int i=0;i<ranking.size();i++) {
            try {
                UUID id=UUID.fromString(ranking.get(i).getKey().substring("ux:tournament:score:".length()));
                long amount=prize*shares[i]/100; EconomyData eco=EconomyManager.data(s);
                eco.set(id,Math.min(MAX_MONEY,eco.get(id)+amount));
                ServerPlayer online=s.getPlayerList().getPlayer(id);
                if(online!=null){EconomyManager.sendBalance(s,online);tell(online,"Turnier beendet! Platz "+(i+1)+": +"+Money.format(amount));}
                paid++;
            } catch(Exception ignored) {}
        }
        d.put(K+"tournament:active","0");
        for(ServerPlayer p:s.getPlayerList().getPlayers()) tell(p,"Turnier beendet. Preisgelder wurden an "+paid+" Plätze ausgezahlt.");
    }
    private static long parse(String s) { try{return Long.parseLong(s);}catch(Exception e){return 0;} }
    private static double parseDouble(String s) { try{return Double.parseDouble(s);}catch(Exception e){return 0;} }
}
