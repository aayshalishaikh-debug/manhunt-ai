package com.manhuntai.ai;

import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.entity.ManhuntAgentEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.BowItem;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

public final class PvpCombatController {
    private final Random random = new Random();
    private int strafeDir = 1;
    private int strafeTimer = 20;
    private int wTapPauseTicks = 0;

    public void tickCombat(ManhuntAgentEntity hunter, ServerPlayerEntity target,
                           ManhuntConfig.DifficultyProfile profile,
                           BehaviorAdaptationTracker adaptation,
                           MovementAndClutchController movement,
                           ManhuntConfig cfg) {
        Vec3d aim = target.getEyePos();
        hunter.lookToward(aim, 28.0f);

        double dist = hunter.distanceTo(target);
        boolean targetBlocking = target.isBlocking();
        if (targetBlocking && cfg.advanced.behavioralAdaptation) {
            adaptation.recordShieldBlock();
        }

        // Update lateral strafe cadence
        strafeTimer--;
        if (strafeTimer <= 0) {
            strafeDir = -strafeDir;
            strafeTimer = Math.max(10, (int) (32 * (1.25 - profile.strafeFrequency)));
        }

        // Ranged bow / ender pearl skirmish
        if (dist > 6.5 && dist < 24.0) {
            if (hunter.countItem(Items.ARROW) > 0 && hunter.selectItem(s -> s.getItem() instanceof BowItem)) {
                Vec3d lead = target.getEyePos().add(target.getVelocity().multiply(6.0 * profile.bowLeadSkill));
                hunter.lookToward(lead, 24.0f);
                hunter.setCurrentHand(Hand.MAIN_HAND);
                if (hunter.getItemUseTime() >= 18) {
                    hunter.stopUsingItem();
                }
                hunter.applyMovementInput(0.15f, (float) (strafeDir * 0.7), false, false, false);
                return;
            }
            if (dist > 14.0 && hunter.getHealth() > 14.0f && hunter.selectItem(s -> s.isOf(Items.ENDER_PEARL))) {
                hunter.getMainHandStack().use(hunter.getEntityWorld(), hunter, Hand.MAIN_HAND);
                return;
            }
        }

        // Close-range melee
        if (dist <= 3.1) {
            float cooldown = hunter.getAttackCooldownProgress(0.5f);

            // Switch to axe against raised shield
            double disableChance = profile.shieldDisableSkill
                    + (cfg.advanced.behavioralAdaptation ? adaptation.getShieldDisableBonus() : 0.0);
            boolean useAxe = targetBlocking && random.nextDouble() < disableChance
                    && hunter.selectItem(s -> s.getItem() instanceof AxeItem);
            if (!useAxe) {
                selectBestMeleeWeapon(hunter);
            }

            // Raise shield while attack cooldown recovers
            boolean shouldBlock = cooldown < 0.7f
                    && hunter.getOffHandStack().isOf(Items.SHIELD)
                    && !hunter.getItemCooldownManager().isCoolingDown(hunter.getOffHandStack());
            if (shouldBlock) {
                hunter.setCurrentHand(Hand.OFF_HAND);
            } else if (hunter.isUsingItem()) {
                hunter.stopUsingItem();
            }

            // Crit-hop decision: jump just before cooldown finishes
            boolean wantsCritJump = hunter.isOnGround() && cooldown > 0.72f && cooldown < 0.92f
                    && random.nextDouble() < profile.critAttemptRate;

            // W-tap / S-tap sprint reset for extra knockback and combo spacing
            float forward = wTapPauseTicks > 0 ? -0.35f : (dist < 2.2 ? 0.0f : 0.85f);
            boolean sprint = wTapPauseTicks <= 0 && !shouldBlock;
            if (wTapPauseTicks > 0) wTapPauseTicks--;

            float strafe = (float) (strafeDir * profile.strafeFrequency * 0.85);
            hunter.applyMovementInput(forward, strafe, sprint, false, wantsCritJump);

            boolean isFallingCrit = !hunter.isOnGround() && hunter.getVelocity().y < -0.05;
            if (cooldown >= 0.95f && (!wantsCritJump || isFallingCrit || dist < 2.4)) {
                hunter.stopUsingItem();
                hunter.attack(target);
                hunter.swingHand(Hand.MAIN_HAND);
                if (random.nextDouble() < profile.wTapAccuracy) {
                    wTapPauseTicks = 3; // brief sprint-reset window
                    hunter.setSprinting(false);
                }
            }
            return;
        }

        // Approach with terrain-aware movement & bridging
        if (hunter.isUsingItem()) hunter.stopUsingItem();
        selectBestMeleeWeapon(hunter);
        movement.moveToward(hunter, target.getEntityPos(), true, true, cfg);
    }

    public void retreatAndHeal(ManhuntAgentEntity hunter, Vec3d threatPos,
                               MovementAndClutchController movement, ManhuntConfig cfg) {
        Vec3d away = hunter.getEntityPos().subtract(threatPos).normalize();
        Vec3d retreatTarget = hunter.getEntityPos().add(away.multiply(12.0));
        movement.moveToward(hunter, retreatTarget, false, true, cfg);

        boolean selected = hunter.selectItem(s -> s.isOf(Items.ENCHANTED_GOLDEN_APPLE))
                || hunter.selectItem(s -> s.isOf(Items.GOLDEN_APPLE))
                || hunter.selectItem(s -> s.isOf(Items.COOKED_BEEF) || s.isOf(Items.COOKED_PORKCHOP) || s.isOf(Items.BREAD));
        if (selected && !hunter.isUsingItem()) {
            hunter.setCurrentHand(Hand.MAIN_HAND);
        }
    }

    private void selectBestMeleeWeapon(ManhuntAgentEntity hunter) {
        if (hunter.selectItem(s -> s.isOf(Items.NETHERITE_SWORD))) return;
        if (hunter.selectItem(s -> s.isOf(Items.DIAMOND_SWORD))) return;
        if (hunter.selectItem(s -> s.isOf(Items.IRON_SWORD))) return;
        if (hunter.selectItem(s -> s.isOf(Items.STONE_SWORD))) return;
        if (hunter.selectItem(s -> s.isOf(Items.WOODEN_SWORD))) return;
        if (hunter.selectItem(s -> s.getItem() instanceof AxeItem)) return;
        hunter.selectItem(s -> s.isIn(ItemTags.SWORDS));
    }
}
