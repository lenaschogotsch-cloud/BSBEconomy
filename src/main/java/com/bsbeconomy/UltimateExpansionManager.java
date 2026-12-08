package com.bsbeconomy;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Weitere Ultimate-Systeme: Marktplatz, Sparziele, Kursmarkt, Dauerauftraege,
 * Admin-Protokoll/Rollback und serverseitige Events. Alle Geldaktionen bleiben serverautoritativ. */
public final class UltimateExpansionManager {
    private UltimateExpansionManager() {}
    private static final long MAX_AMOUNT = 1_000_000_000_000L;
    private static final String P = "ux:";

    private static UltimateData data(MinecraftServer s) { return UltimateManager.data(s); }
    private static void msg(ServerPlayer p, String text) { p.sendSystemMessage(Component.literal("§6[BSBEconomy] §f" + text)); }
    private static String id(UUID u) { return u.toString(); }
    private static long number(String s, long fallback) { try { return Long.parseLong(s); } catch (Exception e) { return fallback; } }
    private static String clean(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", ""); }

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("market")
                .then(Commands.literal("sell").then(Commands.argument("price", LongArgumentType.longArg(1, MAX_AMOUNT)).executes(c -> marketSell(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c,"price")))))
                .then(Commands.literal("list").executes(c -> marketList(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                .then(Commands.literal("buy").then(Commands.argument("id", LongArgumentType.longArg(1)).executes(c -> marketBuy(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c,"id")))))
                .then(Commands.literal("cancel").then(Commands.argument("id", LongArgumentType.longArg(1)).executes(c -> marketCancel(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c,"id"))))));

