package com.bsbeconomy;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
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

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PlayerList(List<PlayerEntry> players) implements CustomPacketPayload {
        public static final Type<PlayerList> TYPE = new Type<>(BSBEconomy.id("player_list"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayerList> CODEC = StreamCodec.composite(
                PlayerEntry.CODEC.apply(ByteBufCodecs.list()), PlayerList::players,
                PlayerList::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ShopSync(List<ShopEntry> entries) implements CustomPacketPayload {
        public static final Type<ShopSync> TYPE = new Type<>(BSBEconomy.id("shop_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ShopSync> CODEC = StreamCodec.composite(
                ShopEntry.CODEC.apply(ByteBufCodecs.list()), ShopSync::entries,
                ShopSync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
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

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record AchievementSync(List<String> unlocked) implements CustomPacketPayload {
        public static final Type<AchievementSync> TYPE = new Type<>(BSBEconomy.id("achievement_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AchievementSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AchievementSync::unlocked,
                AchievementSync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record Notify(String title, String message) implements CustomPacketPayload {
        public static final Type<Notify> TYPE = new Type<>(BSBEconomy.id("notify"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Notify> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Notify::title,
                ByteBufCodecs.STRING_UTF8, Notify::message,
                Notify::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ================= Client -> Server =================

    public record RequestSync() implements CustomPacketPayload {
        public static final RequestSync INSTANCE = new RequestSync();
        public static final Type<RequestSync> TYPE = new Type<>(BSBEconomy.id("request_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestSync> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PayRequest(UUID target, long amount) implements CustomPacketPayload {
        public static final Type<PayRequest> TYPE = new Type<>(BSBEconomy.id("pay_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PayRequest> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, PayRequest::target,
                ByteBufCodecs.VAR_LONG, PayRequest::amount,
                PayRequest::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record BuyRequest(String item, int amount) implements CustomPacketPayload {
        public static final Type<BuyRequest> TYPE = new Type<>(BSBEconomy.id("buy_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BuyRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, BuyRequest::item,
                ByteBufCodecs.VAR_INT, BuyRequest::amount,
                BuyRequest::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** amount = -1 bedeutet "alles verkaufen". */
    public record SellRequest(String item, int amount) implements CustomPacketPayload {
        public static final Type<SellRequest> TYPE = new Type<>(BSBEconomy.id("sell_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SellRequest> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, SellRequest::item,
                ByteBufCodecs.VAR_INT, SellRequest::amount,
                SellRequest::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ClaimDaily() implements CustomPacketPayload {
        public static final ClaimDaily INSTANCE = new ClaimDaily();
        public static final Type<ClaimDaily> TYPE = new Type<>(BSBEconomy.id("claim_daily"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ClaimDaily> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---- Soziales / TPA / Admin: Server -> Client

    public record SocialSync(List<FriendEntry> friends, List<PlayerEntry> ignored) implements CustomPacketPayload {
        public static final Type<SocialSync> TYPE = new Type<>(BSBEconomy.id("social_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SocialSync> CODEC = StreamCodec.composite(
                FriendEntry.CODEC.apply(ByteBufCodecs.list()), SocialSync::friends,
                PlayerEntry.CODEC.apply(ByteBufCodecs.list()), SocialSync::ignored,
                SocialSync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record RankSync(int rank) implements CustomPacketPayload {
        public static final Type<RankSync> TYPE = new Type<>(BSBEconomy.id("rank_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RankSync> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, RankSync::rank,
                RankSync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record AdminSync(List<PlayerEntry> admins) implements CustomPacketPayload {
        public static final Type<AdminSync> TYPE = new Type<>(BSBEconomy.id("admin_sync"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminSync> CODEC = StreamCodec.composite(
                PlayerEntry.CODEC.apply(ByteBufCodecs.list()), AdminSync::admins,
                AdminSync::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record DirectMessage(String from, String text) implements CustomPacketPayload {
        public static final Type<DirectMessage> TYPE = new Type<>(BSBEconomy.id("direct_message"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DirectMessage> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, DirectMessage::from,
                ByteBufCodecs.STRING_UTF8, DirectMessage::text,
                DirectMessage::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record TpaPopup(UUID from, String name, long ttlMs) implements CustomPacketPayload {
        public static final Type<TpaPopup> TYPE = new Type<>(BSBEconomy.id("tpa_popup"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TpaPopup> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TpaPopup::from,
                ByteBufCodecs.STRING_UTF8, TpaPopup::name,
                ByteBufCodecs.VAR_LONG, TpaPopup::ttlMs,
                TpaPopup::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---- Soziales / TPA / Admin: Client -> Server

    public record FriendAdd(UUID target) implements CustomPacketPayload {
        public static final Type<FriendAdd> TYPE = new Type<>(BSBEconomy.id("friend_add"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FriendAdd> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, FriendAdd::target,
                FriendAdd::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record FriendRemove(UUID target) implements CustomPacketPayload {
        public static final Type<FriendRemove> TYPE = new Type<>(BSBEconomy.id("friend_remove"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FriendRemove> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, FriendRemove::target,
                FriendRemove::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record IgnoreSet(UUID target, boolean ignore) implements CustomPacketPayload {
        public static final Type<IgnoreSet> TYPE = new Type<>(BSBEconomy.id("ignore_set"));
        public static final StreamCodec<RegistryFriendlyByteBuf, IgnoreSet> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, IgnoreSet::target,
                ByteBufCodecs.BOOL, IgnoreSet::ignore,
                IgnoreSet::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record SendDm(UUID target, String text) implements CustomPacketPayload {
        public static final Type<SendDm> TYPE = new Type<>(BSBEconomy.id("send_dm"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SendDm> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, SendDm::target,
                ByteBufCodecs.STRING_UTF8, SendDm::text,
                SendDm::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record TpaRequest(UUID target) implements CustomPacketPayload {
        public static final Type<TpaRequest> TYPE = new Type<>(BSBEconomy.id("tpa_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TpaRequest> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TpaRequest::target,
                TpaRequest::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record TpaRespond(UUID requester, boolean accept) implements CustomPacketPayload {
        public static final Type<TpaRespond> TYPE = new Type<>(BSBEconomy.id("tpa_respond"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TpaRespond> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, TpaRespond::requester,
                ByteBufCodecs.BOOL, TpaRespond::accept,
                TpaRespond::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record AdminMoney(UUID target, long delta) implements CustomPacketPayload {
        public static final Type<AdminMoney> TYPE = new Type<>(BSBEconomy.id("admin_money"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminMoney> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, AdminMoney::target,
                ByteBufCodecs.VAR_LONG, AdminMoney::delta,
                AdminMoney::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record AdminRole(UUID target, boolean admin) implements CustomPacketPayload {
        public static final Type<AdminRole> TYPE = new Type<>(BSBEconomy.id("admin_role"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminRole> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, AdminRole::target,
                ByteBufCodecs.BOOL, AdminRole::admin,
                AdminRole::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record AdminAnnounce(String text) implements CustomPacketPayload {
        public static final Type<AdminAnnounce> TYPE = new Type<>(BSBEconomy.id("admin_announce"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminAnnounce> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, AdminAnnounce::text,
                AdminAnnounce::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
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
    }
}
