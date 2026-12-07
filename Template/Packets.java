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

    public record ShopEntry(String item, long buy, long sell, String category) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ShopEntry> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, ShopEntry::item,
                ByteBufCodecs.VAR_LONG, ShopEntry::buy,
                ByteBufCodecs.VAR_LONG, ShopEntry::sell,
                ByteBufCodecs.STRING_UTF8, ShopEntry::category,
                ShopEntry::new);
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

    public static void registerTypes() {
        PayloadTypeRegistry.clientboundPlay().register(BalanceSync.TYPE, BalanceSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PlayerList.TYPE, PlayerList.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ShopSync.TYPE, ShopSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProgressSync.TYPE, ProgressSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AchievementSync.TYPE, AchievementSync.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Notify.TYPE, Notify.CODEC);

        PayloadTypeRegistry.serverboundPlay().register(RequestSync.TYPE, RequestSync.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PayRequest.TYPE, PayRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(BuyRequest.TYPE, BuyRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SellRequest.TYPE, SellRequest.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ClaimDaily.TYPE, ClaimDaily.CODEC);
    }
}
