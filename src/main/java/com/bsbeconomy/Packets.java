package com.bsbeconomy;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Alle Netzwerk-Pakete zwischen Client und Server. */
public final class Packets {
    private Packets() {}

    public record PlayerEntry(UUID id, String name) {
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayerEntry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PlayerEntry::id,
                ByteBufCodecs.STRING_UTF8, PlayerEntry::name,
                PlayerEntry::new);
    }

    public record FriendEntry(UUID id, String name, boolean online) {
        public static final StreamCodec<RegistryFriendlyByteBuf, FriendEntry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, FriendEntry::id,
                ByteBufCodecs.STRING_UTF8, FriendEntry::name,
                ByteBufCodecs.BOOL, FriendEntry::online,
                FriendEntry::new);
    }

    public record ShopEntry(String item, long buy, long sell, String category) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ShopEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ShopEntry::item,
                ByteBufCodecs.VAR_LONG, ShopEntry::buy,
                ByteBufCodecs.VAR_LONG, ShopEntry::sell,
                ByteBufCodecs.STRING_UTF8, ShopEntry::category,
                ShopEntry::new);
    }

    public record MarketEntry(long id, String item, int amount, long price, UUID seller, String sellerName) {
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, MarketEntry::id,
                ByteBufCodecs.STRING_UTF8, MarketEntry::item,
                ByteBufCodecs.VAR_INT, MarketEntry::amount,
                ByteBufCodecs.VAR_LONG, MarketEntry::price,
                UUIDUtil.STREAM_CODEC, MarketEntry::seller,
                ByteBufCodecs.STRING_UTF8, MarketEntry::sellerName,
                MarketEntry::new);
    }

    public record MarketSync(List<MarketEntry> entries) implements CustomPacketPayload {
        public static final Type<MarketSync> TYPE = new Type<>(BSBEconomy.id("market_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketSync> CODEC = StreamCodec.composite(
                MarketEntry.CODEC.apply(ByteBufCodecs.list()), MarketSync::entries, MarketSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MarketRequest() implements CustomPacketPayload {
        public static final Type<MarketRequest> TYPE = new Type<>(BSBEconomy.id("market_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketRequest> CODEC = StreamCodec.unit(new MarketRequest());
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MarketCreate(String item, int amount, long price) implements CustomPacketPayload {
        public static final Type<MarketCreate> TYPE = new Type<>(BSBEconomy.id("market_create"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketCreate> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, MarketCreate::item, ByteBufCodecs.VAR_INT, MarketCreate::amount,
                ByteBufCodecs.VAR_LONG, MarketCreate::price, MarketCreate::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MarketBuy(long id) implements CustomPacketPayload {
        public static final Type<MarketBuy> TYPE = new Type<>(BSBEconomy.id("market_buy"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketBuy> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, MarketBuy::id, MarketBuy::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MarketCancel(long id) implements CustomPacketPayload {
        public static final Type<MarketCancel> TYPE = new Type<>(BSBEconomy.id("market_cancel"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketCancel> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, MarketCancel::id, MarketCancel::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ================= Server -> Client =================

    public record BalanceSync(long balance, String displayName) implements CustomPacketPayload {
        public static final Type<BalanceSync> TYPE = new Type<>(BSBEconomy.id("balance_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BalanceSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, BalanceSync::balance,
                ByteBufCodecs.STRING_UTF8, BalanceSync::displayName,
                BalanceSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record PlayerList(List<PlayerEntry> players) implements CustomPacketPayload {
        public static final Type<PlayerList> TYPE = new Type<>(BSBEconomy.id("player_list"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayerList> CODEC = StreamCodec.composite(
                PlayerEntry.CODEC.apply(ByteBufCodecs.list()), PlayerList::players,
                PlayerList::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ShopSync(List<ShopEntry> entries) implements CustomPacketPayload {
        public static final Type<ShopSync> TYPE = new Type<>(BSBEconomy.id("shop_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShopSync> CODEC = StreamCodec.composite(
                ShopEntry.CODEC.apply(ByteBufCodecs.list()), ShopSync::entries,
                ShopSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ProgressSync(int level, long xp, long xpNeeded, int streak, boolean canClaim, long nextReward)
            implements CustomPacketPayload {
        public static final Type<ProgressSync> TYPE = new Type<>(BSBEconomy.id("progress_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProgressSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ProgressSync::level,
                ByteBufCodecs.VAR_LONG, ProgressSync::xp,
                ByteBufCodecs.VAR_LONG, ProgressSync::xpNeeded,
                ByteBufCodecs.VAR_INT, ProgressSync::streak,
                ByteBufCodecs.BOOL, ProgressSync::canClaim,
                ByteBufCodecs.VAR_LONG, ProgressSync::nextReward,
                ProgressSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AchievementSync(List<String> unlocked) implements CustomPacketPayload {
        public static final Type<AchievementSync> TYPE = new Type<>(BSBEconomy.id("achievement_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AchievementSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AchievementSync::unlocked,
                AchievementSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Notify(Component title, Component message) implements CustomPacketPayload {
        public static final Type<Notify> TYPE = new Type<>(BSBEconomy.id("notify"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Notify> CODEC = StreamCodec.composite(
                ComponentSerialization.TRUSTED_STREAM_CODEC, Notify::title,
                ComponentSerialization.TRUSTED_STREAM_CODEC, Notify::message,
                Notify::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ================= Client -> Server =================

    public record RequestSync() implements CustomPacketPayload {
        public static final RequestSync INSTANCE = new RequestSync();
        public static final Type<RequestSync> TYPE = new Type<>(BSBEconomy.id("request_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestSync> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record PayRequest(UUID target, long amount) implements CustomPacketPayload {
        public static final Type<PayRequest> TYPE = new Type<>(BSBEconomy.id("pay_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PayRequest> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PayRequest::target,
                ByteBufCodecs.VAR_LONG, PayRequest::amount,
                PayRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record BuyRequest(String item, int amount) implements CustomPacketPayload {
        public static final Type<BuyRequest> TYPE = new Type<>(BSBEconomy.id("buy_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BuyRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, BuyRequest::item,
                ByteBufCodecs.VAR_INT, BuyRequest::amount,
                BuyRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SellRequest(String item, int amount) implements CustomPacketPayload {
        public static final Type<SellRequest> TYPE = new Type<>(BSBEconomy.id("sell_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SellRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, SellRequest::item,
                ByteBufCodecs.VAR_INT, SellRequest::amount,
                SellRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ClaimDaily() implements CustomPacketPayload {
        public static final ClaimDaily INSTANCE = new ClaimDaily();
        public static final Type<ClaimDaily> TYPE = new Type<>(BSBEconomy.id("claim_daily"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ClaimDaily> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ---- Soziales / TPA / Admin

    public record SocialSync(List<FriendEntry> friends, List<PlayerEntry> ignored) implements CustomPacketPayload {
        public static final Type<SocialSync> TYPE = new Type<>(BSBEconomy.id("social_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SocialSync> CODEC = StreamCodec.composite(
                FriendEntry.CODEC.apply(ByteBufCodecs.list()), SocialSync::friends,
                PlayerEntry.CODEC.apply(ByteBufCodecs.list()), SocialSync::ignored,
                SocialSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RankSync(int rank) implements CustomPacketPayload {
        public static final Type<RankSync> TYPE = new Type<>(BSBEconomy.id("rank_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RankSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RankSync::rank,
                RankSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AdminSync(List<PlayerEntry> admins) implements CustomPacketPayload {
        public static final Type<AdminSync> TYPE = new Type<>(BSBEconomy.id("admin_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminSync> CODEC = StreamCodec.composite(
                PlayerEntry.CODEC.apply(ByteBufCodecs.list()), AdminSync::admins,
                AdminSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record DirectMessage(String from, String text) implements CustomPacketPayload {
        public static final Type<DirectMessage> TYPE = new Type<>(BSBEconomy.id("direct_message"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DirectMessage> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, DirectMessage::from,
                ByteBufCodecs.STRING_UTF8, DirectMessage::text,
                DirectMessage::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record TpaPopup(UUID from, String name, long ttlMs) implements CustomPacketPayload {
        public static final Type<TpaPopup> TYPE = new Type<>(BSBEconomy.id("tpa_popup"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TpaPopup> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TpaPopup::from,
                ByteBufCodecs.STRING_UTF8, TpaPopup::name,
                ByteBufCodecs.VAR_LONG, TpaPopup::ttlMs,
                TpaPopup::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record FriendAdd(UUID target) implements CustomPacketPayload {
        public static final Type<FriendAdd> TYPE = new Type<>(BSBEconomy.id("friend_add"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FriendAdd> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, FriendAdd::target,
                FriendAdd::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record FriendRemove(UUID target) implements CustomPacketPayload {
        public static final Type<FriendRemove> TYPE = new Type<>(BSBEconomy.id("friend_remove"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FriendRemove> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, FriendRemove::target,
                FriendRemove::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record IgnoreSet(UUID target, boolean ignore) implements CustomPacketPayload {
        public static final Type<IgnoreSet> TYPE = new Type<>(BSBEconomy.id("ignore_set"));
        public static final StreamCodec<RegistryFriendlyByteBuf, IgnoreSet> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, IgnoreSet::target,
                ByteBufCodecs.BOOL, IgnoreSet::ignore,
                IgnoreSet::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SendDm(UUID target, String text) implements CustomPacketPayload {
        public static final Type<SendDm> TYPE = new Type<>(BSBEconomy.id("send_dm"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SendDm> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, SendDm::target,
                ByteBufCodecs.STRING_UTF8, SendDm::text,
                SendDm::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record TpaRequest(UUID target) implements CustomPacketPayload {
        public static final Type<TpaRequest> TYPE = new Type<>(BSBEconomy.id("tpa_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TpaRequest> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TpaRequest::target,
                TpaRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record TpaRespond(UUID requester, boolean accept) implements CustomPacketPayload {
        public static final Type<TpaRespond> TYPE = new Type<>(BSBEconomy.id("tpa_respond"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TpaRespond> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TpaRespond::requester,
                ByteBufCodecs.BOOL, TpaRespond::accept,
                TpaRespond::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AdminMoney(UUID target, long delta) implements CustomPacketPayload {
        public static final Type<AdminMoney> TYPE = new Type<>(BSBEconomy.id("admin_money"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminMoney> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, AdminMoney::target,
                ByteBufCodecs.VAR_LONG, AdminMoney::delta,
                AdminMoney::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AdminRole(UUID target, boolean admin) implements CustomPacketPayload {
        public static final Type<AdminRole> TYPE = new Type<>(BSBEconomy.id("admin_role"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminRole> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, AdminRole::target,
                ByteBufCodecs.BOOL, AdminRole::admin,
                AdminRole::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AdminAnnounce(String text) implements CustomPacketPayload {
        public static final Type<AdminAnnounce> TYPE = new Type<>(BSBEconomy.id("admin_announce"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminAnnounce> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, AdminAnnounce::text,
                AdminAnnounce::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ---- Homes / Gluecksrad / Admin-Teleport / Minispiel

    public record HomeEntry(String name, int color, int x, int y, int z, String dim) {
        public static final StreamCodec<RegistryFriendlyByteBuf, HomeEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, HomeEntry::name,
                ByteBufCodecs.VAR_INT, HomeEntry::color,
                ByteBufCodecs.VAR_INT, HomeEntry::x,
                ByteBufCodecs.VAR_INT, HomeEntry::y,
                ByteBufCodecs.VAR_INT, HomeEntry::z,
                ByteBufCodecs.STRING_UTF8, HomeEntry::dim,
                HomeEntry::new);
    }

    public record HomeSync(List<HomeEntry> homes, int combatSeconds, boolean spectating) implements CustomPacketPayload {
        public static final Type<HomeSync> TYPE = new Type<>(BSBEconomy.id("home_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HomeSync> CODEC = StreamCodec.composite(
                HomeEntry.CODEC.apply(ByteBufCodecs.list()), HomeSync::homes,
                ByteBufCodecs.VAR_INT, HomeSync::combatSeconds,
                ByteBufCodecs.BOOL, HomeSync::spectating,
                HomeSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record WheelResult(int segment, long prize, boolean jackpot) implements CustomPacketPayload {
        public static final Type<WheelResult> TYPE = new Type<>(BSBEconomy.id("wheel_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WheelResult> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, WheelResult::segment,
                ByteBufCodecs.VAR_LONG, WheelResult::prize,
                ByteBufCodecs.BOOL, WheelResult::jackpot,
                WheelResult::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record WheelSpin() implements CustomPacketPayload {
        public static final WheelSpin INSTANCE = new WheelSpin();
        public static final Type<WheelSpin> TYPE = new Type<>(BSBEconomy.id("wheel_spin"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WheelSpin> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HomeSave(String name) implements CustomPacketPayload {
        public static final Type<HomeSave> TYPE = new Type<>(BSBEconomy.id("home_save"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HomeSave> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, HomeSave::name, HomeSave::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HomeTeleport(String name) implements CustomPacketPayload {
        public static final Type<HomeTeleport> TYPE = new Type<>(BSBEconomy.id("home_teleport"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HomeTeleport> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, HomeTeleport::name, HomeTeleport::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HomeDelete(String name) implements CustomPacketPayload {
        public static final Type<HomeDelete> TYPE = new Type<>(BSBEconomy.id("home_delete"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HomeDelete> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, HomeDelete::name, HomeDelete::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HomeColor(String name, int color) implements CustomPacketPayload {
        public static final Type<HomeColor> TYPE = new Type<>(BSBEconomy.id("home_color"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HomeColor> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, HomeColor::name,
                ByteBufCodecs.VAR_INT, HomeColor::color,
                HomeColor::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record AdminTeleport(UUID target) implements CustomPacketPayload {
        public static final Type<AdminTeleport> TYPE = new Type<>(BSBEconomy.id("admin_teleport"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminTeleport> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, AdminTeleport::target, AdminTeleport::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SpectateExit() implements CustomPacketPayload {
        public static final SpectateExit INSTANCE = new SpectateExit();
        public static final Type<SpectateExit> TYPE = new Type<>(BSBEconomy.id("spectate_exit"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SpectateExit> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MiniGameScore(int game, int score) implements CustomPacketPayload {
        public static final Type<MiniGameScore> TYPE = new Type<>(BSBEconomy.id("minigame_score"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MiniGameScore> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MiniGameScore::game,
                ByteBufCodecs.VAR_INT, MiniGameScore::score,
                MiniGameScore::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ---- Live-Karte

    public record MapPlayerEntry(UUID id, String name, double x, double y, double z, float yaw, String dim) {
        public static final StreamCodec<RegistryFriendlyByteBuf, MapPlayerEntry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, MapPlayerEntry::id,
                ByteBufCodecs.STRING_UTF8, MapPlayerEntry::name,
                ByteBufCodecs.DOUBLE, MapPlayerEntry::x,
                ByteBufCodecs.DOUBLE, MapPlayerEntry::y,
                ByteBufCodecs.DOUBLE, MapPlayerEntry::z,
                ByteBufCodecs.FLOAT, MapPlayerEntry::yaw,
                ByteBufCodecs.STRING_UTF8, MapPlayerEntry::dim,
                MapPlayerEntry::new);
    }

    public record MapSync(boolean selfVisible, List<MapPlayerEntry> players) implements CustomPacketPayload {
        public static final Type<MapSync> TYPE = new Type<>(BSBEconomy.id("map_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, MapSync::selfVisible,
                MapPlayerEntry.CODEC.apply(ByteBufCodecs.list()), MapSync::players,
                MapSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MapRequest() implements CustomPacketPayload {
        public static final MapRequest INSTANCE = new MapRequest();
        public static final Type<MapRequest> TYPE = new Type<>(BSBEconomy.id("map_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapRequest> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MapVisibilitySet(boolean visible) implements CustomPacketPayload {
        public static final Type<MapVisibilitySet> TYPE = new Type<>(BSBEconomy.id("map_visibility_set"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapVisibilitySet> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, MapVisibilitySet::visible,
                MapVisibilitySet::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MapChunkTile(int cx, int cz, byte[] data) {
        public static final StreamCodec<RegistryFriendlyByteBuf, MapChunkTile> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MapChunkTile::cx,
                ByteBufCodecs.VAR_INT, MapChunkTile::cz,
                ByteBufCodecs.BYTE_ARRAY, MapChunkTile::data,
                MapChunkTile::new);
    }

    public record MapTerrainRequest(String dim, List<Long> chunks) implements CustomPacketPayload {
        public static final Type<MapTerrainRequest> TYPE = new Type<>(BSBEconomy.id("map_terrain_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapTerrainRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, MapTerrainRequest::dim,
                ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list()), MapTerrainRequest::chunks,
                MapTerrainRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record MapTerrainSync(String dim, List<MapChunkTile> tiles) implements CustomPacketPayload {
        public static final Type<MapTerrainSync> TYPE = new Type<>(BSBEconomy.id("map_terrain_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MapTerrainSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, MapTerrainSync::dim,
                MapChunkTile.CODEC.apply(ByteBufCodecs.list()), MapTerrainSync::tiles,
                MapTerrainSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ---- Gilden & Gefaengnis-System

    public record GuildMemberEntry(UUID id, String name, long balance, boolean online, boolean leader) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildMemberEntry> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, GuildMemberEntry::id,
                ByteBufCodecs.STRING_UTF8, GuildMemberEntry::name,
                ByteBufCodecs.VAR_LONG, GuildMemberEntry::balance,
                ByteBufCodecs.BOOL, GuildMemberEntry::online,
                ByteBufCodecs.BOOL, GuildMemberEntry::leader,
                GuildMemberEntry::new);
    }

    public record GuildSummary(String id, String name, String leaderName, int memberCount, long treasury, boolean requested) {
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildSummary> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, GuildSummary::id,
                ByteBufCodecs.STRING_UTF8, GuildSummary::name,
                ByteBufCodecs.STRING_UTF8, GuildSummary::leaderName,
                ByteBufCodecs.VAR_INT, GuildSummary::memberCount,
                ByteBufCodecs.VAR_LONG, GuildSummary::treasury,
                ByteBufCodecs.BOOL, GuildSummary::requested,
                GuildSummary::new);
    }

    public record GuildSync(String guildId, String guildName, boolean isLeader, long treasury, long debt,
                            long combinedMoney, String deadlineText, List<GuildMemberEntry> members,
                            List<PlayerEntry> joinRequests, List<GuildSummary> publicGuilds) implements CustomPacketPayload {
        public static final Type<GuildSync> TYPE = new Type<>(BSBEconomy.id("guild_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, GuildSync::guildId,
                ByteBufCodecs.STRING_UTF8, GuildSync::guildName,
                ByteBufCodecs.BOOL, GuildSync::isLeader,
                ByteBufCodecs.VAR_LONG, GuildSync::treasury,
                ByteBufCodecs.VAR_LONG, GuildSync::debt,
                ByteBufCodecs.VAR_LONG, GuildSync::combinedMoney,
                ByteBufCodecs.STRING_UTF8, GuildSync::deadlineText,
                GuildMemberEntry.CODEC.apply(ByteBufCodecs.list()), GuildSync::members,
                PlayerEntry.CODEC.apply(ByteBufCodecs.list()), GuildSync::joinRequests,
                GuildSummary.CODEC.apply(ByteBufCodecs.list()), GuildSync::publicGuilds,
                GuildSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GuildInvitePrompt(String guildId, String guildName, String inviterName, long ttlMs) implements CustomPacketPayload {
        public static final Type<GuildInvitePrompt> TYPE = new Type<>(BSBEconomy.id("guild_invite_prompt"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildInvitePrompt> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, GuildInvitePrompt::guildId,
                ByteBufCodecs.STRING_UTF8, GuildInvitePrompt::guildName,
                ByteBufCodecs.STRING_UTF8, GuildInvitePrompt::inviterName,
                ByteBufCodecs.VAR_LONG, GuildInvitePrompt::ttlMs,
                GuildInvitePrompt::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record JailSync(boolean jailed, long secondsLeft, long secondsTotal) implements CustomPacketPayload {
        public static final Type<JailSync> TYPE = new Type<>(BSBEconomy.id("jail_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, JailSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, JailSync::jailed,
                ByteBufCodecs.VAR_LONG, JailSync::secondsLeft,
                ByteBufCodecs.VAR_LONG, JailSync::secondsTotal,
                JailSync::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GuildRequestSync() implements CustomPacketPayload {
        public static final GuildRequestSync INSTANCE = new GuildRequestSync();
        public static final Type<GuildRequestSync> TYPE = new Type<>(BSBEconomy.id("guild_request_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildRequestSync> CODEC = StreamCodec.unit(INSTANCE);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GuildCreate(String name, long treasuryInput, boolean isPublic, List<UUID> invites) implements CustomPacketPayload {
        public static final Type<GuildCreate> TYPE = new Type<>(BSBEconomy.id("guild_create"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildCreate> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, GuildCreate::name,
                ByteBufCodecs.VAR_LONG, GuildCreate::treasuryInput,
                ByteBufCodecs.BOOL, GuildCreate::isPublic,
                UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), GuildCreate::invites,
                GuildCreate::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GuildInviteRespond(boolean accept) implements CustomPacketPayload {
        public static final Type<GuildInviteRespond> TYPE = new Type<>(BSBEconomy.id("guild_invite_respond"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildInviteRespond> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, GuildInviteRespond::accept,
                GuildInviteRespond::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GuildJoinRequest(String guildId) implements CustomPacketPayload {
        public static final Type<GuildJoinRequest> TYPE = new Type<>(BSBEconomy.id("guild_join_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildJoinRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, GuildJoinRequest::guildId,
                GuildJoinRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GuildJoinRespond(UUID applicantId, boolean accept) implements CustomPacketPayload {
        public static final Type<GuildJoinRespond> TYPE = new Type<>(BSBEconomy.id("guild_join_respond"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildJoinRespond> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, GuildJoinRespond::applicantId,
                ByteBufCodecs.BOOL, GuildJoinRespond::accept,
                GuildJoinRespond::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GuildTreasuryAction(boolean deposit, long amount) implements CustomPacketPayload {
        public static final Type<GuildTreasuryAction> TYPE = new Type<>(BSBEconomy.id("guild_treasury_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildTreasuryAction> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, GuildTreasuryAction::deposit,
                ByteBufCodecs.VAR_LONG, GuildTreasuryAction::amount,
                GuildTreasuryAction::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record GuildLeaveOrDisband(boolean disband) implements CustomPacketPayload {
        public static final Type<GuildLeaveOrDisband> TYPE = new Type<>(BSBEconomy.id("guild_leave_or_disband"));
        public static final StreamCodec<RegistryFriendlyByteBuf, GuildLeaveOrDisband> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, GuildLeaveOrDisband::disband,
                GuildLeaveOrDisband::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void registerTypes() {
        PayloadTypeRegistry.clientboundPlay().register(BalanceSync.TYPE, BalanceSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PlayerList.TYPE, PlayerList.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ShopSync.TYPE, ShopSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProgressSync.TYPE, ProgressSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AchievementSync.TYPE, AchievementSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Notify.TYPE, Notify.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MarketSync.TYPE, MarketSync.CODEC);

        PayloadTypeRegistry.serverboundPlay().register(RequestSync.TYPE, RequestSync.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PayRequest.TYPE, PayRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(BuyRequest.TYPE, BuyRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SellRequest.TYPE, SellRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ClaimDaily.TYPE, ClaimDaily.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MarketRequest.TYPE, MarketRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MarketCreate.TYPE, MarketCreate.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MarketBuy.TYPE, MarketBuy.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MarketCancel.TYPE, MarketCancel.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SocialSync.TYPE, SocialSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RankSync.TYPE, RankSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AdminSync.TYPE, AdminSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DirectMessage.TYPE, DirectMessage.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TpaPopup.TYPE, TpaPopup.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(FriendAdd.TYPE, FriendAdd.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(FriendRemove.TYPE, FriendRemove.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(IgnoreSet.TYPE, IgnoreSet.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SendDm.TYPE, SendDm.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TpaRequest.TYPE, TpaRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TpaRespond.TYPE, TpaRespond.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AdminMoney.TYPE, AdminMoney.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AdminRole.TYPE, AdminRole.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AdminAnnounce.TYPE, AdminAnnounce.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HomeSync.TYPE, HomeSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(WheelResult.TYPE, WheelResult.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WheelSpin.TYPE, WheelSpin.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HomeSave.TYPE, HomeSave.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HomeTeleport.TYPE, HomeTeleport.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HomeDelete.TYPE, HomeDelete.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(HomeColor.TYPE, HomeColor.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AdminTeleport.TYPE, AdminTeleport.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SpectateExit.TYPE, SpectateExit.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MiniGameScore.TYPE, MiniGameScore.CODEC);

        PayloadTypeRegistry.clientboundPlay().register(MapSync.TYPE, MapSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MapTerrainSync.TYPE, MapTerrainSync.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MapRequest.TYPE, MapRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MapVisibilitySet.TYPE, MapVisibilitySet.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MapTerrainRequest.TYPE, MapTerrainRequest.CODEC);

        PayloadTypeRegistry.clientboundPlay().register(GuildSync.TYPE, GuildSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GuildInvitePrompt.TYPE, GuildInvitePrompt.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(JailSync.TYPE, JailSync.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuildRequestSync.TYPE, GuildRequestSync.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuildCreate.TYPE, GuildCreate.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuildInviteRespond.TYPE, GuildInviteRespond.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuildJoinRequest.TYPE, GuildJoinRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuildJoinRespond.TYPE, GuildJoinRespond.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuildTreasuryAction.TYPE, GuildTreasuryAction.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GuildLeaveOrDisband.TYPE, GuildLeaveOrDisband.CODEC);
    }
}