            dispatcher.register(Commands.literal("savings")
                .then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.word()).then(Commands.argument("target", LongArgumentType.longArg(1,MAX_AMOUNT)).executes(c -> savingsCreate(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c,"name"), LongArgumentType.getLong(c,"target"))))))
                .then(Commands.literal("deposit").then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> savingsMove(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c,"amount"), true))))
                .then(Commands.literal("withdraw").then(Commands.argument("amount", LongArgumentType.longArg(1)).executes(c -> savingsMove(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c,"amount"), false))))
                .then(Commands.literal("list").executes(c -> savingsList(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            dispatcher.register(Commands.literal("stock")
                .then(Commands.literal("list").executes(c -> stockList(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                .then(Commands.literal("buy").then(Commands.argument("symbol", StringArgumentType.word()).then(Commands.argument("units", LongArgumentType.longArg(1,100000)).executes(c -> stockTrade(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c,"symbol"), LongArgumentType.getLong(c,"units"), true)))))
                .then(Commands.literal("sell").then(Commands.argument("symbol", StringArgumentType.word()).then(Commands.argument("units", LongArgumentType.longArg(1,100000)).executes(c -> stockTrade(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c,"symbol"), LongArgumentType.getLong(c,"units"), false))))));

            dispatcher.register(Commands.literal("recurring")
                .then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("amount", LongArgumentType.longArg(1,MAX_AMOUNT)).then(Commands.argument("minutes", LongArgumentType.longArg(30,10080)).executes(c -> recurringSet(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player"), LongArgumentType.getLong(c,"amount"), LongArgumentType.getLong(c,"minutes")))))))
                .then(Commands.literal("stop").executes(c -> recurringStop(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                .then(Commands.literal("info").executes(c -> recurringInfo(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            dispatcher.register(Commands.literal("bsbadmin").requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                .then(Commands.literal("warn").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("reason", StringArgumentType.greedyString()).executes(c -> adminWarn(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player"), StringArgumentType.getString(c,"reason"))))))
                .then(Commands.literal("rollback").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("balance", LongArgumentType.longArg(0,MAX_AMOUNT)).executes(c -> adminRollback(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player"), LongArgumentType.getLong(c,"balance"))))))
                .then(Commands.literal("history").then(Commands.argument("player", EntityArgument.player()).executes(c -> adminHistory(c.getSource().getServer(), c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c,"player")))))
                .then(Commands.literal("announce").then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> announce(c.getSource().getServer(), StringArgumentType.getString(c,"text")))))
                .then(Commands.literal("backup").executes(c -> adminBackup(c.getSource().getServer(), c.getSource().getPlayerOrException()))));

            dispatcher.register(Commands.literal("bsevent")
                .then(Commands.literal("boss").then(Commands.literal("start").then(Commands.argument("reward", LongArgumentType.longArg(1,MAX_AMOUNT)).executes(c -> bossStart(c.getSource().getServer(), c.getSource().getPlayerOrException(), LongArgumentType.getLong(c,"reward")))))
                    .then(Commands.literal("join").executes(c -> bossJoin(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("finish").requires(Commands.hasPermission(Commands.LEVEL_ADMINS)).executes(c -> bossFinish(c.getSource().getServer(), c.getSource().getPlayerOrException()))))
                .then(Commands.literal("treasure").then(Commands.literal("start").requires(Commands.hasPermission(Commands.LEVEL_ADMINS)).then(Commands.argument("hint", StringArgumentType.greedyString()).executes(c -> treasureStart(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c,"hint")))))
                    .then(Commands.literal("code").requires(Commands.hasPermission(Commands.LEVEL_ADMINS)).executes(c -> treasureCode(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("claim").then(Commands.argument("code", StringArgumentType.word()).executes(c -> treasureClaim(c.getSource().getServer(), c.getSource().getPlayerOrException(), StringArgumentType.getString(c,"code"))))))
                .then(Commands.literal("tournament").then(Commands.literal("join").executes(c -> tournamentJoin(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("score").requires(Commands.hasPermission(Commands.LEVEL_ADMINS)).then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("points", LongArgumentType.longArg(0,1_000_000)).executes(c -> tournamentScore(c.getSource().getServer(), EntityArgument.getPlayer(c,"player"), LongArgumentType.getLong(c,"points"))))))
                    .then(Commands.literal("top").executes(c -> tournamentTop(c.getSource().getServer(), c.getSource().getPlayerOrException())))
                    .then(Commands.literal("reset").requires(Commands.hasPermission(Commands.LEVEL_ADMINS)).executes(c -> tournamentReset(c.getSource().getServer(), c.getSource().getPlayerOrException())))));
        });
        ServerTickEvents.END_SERVER_TICK.register(UltimateExpansionManager::tickRecurring);
    }

    // ---------------- Spieler-Marktplatz / Kistenloser Spieler-Shop ----------------
    private static int marketSell(MinecraftServer s, ServerPlayer p, long price) {
        ItemStack hand = p.getMainHandItem();
        if (hand.isEmpty()) { msg(p,"Halte zuerst das Item in der Haupthand."); return 0; }
        if (!hand.getComponentsPatch().isEmpty()) { msg(p,"Spieler-Shop-Angebote unterstützen aktuell nur unveränderte Items ohne Namen oder Verzauberungen."); return 0; }
        String item = BuiltInRegistries.ITEM.getKey(hand.getItem()).toString();
        int count = hand.getCount(); hand.shrink(count);
        long n = number(data(s).get(P+"market:next","1"),1); data(s).put(P+"market:next",Long.toString(n+1));
        data(s).put(P+"market:item:"+n,item); data(s).put(P+"market:count:"+n,Integer.toString(count));
        data(s).put(P+"market:seller:"+n,id(p.getUUID())); data(s).put(P+"market:name:"+n,p.getName().getString()); data(s).put(P+"market:price:"+n,Long.toString(price));
        msg(p,"Angebot #"+n+" eingestellt: "+count+"x "+item+" für "+Money.format(price)+"."); MarketManager.sendAll(s); return 1;
    }
    private static int marketList(MinecraftServer s, ServerPlayer p) {
        UltimateData d=data(s); int shown=0;
        for(String k:d.entries().keySet().stream().filter(k->k.startsWith(P+"market:item:")).sorted().toList()) {
            String n=k.substring((P+"market:item:").length());
            msg(p,"#"+n+" · "+d.get(k)+" x"+d.get(P+"market:count:"+n,"1")+" · "+d.get(P+"market:name:"+n,"Spieler")+" · "+Money.format(number(d.get(P+"market:price:"+n,"0"),0)));
            if(++shown>=12) break;
        }
        if(shown==0) msg(p,"Der Marktplatz ist momentan leer."); return 1;
    }
    private static int marketBuy(MinecraftServer s, ServerPlayer p, long n) {
        UltimateData d=data(s); String key=P+"market:item:"+n; String itemId=d.get(key);
        if(itemId==null){msg(p,"Dieses Angebot existiert nicht mehr.");return 0;}
        UUID seller=UUID.fromString(d.get(P+"market:seller:"+n)); if(seller.equals(p.getUUID())){msg(p,"Du kannst dein eigenes Angebot nicht kaufen.");return 0;}
        long price=number(d.get(P+"market:price:"+n,"0"),0); EconomyData eco=EconomyManager.data(s);
        if(eco.get(p.getUUID())<price){msg(p,"Nicht genug Geld.");return 0;}
        var item=BuiltInRegistries.ITEM.getValue(Identifier.parse(itemId)); if(item==null || item==net.minecraft.world.item.Items.AIR){msg(p,"Item-ID ungültig; bitte Admin informieren.");return 0;}
        int count=(int)number(d.get(P+"market:count:"+n,"1"),1); if(count<1||count>64){msg(p,"Ungültige Angebotsmenge.");return 0;}
        eco.set(p.getUUID(),eco.get(p.getUUID())-price); eco.set(seller,eco.get(seller)+price);
        ItemStack stack=new ItemStack(item,count); if(!p.getInventory().add(stack)) p.drop(stack,false,null);
        for(String suffix:List.of("item:","count:","seller:","name:","price:")) d.remove(P+"market:"+suffix+n);
        EconomyManager.sendBalance(s,p); msg(p,"Angebot gekauft: "+count+"x "+itemId+"."); MarketManager.sendAll(s); return 1;
    }
    private static int marketCancel(MinecraftServer s, ServerPlayer p, long n) {
        UltimateData d=data(s); String key=P+"market:item:"+n;
        if(!id(p.getUUID()).equals(d.get(P+"market:seller:"+n))){msg(p,"Nur der Verkäufer kann das Angebot entfernen.");return 0;}
        var item=BuiltInRegistries.ITEM.getValue(Identifier.parse(d.get(key,"minecraft:air"))); int count=(int)number(d.get(P+"market:count:"+n,"1"),1);
        if(item!=null){ItemStack stack=new ItemStack(item,count);if(!p.getInventory().add(stack))p.drop(stack,false,null);}
        for(String suffix:List.of("item:","count:","seller:","name:","price:"))d.remove(P+"market:"+suffix+n);
        msg(p,"Angebot entfernt; Items zurückgegeben."); MarketManager.sendAll(s); return 1;
    }

    // ---------------- Sparziele ----------------
    private static int savingsCreate(MinecraftServer s,ServerPlayer p,String name,long target){String k=P+"save:"+id(p.getUUID());if(data(s).get(k+":target")!=null){msg(p,"Du hast bereits ein Sparziel. Nutze es zuerst oder bitte einen Admin um Zurücksetzen.");return 0;}data(s).put(k+":name",clean(name));data(s).put(k+":target",Long.toString(target));data(s).put(k+":amount","0");msg(p,"Sparziel '"+clean(name)+"' über "+Money.format(target)+" erstellt.");return 1;}
    private static int savingsMove(MinecraftServer s,ServerPlayer p,long amount,boolean deposit){UltimateData d=data(s);String k=P+"save:"+id(p.getUUID());long saved=number(d.get(k+":amount","0"),0);EconomyData eco=EconomyManager.data(s);long bal=eco.get(p.getUUID());
        if(deposit){if(bal<amount){msg(p,"Nicht genug Geld.");return 0;}eco.set(p.getUUID(),bal-amount);saved+=amount;}else{if(saved<amount){msg(p,"Im Sparziel liegt nicht genug Geld.");return 0;}saved-=amount;eco.set(p.getUUID(),bal+amount);}d.put(k+":amount",Long.toString(saved));EconomyManager.sendBalance(s,p);msg(p,"Sparziel: "+Money.format(saved)+" / "+Money.format(number(d.get(k+":target","0"),0))+".");return 1;}
    private static int savingsList(MinecraftServer s,ServerPlayer p){String k=P+"save:"+id(p.getUUID());UltimateData d=data(s);msg(p,"Sparziel "+d.get(k+":name","(nicht erstellt)")+": "+Money.format(number(d.get(k+":amount","0"),0))+" / "+Money.format(number(d.get(k+":target","0"),0)));return 1;}

    // ---------------- Simulierter Rohstoff-/Aktienmarkt (Spielgeld, keine Echtgeldwerte) ----------------
    private static long stockPrice(UltimateData d,String symbol){String k=P+"stock:price:"+clean(symbol);return number(d.get(k,""),0);}
    private static int stockList(MinecraftServer s,ServerPlayer p){UltimateData d=data(s);for(String sym:List.of("GOLD","IRON","DIAMOND")){long price=stockPrice(d,sym);if(price==0){price=sym.equals("GOLD")?250:sym.equals("IRON")?80:500;d.put(P+"stock:price:"+sym,Long.toString(price));}msg(p,sym+": "+Money.format(price)+" pro Anteil");}msg(p,"Kurse sind virtuelle Spielwerte und schwanken periodisch.");return 1;}
    private static int stockTrade(MinecraftServer s,ServerPlayer p,String raw,long units,boolean buy){String sym=clean(raw).toUpperCase(Locale.ROOT);if(!List.of("GOLD","IRON","DIAMOND").contains(sym)){msg(p,"Symbole: GOLD, IRON, DIAMOND.");return 0;}UltimateData d=data(s);long price=stockPrice(d,sym);if(price==0){price=sym.equals("GOLD")?250:sym.equals("IRON")?80:500;d.put(P+"stock:price:"+sym,Long.toString(price));}String holding=P+"holding:"+id(p.getUUID())+":"+sym;long owned=number(d.get(holding,"0"),0);long total=price*units;EconomyData eco=EconomyManager.data(s);
        if(buy){if(eco.get(p.getUUID())<total){msg(p,"Nicht genug Geld.");return 0;}eco.set(p.getUUID(),eco.get(p.getUUID())-total);d.put(holding,Long.toString(owned+units));}else{if(owned<units){msg(p,"Du besitzt nicht genug Anteile.");return 0;}eco.set(p.getUUID(),eco.get(p.getUUID())+total);d.put(holding,Long.toString(owned-units));}EconomyManager.sendBalance(s,p);msg(p,(buy?"Gekauft: ":"Verkauft: ")+units+" "+sym+" für "+Money.format(total)+".");return 1;}

    // ---------------- Dauerauftraege ----------------
    private static int recurringSet(MinecraftServer s,ServerPlayer p,ServerPlayer target,long amount,long minutes){if(p.getUUID().equals(target.getUUID())){msg(p,"Du kannst keinen Dauerauftrag an dich selbst erstellen.");return 0;}String k=P+"rec:"+id(p.getUUID());data(s).put(k+":target",id(target.getUUID()));data(s).put(k+":name",target.getName().getString());data(s).put(k+":amount",Long.toString(amount));data(s).put(k+":period",Long.toString(minutes*1200L));data(s).put(k+":next",Long.toString(s.overworld().getGameTime()+minutes*1200L));msg(p,"Dauerauftrag eingerichtet: "+Money.format(amount)+" alle "+minutes+" Minuten an "+target.getName().getString()+".");return 1;}
    private static int recurringStop(MinecraftServer s,ServerPlayer p){String k=P+"rec:"+id(p.getUUID());data(s).remove(k+":target");msg(p,"Dauerauftrag gestoppt.");return 1;}
    private static int recurringInfo(MinecraftServer s,ServerPlayer p){String k=P+"rec:"+id(p.getUUID());msg(p,"Dauerauftrag: "+(data(s).get(k+":target")==null?"keiner aktiv":Money.format(number(data(s).get(k+":amount","0"),0))+" an "+data(s).get(k+":name","Spieler")));return 1;}
    private static void tickRecurring(MinecraftServer s){long now=s.overworld().getGameTime();UltimateData d=data(s);
        long lastStockTick=number(d.get(P+"stock:lastTick","0"),0); if(now-lastStockTick>=24000L){ for(String sym:List.of("GOLD","IRON","DIAMOND")){long price=stockPrice(d,sym);if(price==0)price=sym.equals("GOLD")?250:sym.equals("IRON")?80:500;long swing=Math.max(1,price/10);long next=Math.max(1,price+(long)(Math.random()*(swing*2+1))-swing);d.put(P+"stock:price:"+sym,Long.toString(next));}d.put(P+"stock:lastTick",Long.toString(now)); }for(String k:d.entries().keySet().stream().filter(x->x.startsWith(P+"rec:")&&x.endsWith(":target")).toList()){String base=k.substring(0,k.length()-7);UUID from;try{from=UUID.fromString(base.substring((P+"rec:").length()));}catch(Exception ex){continue;}long next=number(d.get(base+":next","0"),0);if(now<next)continue;ServerPlayer sender=s.getPlayerList().getPlayer(from);UUID target;try{target=UUID.fromString(d.get(k));}catch(Exception ex){d.remove(k);continue;}long amount=number(d.get(base+":amount","0"),0);if(sender!=null&&amount>0){EconomyData eco=EconomyManager.data(s);if(eco.get(from)>=amount){eco.set(from,eco.get(from)-amount);eco.set(target,eco.get(target)+amount);EconomyManager.sendBalance(s,sender);ServerPlayer receiver=s.getPlayerList().getPlayer(target);if(receiver!=null)EconomyManager.sendBalance(s,receiver);EconomyManager.notifyPlayer(sender,"Dauerauftrag","Automatisch "+Money.format(amount)+" überwiesen.");}else EconomyManager.notifyPlayer(sender,"Dauerauftrag","Nicht genug Guthaben; Überweisung übersprungen.");}d.put(base+":next",Long.toString(now+number(d.get(base+":period","36000"),36000)));}}

    // ---------------- Admin: Warnungen, Balance-Rollback, Protokoll, Snapshot ----------------
    static void recordBalance(MinecraftServer s,UUID u,String reason){UltimateData d=data(s);String key=P+"audit:"+id(u);String old=d.get(key,"");String entry=Instant.now().toString()+"|"+EconomyManager.data(s).get(u)+"|"+reason;d.put(key,(old.isEmpty()?entry:old+"\n"+entry));}
    private static int adminWarn(MinecraftServer s,ServerPlayer admin,ServerPlayer target,String reason){UltimateData d=data(s);String k=P+"warn:"+id(target.getUUID());String old=d.get(k,"");String entry=Instant.now()+" · "+admin.getName().getString()+" · "+reason;d.put(k,old.isEmpty()?entry:old+"\n"+entry);msg(admin,"Verwarnung für "+target.getName().getString()+" gespeichert.");msg(target,"Du hast eine Verwarnung erhalten: "+reason);return 1;}
    private static int adminRollback(MinecraftServer s,ServerPlayer admin,ServerPlayer target,long balance){recordBalance(s,target.getUUID(),"vor Admin-Rollback");EconomyManager.data(s).set(target.getUUID(),balance);EconomyManager.sendBalance(s,target);msg(admin,"Konto von "+target.getName().getString()+" auf "+Money.format(balance)+" gesetzt.");msg(target,"Dein Kontostand wurde durch einen Admin korrigiert.");return 1;}
    private static int adminHistory(MinecraftServer s,ServerPlayer admin,ServerPlayer target){String history=data(s).get(P+"audit:"+id(target.getUUID()),"");msg(admin,history.isEmpty()?"Kein gespeicherter Kontoverlauf.":"Kontoverlauf: "+history.replace('\n',';'));return 1;}
    private static int announce(MinecraftServer s,String text){for(ServerPlayer p:s.getPlayerList().getPlayers())p.sendSystemMessage(Component.literal("§6§l[BSBEconomy] §f"+text));return 1;}
    private static int adminBackup(MinecraftServer s,ServerPlayer admin){UltimateData d=data(s);String stamp=Long.toString(System.currentTimeMillis());for(ServerPlayer p:s.getPlayerList().getPlayers())d.put(P+"backup:"+stamp+":"+id(p.getUUID()),Long.toString(EconomyManager.data(s).get(p.getUUID())));d.put(P+"backup:last",stamp);msg(admin,"Kontostand-Snapshot für "+s.getPlayerList().getPlayerCount()+" Online-Spieler erstellt (ID "+stamp+").");return 1;}

    // ---------------- Events: Boss-Teilnahme, Schatzcode und Turnierwertung ----------------
    private static int bossStart(MinecraftServer s,ServerPlayer p,long reward){UltimateData d=data(s);d.put(P+"boss:active","1");d.put(P+"boss:reward",Long.toString(reward));d.put(P+"boss:participants","");for(ServerPlayer x:s.getPlayerList().getPlayers())x.sendSystemMessage(Component.literal("§6§lBSBEconomy Boss-Event gestartet! §f/bsevent boss join"));return 1;}
    private static int bossJoin(MinecraftServer s,ServerPlayer p){UltimateData d=data(s);if(!"1".equals(d.get(P+"boss:active","0"))){msg(p,"Aktuell läuft kein Boss-Event.");return 0;}String k=P+"boss:participants";List<String> ids=new ArrayList<>(); if(!d.get(k,"").isBlank()) ids.addAll(java.util.Arrays.asList(d.get(k,"").split(",")));if(!ids.contains(id(p.getUUID())))ids.add(id(p.getUUID()));d.put(k,String.join(",",ids));msg(p,"Du nimmst am Event teil. Der Admin verteilt den Eventabschluss.");return 1;}
    private static int bossFinish(MinecraftServer s,ServerPlayer admin){UltimateData d=data(s);if(!"1".equals(d.get(P+"boss:active","0"))){msg(admin,"Kein aktives Boss-Event.");return 0;}long reward=number(d.get(P+"boss:reward","0"),0);String[] ids=d.get(P+"boss:participants","").split(",");int count=0;for(String raw:ids){try{UUID u=UUID.fromString(raw);EconomyData eco=EconomyManager.data(s);eco.set(u,eco.get(u)+reward);ServerPlayer online=s.getPlayerList().getPlayer(u);if(online!=null){EconomyManager.sendBalance(s,online);msg(online,"Boss-Event-Belohnung: +"+Money.format(reward));}count++;}catch(Exception ignored){}}d.put(P+"boss:active","0");msg(admin,"Event beendet. Belohnungen an "+count+" Teilnehmer ausgezahlt.");return 1;}
    private static int treasureStart(MinecraftServer s,ServerPlayer admin,String hint){UltimateData d=data(s);d.put(P+"treasure:hint",hint);d.put(P+"treasure:dimension",admin.level().dimension().identifier().toString());d.put(P+"treasure:x",Double.toString(admin.getX()+0.5));d.put(P+"treasure:y",Double.toString(admin.getY()));d.put(P+"treasure:z",Double.toString(admin.getZ()+0.5));d.put(P+"treasure:code",UUID.randomUUID().toString().substring(0,8));for(ServerPlayer p:s.getPlayerList().getPlayers())msg(p,"Neue Schatzsuche! Hinweis: "+hint+" | Suche den Fundort. Wer zuerst nahe genug kommt, gewinnt 1.000.");return 1;}
    private static int treasureCode(MinecraftServer s,ServerPlayer admin){String code=data(s).get(P+"treasure:code");msg(admin,code==null?"Keine aktive Schatzsuche.":"Aktueller Fundcode: "+code);return 1;}
    private static int treasureClaim(MinecraftServer s,ServerPlayer p,String submitted){UltimateData d=data(s);String code=d.get(P+"treasure:code");if(code==null){msg(p,"Aktuell ist keine Schatzsuche aktiv.");return 0;}if(!code.equalsIgnoreCase(submitted)){msg(p,"Das ist nicht der richtige Fundcode.");return 0;}String dim=d.get(P+"treasure:dimension","");double x=number(d.get(P+"treasure:x","0"),0),y=number(d.get(P+"treasure:y","0"),0),z=number(d.get(P+"treasure:z","0"),0);if(!p.level().dimension().identifier().toString().equals(dim)||p.distanceToSqr(x,y,z)>9.0){msg(p,"Du bist noch nicht am Schatzort.");return 0;}long reward=1000;EconomyData eco=EconomyManager.data(s);eco.set(p.getUUID(),eco.get(p.getUUID())+reward);EconomyManager.sendBalance(s,p);d.remove(P+"treasure:code");d.remove(P+"treasure:hint");d.remove(P+"treasure:dimension");d.remove(P+"treasure:x");d.remove(P+"treasure:y");d.remove(P+"treasure:z");msg(p,"Schatz gefunden! Belohnung: +"+Money.format(reward));return 1;}
    private static int tournamentJoin(MinecraftServer s,ServerPlayer p){data(s).put(P+"tournament:joined:"+id(p.getUUID()),"1");msg(p,"Du bist beim Turnier angemeldet.");return 1;}
    private static int tournamentScore(MinecraftServer s,ServerPlayer p,long points){UltimateData d=data(s);String k=P+"tournament:score:"+id(p.getUUID());d.put(k,Long.toString(number(d.get(k,"0"),0)+points));msg(p,"Deine Turnierpunkte wurden aktualisiert: +"+points+".");return 1;}
    private static int tournamentTop(MinecraftServer s,ServerPlayer p){UltimateData d=data(s);List<Map.Entry<String,String>> scores=d.entries().entrySet().stream().filter(e->e.getKey().startsWith(P+"tournament:score:")).sorted((a,b)->Long.compare(number(b.getValue(),0),number(a.getValue(),0))).limit(10).toList();msg(p,"Turnier-Bestenliste:");int rank=1;for(var e:scores){String uuid=e.getKey().substring((P+"tournament:score:").length());ServerPlayer online=s.getPlayerList().getPlayer(UUID.fromString(uuid));String name=online!=null?online.getName().getString():uuid.substring(0,8);msg(p,rank+++". "+name+" – "+e.getValue()+" Punkte");}return 1;}
    private static int tournamentReset(MinecraftServer s,ServerPlayer p){UltimateData d=data(s);for(String k:d.entries().keySet().stream().filter(x->x.startsWith(P+"tournament:")).toList())d.remove(k);msg(p,"Turnierdaten zurückgesetzt.");return 1;}
}
