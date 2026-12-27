package com.manhuntai.ai;

import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.entity.ManhuntAgentEntity;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

/**
 * Handles player-like navigation, gap jumping, inventory-backed bridging, and fall clutches.
 * Strictly inspects PlayerInventory — never spawns infinite blocks or buckets.
 */
public final class MovementAndClutchController {
    private final Random random = new Random();

    /**
     * Inspects real inventory when falling >= 3.5 blocks or standing in lava and executes
     * the safest available clutch in priority order.
     */
    public boolean tryEmergencyClutch(ManhuntAgentEntity agent, ManhuntConfig.DifficultyProfile profile) {
        ServerWorld world = agent.getEntityWorld();
        BlockPos feet = agent.getBlockPos();
        boolean inLava = world.getBlockState(feet).isOf(Blocks.LAVA) || world.getBlockState(feet.down()).isOf(Blocks.LAVA);
        boolean dangerousFall = !agent.isOnGround() && agent.fallDistance >= 3.5f && agent.getVelocity().y < -0.42;

        if (!inLava && !dangerousFall) return false;

        // Only trigger when within 2 blocks of ground for realistic timing
        BlockPos below1 = feet.down();
        BlockPos below2 = feet.down(2);
        boolean nearImpact = !world.getBlockState(below1).isReplaceable() || !world.getBlockState(below2).isReplaceable() || inLava;
        if (!nearImpact) return false;

        if (random.nextDouble() > profile.clutchSuccessRate) {
            return false; // Missed clutch timing based on difficulty profile
        }

        agent.lookToward(Vec3d.ofBottomCenter(below1), 90.0f);

        // 1. Water bucket clutch
        if (agent.selectItem(s -> s.isOf(Items.WATER_BUCKET))) {
            world.setBlockState(feet, Blocks.WATER.getDefaultState());
            agent.getInventory().setStack(agent.getInventory().getSelectedSlot(), Items.BUCKET.getDefaultStack());
            agent.fallDistance = 0f;
            agent.swingHand(Hand.MAIN_HAND);
            return true;
        }
        // 2. Powder snow bucket clutch
        if (agent.selectItem(s -> s.isOf(Items.POWDER_SNOW_BUCKET))) {
            world.setBlockState(feet, Blocks.POWDER_SNOW.getDefaultState());
            agent.getInventory().setStack(agent.getInventory().getSelectedSlot(), Items.BUCKET.getDefaultStack());
            agent.fallDistance = 0f;
            return true;
        }
        // 3. Cobweb clutch
        if (agent.placeSpecificBlock(feet, Items.COBWEB, Blocks.COBWEB.getDefaultState())) {
            agent.fallDistance = 0f;
            return true;
        }
        // 4. Slime block clutch
        if (agent.placeSpecificBlock(below1, Items.SLIME_BLOCK, Blocks.SLIME_BLOCK.getDefaultState())) {
            agent.fallDistance = 0f;
            return true;
        }
        // 5. Hay bale (80% fall damage reduction)
        if (agent.placeSpecificBlock(below1, Items.HAY_BLOCK, Blocks.HAY_BLOCK.getDefaultState())) {
            agent.fallDistance *= 0.2f;
            return true;
        }
        // 6. Generic block clutch
        if (agent.placeBlockFromInventory(below1)) {
            return true;
        }
        // 7. Ender pearl save
        if (agent.selectItem(s -> s.isOf(Items.ENDER_PEARL))) {
            agent.getMainHandStack().use(world, agent, Hand.MAIN_HAND);
            return true;
        }
        return false;
    }

    public void moveToward(ManhuntAgentEntity agent, Vec3d target, boolean sprint, boolean allowBridge, ManhuntConfig cfg) {
        ServerWorld world = agent.getEntityWorld();
        agent.lookToward(new Vec3d(target.x, agent.getEyeY(), target.z), 22.0f);

        Vec3d dir = new Vec3d(target.x - agent.getX(), 0, target.z - agent.getZ());
        if (dir.lengthSquared() < 0.04) {
            agent.applyMovementInput(0, 0, false, false, false);
            return;
        }
        dir = dir.normalize();

        BlockPos ahead = BlockPos.ofFloored(agent.getX() + dir.x * 1.1, agent.getY(), agent.getZ() + dir.z * 1.1);
        boolean wallAhead = !world.getBlockState(ahead).isReplaceable();
        boolean headClear = world.getBlockState(ahead.up()).isReplaceable();
        boolean dropAhead = world.getBlockState(ahead.down()).isReplaceable() && world.getBlockState(ahead.down(2)).isReplaceable();
        boolean lavaAhead = world.getBlockState(ahead.down()).isOf(Blocks.LAVA) || world.getBlockState(ahead).isOf(Blocks.LAVA);

        boolean jump = wallAhead && headClear;
        boolean sneak = false;

        // Safe / speed bridging across gaps or lava using owned blocks
        if ((dropAhead || lavaAhead) && allowBridge) {
            if (agent.hasAnyBuildingBlock()) {
                sneak = true;
                agent.placeBlockFromInventory(ahead.down());
            } else {
                // No blocks: jump 1-2 block gap if safe, otherwise halt/sneak
                BlockPos farLand = ahead.add((int) Math.round(dir.x), -1, (int) Math.round(dir.z));
                if (!lavaAhead && !world.getBlockState(farLand).isReplaceable()) {
                    jump = true;
                } else {
                    sneak = true;
                    sprint = false;
                }
            }
        }

        // Pillar up if target is noticeably higher and wall blocks both feet & head
        if (wallAhead && !headClear && target.y > agent.getY() + 1.8 && agent.hasAnyBuildingBlock()) {
            BlockPos feet = agent.getBlockPos();
            if (agent.isOnGround()) {
                agent.jump();
                agent.placeBlockFromInventory(feet);
            }
        }

        agent.applyMovementInput(1.0f, 0.0f, sprint && !sneak, sneak, jump);
    }
}
