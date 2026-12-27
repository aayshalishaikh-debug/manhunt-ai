package com.manhuntai.entity;

import com.manhuntai.ai.HunterBrain;
import com.manhuntai.ai.SpeedrunnerBrain;
import com.manhuntai.ai.TeamCoordinator;
import com.manhuntai.config.ManhuntConfig;
import com.mojang.authlib.GameProfile;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.common.SyncedClientOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConnectedClientData;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.util.UUID;
import java.util.function.Predicate;

public class ManhuntAgentEntity extends ServerPlayerEntity {
    private final boolean speedrunner;
    private boolean activated = false;
    private TeamCoordinator.HunterRole role = TeamCoordinator.HunterRole.AGGRESSOR;
    private final HunterBrain hunterBrain = new HunterBrain();
    private final SpeedrunnerBrain speedrunnerBrain = new SpeedrunnerBrain();

    public ManhuntAgentEntity(MinecraftServer server, ServerWorld world, GameProfile profile,
                              SyncedClientOptions options, boolean speedrunner) {
        super(server, world, profile, options);
        this.speedrunner = speedrunner;
    }

    public static ManhuntAgentEntity spawn(ServerWorld world, String name, BlockPos pos,
                                           boolean isSpeedrunner, ManhuntConfig cfg) {
        MinecraftServer server = world.getServer();
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        SyncedClientOptions options = SyncedClientOptions.createDefault();
        ManhuntAgentEntity agent = new ManhuntAgentEntity(server, world, profile, options, isSpeedrunner);
        agent.networkHandler = new FakePlayerConnection(server, agent, ConnectedClientData.createDefault(profile, false));
        agent.changeGameMode(GameMode.SURVIVAL);
        agent.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        agent.getInventory().clear();

        if (!isSpeedrunner && !cfg.advanced.strictSurvivalProgression) {
            applyOptionalPreset(agent, cfg.hunters.equipmentPreset);
        }

        world.spawnEntity(agent);
        return agent;
    }

    private static void applyOptionalPreset(ManhuntAgentEntity agent, ManhuntConfig.EquipmentPreset preset) {
        switch (preset) {
            case EMPTY_SURVIVAL -> { /* Strict empty inventory */ }
            case WOODEN_STARTER -> {
                agent.getInventory().insertStack(new ItemStack(Items.WOODEN_SWORD));
                agent.getInventory().insertStack(new ItemStack(Items.WOODEN_AXE));
                agent.getInventory().insertStack(new ItemStack(Items.WOODEN_PICKAXE));
                agent.getInventory().insertStack(new ItemStack(Items.COOKED_PORKCHOP, 4));
            }
            case IRON_KIT -> {
                agent.getInventory().insertStack(new ItemStack(Items.IRON_SWORD));
                agent.getInventory().insertStack(new ItemStack(Items.IRON_AXE));
                agent.getInventory().insertStack(new ItemStack(Items.SHIELD));
                agent.getInventory().insertStack(new ItemStack(Items.WATER_BUCKET));
                agent.getInventory().insertStack(new ItemStack(Items.COBBLESTONE, 32));
                agent.getInventory().insertStack(new ItemStack(Items.COOKED_BEEF, 16));
                agent.getInventory().insertStack(new ItemStack(Items.IRON_CHESTPLATE));
                agent.getInventory().insertStack(new ItemStack(Items.IRON_LEGGINGS));
                agent.getInventory().insertStack(new ItemStack(Items.IRON_HELMET));
                agent.getInventory().insertStack(new ItemStack(Items.IRON_BOOTS));
            }
            case DIAMOND_PVP_KIT -> {
                agent.getInventory().insertStack(new ItemStack(Items.DIAMOND_SWORD));
                agent.getInventory().insertStack(new ItemStack(Items.DIAMOND_AXE));
                agent.getInventory().insertStack(new ItemStack(Items.SHIELD));
                agent.getInventory().insertStack(new ItemStack(Items.BOW));
                agent.getInventory().insertStack(new ItemStack(Items.ARROW, 16));
                agent.getInventory().insertStack(new ItemStack(Items.WATER_BUCKET));
                agent.getInventory().insertStack(new ItemStack(Items.GOLDEN_APPLE, 4));
                agent.getInventory().insertStack(new ItemStack(Items.ENDER_PEARL, 2));
                agent.getInventory().insertStack(new ItemStack(Items.COBBLESTONE, 64));
                agent.getInventory().insertStack(new ItemStack(Items.DIAMOND_HELMET));
                agent.getInventory().insertStack(new ItemStack(Items.DIAMOND_CHESTPLATE));
                agent.getInventory().insertStack(new ItemStack(Items.DIAMOND_LEGGINGS));
                agent.getInventory().insertStack(new ItemStack(Items.DIAMOND_BOOTS));
            }
            case CUSTOM_LOADOUT -> { /* Handled by customLoadout fields if extended */ }
        }
    }

    public boolean isSpeedrunner() {
        return speedrunner;
    }

    public boolean isActivated() {
        return activated;
    }

    public void setActivated(boolean activated) {
        this.activated = activated;
    }

    public TeamCoordinator.HunterRole getRole() {
        return role;
    }

    public void setRole(TeamCoordinator.HunterRole role) {
        this.role = role;
    }

