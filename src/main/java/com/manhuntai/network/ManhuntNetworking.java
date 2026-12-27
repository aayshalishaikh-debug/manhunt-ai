package com.manhuntai.network;

import com.manhuntai.ManhuntMod;
import com.manhuntai.config.ConfigManager;
import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.game.ManhuntManager;
import com.manhuntai.util.ManhuntPermissions;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;

public final class ManhuntNetworking {
    private ManhuntNetworking() {}

    public record OpenGuiS2CPayload(String configJson, boolean matchActive) implements CustomPayload {
        public static final Id<OpenGuiS2CPayload> ID = new Id<>(ManhuntMod.id("open_gui"));
        public static final PacketCodec<RegistryByteBuf, OpenGuiS2CPayload> CODEC = PacketCodec.tuple(
                PacketCodecs.STRING, OpenGuiS2CPayload::configJson,
                PacketCodecs.BOOLEAN, OpenGuiS2CPayload::matchActive,
                OpenGuiS2CPayload::new
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record UpdateConfigC2SPayload(String configJson) implements CustomPayload {
        public static final Id<UpdateConfigC2SPayload> ID = new Id<>(ManhuntMod.id("update_config"));
        public static final PacketCodec<RegistryByteBuf, UpdateConfigC2SPayload> CODEC = PacketCodec.tuple(
                PacketCodecs.STRING, UpdateConfigC2SPayload::configJson,
                UpdateConfigC2SPayload::new
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public record ManhuntActionC2SPayload(String action) implements CustomPayload {
        public static final Id<ManhuntActionC2SPayload> ID = new Id<>(ManhuntMod.id("action"));
        public static final PacketCodec<RegistryByteBuf, ManhuntActionC2SPayload> CODEC = PacketCodec.tuple(
                PacketCodecs.STRING, ManhuntActionC2SPayload::action,
                ManhuntActionC2SPayload::new
        );

        @Override
        public Id<? extends CustomPayload> getId() {
            return ID;
        }
    }

    public static void registerPayloads() {
        PayloadTypeRegistry.playS2C().register(OpenGuiS2CPayload.ID, OpenGuiS2CPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(UpdateConfigC2SPayload.ID, UpdateConfigC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ManhuntActionC2SPayload.ID, ManhuntActionC2SPayload.CODEC);
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(UpdateConfigC2SPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            if (!ManhuntPermissions.isOperator(player.getPermissions())) return;
            context.server().execute(() -> {
                try {
                    ManhuntConfig updated = ConfigManager.fromJson(payload.configJson());
                    ConfigManager.set(updated);
                } catch (Exception e) {
                    ManhuntMod.LOGGER.warn("Rejected malformed Manhunt config from {}", player.getName().getString());
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(ManhuntActionC2SPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            if (!ManhuntPermissions.isOperator(player.getPermissions())) return;
            context.server().execute(() -> {
                ManhuntManager manager = ManhuntManager.getInstance();
                if ("start".equals(payload.action())) {
                    manager.start(context.server(), player);
                } else if ("stop".equals(payload.action())) {
                    manager.stop(context.server(), true);
                }
            });
        });
    }

    public static void sendOpenGui(ServerPlayerEntity player) {
        if (!ServerPlayNetworking.canSend(player, OpenGuiS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new OpenGuiS2CPayload(
                ConfigManager.toJson(ConfigManager.get()),
                ManhuntManager.getInstance().isRunning()
        ));
    }
}
