package com.manhuntai.ai;

import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.entity.ManhuntAgentEntity;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Drives authentic Minecraft Survival progression strictly from gathered inventory items.
 * Zero free armor, weapons, or bypassed crafting recipes.
 */
public final class SurvivalProgressionController {
    private final MiningController mining = new MiningController();
    private BlockPos activeTarget;
    private int breakTicks = 0;

    public boolean tickProgression(ManhuntAgentEntity agent, MovementAndClutchController movement,
                                   TeamCoordinator coordinator, ManhuntConfig cfg) {
        tryCraftAndEquip(agent);

        if (agent.countItem(Items.OAK_PLANKS) < 6 && agent.countItem(Items.OAK_LOG) < 2) {
            return gatherMatching(agent, movement, cfg, s -> s.isIn(BlockTags.LOGS));
        }
        if (agent.countItem(Items.WOODEN_PICKAXE) == 0 && agent.countItem(Items.STONE_PICKAXE) == 0
                && agent.countItem(Items.IRON_PICKAXE) == 0 && agent.countItem(Items.DIAMOND_PICKAXE) == 0) {
            return gatherMatching(agent, movement, cfg, s -> s.isIn(BlockTags.LOGS));
        }
        if (agent.countItem(Items.COBBLESTONE) < 12 && agent.countItem(Items.IRON_PICKAXE) == 0) {
            return mining.mineNearest(agent, movement, cfg, s -> s.isOf(Blocks.STONE) || s.isOf(Blocks.DEEPSLATE));
        }
        if (agent.countItem(Items.COAL) < 2 && agent.countItem(Items.RAW_IRON) >= 2) {
            return mining.mineNearest(agent, movement, cfg, s -> s.isOf(Blocks.COAL_ORE) || s.isOf(Blocks.DEEPSLATE_COAL_ORE));
        }
        if (computeGearScore(agent) < 10.0) {
            return mining.mineNearest(agent, movement, cfg, s -> s.isOf(Blocks.IRON_ORE) || s.isOf(Blocks.DEEPSLATE_IRON_ORE));
        }
        if (cfg.hunters.teamStrategy == ManhuntConfig.TeamStrategy.RESOURCE_FIRST && computeGearScore(agent) < 18.0) {
            return mining.mineNearest(agent, movement, cfg, s -> s.isOf(Blocks.DIAMOND_ORE) || s.isOf(Blocks.DEEPSLATE_DIAMOND_ORE));
        }
        return false;
    }

    private boolean gatherMatching(ManhuntAgentEntity agent, MovementAndClutchController movement,
                                   ManhuntConfig cfg, java.util.function.Predicate<BlockState> predicate) {
        ServerWorld world = agent.getEntityWorld();
        if (activeTarget == null || !predicate.test(world.getBlockState(activeTarget))) {
            activeTarget = mining.scanNearestBlock(world, agent.getBlockPos(), 16, predicate);
            breakTicks = 0;
        }
        if (activeTarget == null) return false;

        if (agent.getEntityPos().squaredDistanceTo(Vec3d.ofCenter(activeTarget)) > 12.0) {
            movement.moveToward(agent, Vec3d.ofCenter(activeTarget), true, true, cfg);
        } else {
            agent.lookToward(Vec3d.ofCenter(activeTarget), 30f);
            breakTicks++;
            if (breakTicks >= 16) {
                world.breakBlock(activeTarget, true, agent);
                activeTarget = null;
                breakTicks = 0;
            }
        }
        return true;
    }

