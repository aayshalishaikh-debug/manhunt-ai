package com.manhuntai.ai;

import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.entity.ManhuntAgentEntity;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.function.Predicate;

public final class MiningController {
    private BlockPos targetOre;
    private int progressTicks;

    public boolean mineNearest(ManhuntAgentEntity agent, MovementAndClutchController movement,
                               ManhuntConfig cfg, Predicate<BlockState> predicate) {
        ServerWorld world = agent.getEntityWorld();
        if (targetOre == null || !predicate.test(world.getBlockState(targetOre))) {
            targetOre = scanNearestBlock(world, agent.getBlockPos(), 18, predicate);
            progressTicks = 0;
        }
        if (targetOre == null) return false;

        // Place torch if underground and dark
        if (world.getLightLevel(agent.getBlockPos()) < 5 && agent.countItem(Items.TORCH) > 0) {
            agent.placeSpecificBlock(agent.getBlockPos(), Items.TORCH, Blocks.TORCH.getDefaultState());
        }

        if (agent.getEntityPos().squaredDistanceTo(Vec3d.ofCenter(targetOre)) > 12.0) {
            movement.moveToward(agent, Vec3d.ofCenter(targetOre), true, true, cfg);
            return true;
        }

        agent.selectItem(s -> s.isIn(ItemTags.PICKAXES));
        agent.lookToward(Vec3d.ofCenter(targetOre), 30f);
        progressTicks++;
        if (progressTicks >= 20) {
            world.breakBlock(targetOre, true, agent);
            targetOre = null;
            progressTicks = 0;
        }
        return true;
    }

    public BlockPos scanNearestBlock(ServerWorld world, BlockPos origin, int radius, Predicate<BlockState> predicate) {
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dy = -6; dy <= 6; dy++) {
            for (int dx = -radius; dx <= radius; dx += 2) {
                for (int dz = -radius; dz <= radius; dz += 2) {
                    BlockPos pos = origin.add(dx, dy, dz);
                    if (predicate.test(world.getBlockState(pos)) && !isAdjacentToLava(world, pos)) {
                        double d2 = pos.getSquaredDistance(origin);
                        if (d2 < bestDistSq) {
                            bestDistSq = d2;
                            best = pos.toImmutable();
                        }
                    }
                }
            }
        }
        return best;
    }

    private boolean isAdjacentToLava(ServerWorld world, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            if (world.getBlockState(pos.offset(dir)).isOf(Blocks.LAVA)) {
                return true;
            }
        }
        return false;
    }
}
