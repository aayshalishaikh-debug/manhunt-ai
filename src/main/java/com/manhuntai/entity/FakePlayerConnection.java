package com.manhuntai.entity;

import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Lightweight network handler allowing ServerPlayerEntity agents to tick on the server
 * with full player physics, PlayerInventory, hunger, and combat cooldowns without an open socket.
 *
 * NOTE: Verify exact ServerPlayNetworkHandler and ClientConnection constructor signatures
 * against your local Minecraft 1.21.11 Yarn build when running `gradle compileJava`.
 */
public final class FakePlayerConnection extends ServerPlayNetworkHandler {
    private static final class DummyConnection extends ClientConnection {
        DummyConnection() {
            super(NetworkSide.SERVERBOUND);
        }

        @Override
        public boolean isOpen() {
            return true;
        }
    }

    public FakePlayerConnection(MinecraftServer server, ServerPlayerEntity player, ConnectedClientData clientData) {
        super(server, new DummyConnection(), player, clientData);
    }

    @Override
    public void sendPacket(Packet<?> packet) {
        // Discarded for server-controlled agents
    }
}