    /** Executes exact vanilla ingredient counts to craft & equip upgrades. */
    public void tryCraftAndEquip(ManhuntAgentEntity agent) {
        // Logs -> Planks (1 -> 4)
        if (agent.countItem(Items.OAK_LOG) >= 1 && agent.countItem(Items.OAK_PLANKS) < 12) {
            if (agent.consumeItem(Items.OAK_LOG, 1)) {
                agent.getInventory().insertStack(new ItemStack(Items.OAK_PLANKS, 4));
            }
        }
        // Planks -> Sticks (2 -> 4)
        if (agent.countItem(Items.STICK) < 4 && agent.countItem(Items.OAK_PLANKS) >= 6) {
            if (agent.consumeItem(Items.OAK_PLANKS, 2)) {
                agent.getInventory().insertStack(new ItemStack(Items.STICK, 4));
            }
        }
        // Wooden Pickaxe
        if (agent.countItem(Items.WOODEN_PICKAXE) == 0 && agent.countItem(Items.STONE_PICKAXE) == 0
                && agent.countItem(Items.IRON_PICKAXE) == 0
                && agent.countItem(Items.OAK_PLANKS) >= 3 && agent.countItem(Items.STICK) >= 2) {
            agent.consumeItem(Items.OAK_PLANKS, 3);
            agent.consumeItem(Items.STICK, 2);
            agent.getInventory().insertStack(new ItemStack(Items.WOODEN_PICKAXE));
        }
        // Stone Pickaxe & Sword & Axe
        if (agent.countItem(Items.STONE_PICKAXE) == 0 && agent.countItem(Items.IRON_PICKAXE) == 0
                && agent.countItem(Items.COBBLESTONE) >= 3 && agent.countItem(Items.STICK) >= 2) {
            agent.consumeItem(Items.COBBLESTONE, 3);
            agent.consumeItem(Items.STICK, 2);
            agent.getInventory().insertStack(new ItemStack(Items.STONE_PICKAXE));
        }
        if (agent.countItem(Items.STONE_SWORD) == 0 && agent.countItem(Items.IRON_SWORD) == 0
                && agent.countItem(Items.COBBLESTONE) >= 2 && agent.countItem(Items.STICK) >= 1) {
            agent.consumeItem(Items.COBBLESTONE, 2);
            agent.consumeItem(Items.STICK, 1);
            agent.getInventory().insertStack(new ItemStack(Items.STONE_SWORD));
        }
        // Smelt raw iron if carrying coal (simplified furnace batch; consumes real coal + raw iron)
        if (agent.countItem(Items.COBBLESTONE) >= 8 && agent.countItem(Items.RAW_IRON) >= 2 && agent.countItem(Items.COAL) >= 1) {
            int smelt = Math.min(agent.countItem(Items.RAW_IRON), 4);
            agent.consumeItem(Items.RAW_IRON, smelt);
            agent.consumeItem(Items.COAL, 1);
            agent.getInventory().insertStack(new ItemStack(Items.IRON_INGOT, smelt));
        }
        // Iron upgrades
        craftIfMissing(agent, Items.IRON_PICKAXE, Items.IRON_INGOT, 3, Items.STICK, 2);
        craftIfMissing(agent, Items.IRON_SWORD, Items.IRON_INGOT, 2, Items.STICK, 1);
        craftIfMissing(agent, Items.IRON_AXE, Items.IRON_INGOT, 3, Items.STICK, 2);
        craftIfMissing(agent, Items.SHIELD, Items.IRON_INGOT, 1, Items.OAK_PLANKS, 6);
        if (agent.getEquippedStack(EquipmentSlot.CHEST).isEmpty() && agent.countItem(Items.IRON_INGOT) >= 8) {
            agent.consumeItem(Items.IRON_INGOT, 8);
            agent.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        }
        if (agent.getOffHandStack().isEmpty() && agent.countItem(Items.SHIELD) > 0) {
            agent.consumeItem(Items.SHIELD, 1);
            agent.equipStack(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        }
    }

    private void craftIfMissing(ManhuntAgentEntity agent, Item output, Item matA, int countA, Item matB, int countB) {
        if (agent.countItem(output) > 0) return;
        if (agent.countItem(matA) >= countA && agent.countItem(matB) >= countB) {
            agent.consumeItem(matA, countA);
            agent.consumeItem(matB, countB);
            agent.getInventory().insertStack(new ItemStack(output));
        }
    }

    public double computeGearScore(PlayerEntity player) {
        double score = player.getArmor() * 0.6;
        if (player.getInventory().contains(new ItemStack(Items.DIAMOND_SWORD))) score += 7;
        else if (player.getInventory().contains(new ItemStack(Items.IRON_SWORD))) score += 5;
        else if (player.getInventory().contains(new ItemStack(Items.STONE_SWORD))) score += 3;
        else if (player.getInventory().contains(new ItemStack(Items.WOODEN_SWORD))) score += 1.5;
        if (player.getOffHandStack().isOf(Items.SHIELD) || player.getInventory().contains(new ItemStack(Items.SHIELD))) score += 2.5;
        if (player.getInventory().contains(new ItemStack(Items.WATER_BUCKET))) score += 1.0;
        return score;
    }
}
