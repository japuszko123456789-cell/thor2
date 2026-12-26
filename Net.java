package com.thormod.network;

import com.thormod.ThorMod;
import com.thormod.client.ClientHandlers;
import com.thormod.client.DeadpoolClient;
import com.thormod.combat.AbilityManager;
import com.thormod.combat.Phase;
import com.thormod.item.WeaponType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

public final class Net {
    private static final String VERSION = "3";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ThorMod.id("main"), () -> VERSION, VERSION::equals, VERSION::equals);

    public record Request(AbilityManager.Action action) {
        void write(FriendlyByteBuf b) {
            b.writeEnum(action);
        }

        static Request read(FriendlyByteBuf b) {
            return new Request(b.readEnum(AbilityManager.Action.class));
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                ServerPlayer sender = ctx.get().getSender();
                if (sender != null) AbilityManager.request(sender, action);
            });
            ctx.get().setPacketHandled(true);
        }
    }

    public record PhaseSync(int entityId, Phase phase, WeaponType weapon) {
        void write(FriendlyByteBuf b) {
            b.writeVarInt(entityId);
            b.writeEnum(phase);
            b.writeEnum(weapon);
        }

        static PhaseSync read(FriendlyByteBuf b) {
            return new PhaseSync(b.readVarInt(), b.readEnum(Phase.class), b.readEnum(WeaponType.class));
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.phase(this)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Cooldown(String ability, int ticks) {
        void write(FriendlyByteBuf b) {
            b.writeUtf(ability, 16);
            b.writeVarInt(ticks);
        }

        static Cooldown read(FriendlyByteBuf b) {
            return new Cooldown(b.readUtf(16), b.readVarInt());
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.cooldown(this)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Deadpool(int entityId, boolean powers, int injury, int left, int total, boolean fresh,
                           float dirX, float dirZ) {
        void write(FriendlyByteBuf b) {
            b.writeVarInt(entityId);
            b.writeBoolean(powers);
            b.writeVarInt(injury);
            b.writeVarInt(left);
            b.writeVarInt(total);
            b.writeBoolean(fresh);
            b.writeFloat(dirX);
            b.writeFloat(dirZ);
        }

        static Deadpool read(FriendlyByteBuf b) {
            return new Deadpool(b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readBoolean(), b.readFloat(), b.readFloat());
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> DeadpoolClient.sync(this)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record ArrowOut(int entityId) {
        void write(FriendlyByteBuf b) {
            b.writeVarInt(entityId);
        }

        static ArrowOut read(FriendlyByteBuf b) {
            return new ArrowOut(b.readVarInt());
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> DeadpoolClient.arrowOut(entityId)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Effect(EffectType type, WeaponType weapon, int sourceId, Vec3 pos, float radius, int[] targets) {
        void write(FriendlyByteBuf b) {
            b.writeEnum(type);
            b.writeEnum(weapon);
            b.writeVarInt(sourceId);
            b.writeDouble(pos.x);
            b.writeDouble(pos.y);
            b.writeDouble(pos.z);
            b.writeFloat(radius);
            b.writeVarIntArray(targets);
        }

        static Effect read(FriendlyByteBuf b) {
            return new Effect(b.readEnum(EffectType.class), b.readEnum(WeaponType.class), b.readVarInt(),
                    new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), b.readFloat(), b.readVarIntArray(64));
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.effect(this)));
            ctx.get().setPacketHandled(true);
        }
    }

    public static void register() {
        CHANNEL.registerMessage(0, Request.class, Request::write, Request::read, Request::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1, PhaseSync.class, PhaseSync::write, PhaseSync::read, PhaseSync::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, Effect.class, Effect::write, Effect::read, Effect::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, Deadpool.class, Deadpool::write, Deadpool::read, Deadpool::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5, ArrowOut.class, ArrowOut::write, ArrowOut::read, ArrowOut::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, Cooldown.class, Cooldown::write, Cooldown::read, Cooldown::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    public static void deadpool(ServerPlayer p, Deadpool message) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), message);
    }

    public static void deadpoolTo(ServerPlayer viewer, Deadpool message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), message);
    }

    public static void arrowOut(ServerPlayer p) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), new ArrowOut(p.getId()));
    }

    public static void cooldown(ServerPlayer p, String ability, int ticks) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new Cooldown(ability, ticks));
    }

    public static void send(AbilityManager.Action action) {
        CHANNEL.sendToServer(new Request(action));
    }

    public static void phase(ServerPlayer p, Phase phase, WeaponType weapon) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p),
                new PhaseSync(p.getId(), phase, weapon));
    }

    public static void phaseTo(ServerPlayer viewer, ServerPlayer subject, Phase phase, WeaponType weapon) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer),
                new PhaseSync(subject.getId(), phase, weapon));
    }

    public static void effect(ServerPlayer source, EffectType type, WeaponType weapon, Vec3 pos,
                              float radius, int... targets) {
        CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                        pos.x, pos.y, pos.z, 96, source.level().dimension())),
                new Effect(type, weapon, source.getId(), pos, radius, targets));
    }
}