    public void tickAgentAI(MinecraftServer server, ServerPlayerEntity speedrunnerTarget,
                            ManhuntConfig cfg, TeamCoordinator coordinator) {
        if (!activated && !speedrunner) {
            setVelocity(Vec3d.ZERO);
            return;
        }
        if (this.speedrunner) {
            speedrunnerBrain.tick(this, server, cfg, coordinator);
        } else {
            hunterBrain.tick(this, speedrunnerTarget, cfg, coordinator);
        }
    }

    /** Smooth player-like yaw and pitch interpolation toward a world point. */
    public void lookToward(Vec3d target, float maxTurnDeg) {
        Vec3d eye = this.getEyePos();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float desiredYaw = (float) (MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float desiredPitch = (float) -(MathHelper.atan2(dy, horiz) * (180.0 / Math.PI));
        float newYaw = MathHelper.stepUnwrappedAngleTowards(this.getYaw(), desiredYaw, maxTurnDeg);
        float newPitch = MathHelper.clamp(MathHelper.stepUnwrappedAngleTowards(this.getPitch(), desiredPitch, maxTurnDeg), -90f, 90f);
        this.setYaw(newYaw);
        this.setHeadYaw(newYaw);
        this.setPitch(newPitch);
    }

    /** Applies player-like forward/strafe input vector respecting sprint and sneaking. */
    public void applyMovementInput(float forward, float sideways, boolean sprint, boolean sneak, boolean jump) {
        this.setSprinting(sprint && forward > 0.2f && !sneak && this.getHungerManager().getFoodLevel() > 6);
        this.setSneaking(sneak);
        this.forwardSpeed = forward;
        this.sidewaysSpeed = sideways;
        if (jump && this.isOnGround()) {
            this.jump();
        }
        double speed = this.isSprinting() ? 0.28 : (sneak ? 0.08 : 0.21);
        float yawRad = (float) Math.toRadians(this.getYaw());
        double mx = (-MathHelper.sin(yawRad) * forward + MathHelper.cos(yawRad) * sideways) * speed;
        double mz = (MathHelper.cos(yawRad) * forward + MathHelper.sin(yawRad) * sideways) * speed;
        Vec3d cur = this.getVelocity();
        this.setVelocity(MathHelper.lerp(0.35, cur.x, mx), cur.y, MathHelper.lerp(0.35, cur.z, mz));
        this.velocityDirty = true;
    }

    /** Selects the first hotbar slot matching predicate; pulls from main inventory if needed. */
    public boolean selectItem(Predicate<ItemStack> predicate) {
        for (int i = 0; i < 9; i++) {
            if (predicate.test(this.getInventory().getStack(i))) {
                this.getInventory().setSelectedSlot(i);
                return true;
            }
        }
        for (int i = 9; i < 36; i++) {
            ItemStack stack = this.getInventory().getStack(i);
            if (predicate.test(stack)) {
                ItemStack prev = this.getInventory().getStack(0);
                this.getInventory().setStack(0, stack);
                this.getInventory().setStack(i, prev);
                this.getInventory().setSelectedSlot(0);
                return true;
            }
        }
        return false;
    }

    public int countItem(Item item) {
        int total = 0;
        for (int i = 0; i < this.getInventory().size(); i++) {
            ItemStack s = this.getInventory().getStack(i);
            if (s.isOf(item)) total += s.getCount();
        }
        return total;
    }

    public boolean consumeItem(Item item, int amount) {
        if (countItem(item) < amount) return false;
        int remaining = amount;
        for (int i = 0; i < this.getInventory().size() && remaining > 0; i++) {
            ItemStack s = this.getInventory().getStack(i);
            if (s.isOf(item)) {
                int take = Math.min(remaining, s.getCount());
                s.decrement(take);
                remaining -= take;
            }
        }
        return true;
    }

    /** Places a solid block strictly from the agent's real inventory. Never conjures blocks. */
    public boolean placeBlockFromInventory(BlockPos pos) {
        ServerWorld world = this.getEntityWorld();
        if (!world.getBlockState(pos).isReplaceable()) return false;
        for (int i = 0; i < this.getInventory().size(); i++) {
            ItemStack stack = this.getInventory().getStack(i);
            if (!stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem) {
                Block block = blockItem.getBlock();
                BlockState state = block.getDefaultState();
                if (state.isSolidBlock(world, pos)) {
                    world.setBlockState(pos, state, Block.NOTIFY_ALL);
                    stack.decrement(1);
                    this.swingHand(Hand.MAIN_HAND);
                    return true;
                }
            }
        }
        return false;
    }

    public boolean placeSpecificBlock(BlockPos pos, Item item, BlockState state) {
        ServerWorld world = this.getEntityWorld();
        if (!world.getBlockState(pos).isReplaceable()) return false;
        if (!consumeItem(item, 1)) return false;
        world.setBlockState(pos, state, Block.NOTIFY_ALL);
        this.swingHand(Hand.MAIN_HAND);
        return true;
    }

    public boolean hasAnyBuildingBlock() {
        for (int i = 0; i < this.getInventory().size(); i++) {
            ItemStack s = this.getInventory().getStack(i);
            if (!s.isEmpty() && s.getItem() instanceof BlockItem bi
                    && bi.getBlock().getDefaultState().isOpaque()) {
                return true;
            }
        }
        return false;
    }
}
