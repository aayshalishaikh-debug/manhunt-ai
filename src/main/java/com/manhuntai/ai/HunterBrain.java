package com.manhuntai.ai;

import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.entity.ManhuntAgentEntity;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

public final class HunterBrain {
    public enum State {
        CLUTCH,
        RETREAT_HEAL,
        COMBAT,
        SURVIVAL_GATHER,
        TRACK,
        FLANK
    }

    private State state = State.SURVIVAL_GATHER;
    private final PvpCombatController combat = new PvpCombatController();
    private final MovementAndClutchController movement = new MovementAndClutchController();
    private final SurvivalProgressionController progression = new SurvivalProgressionController();

    public void tick(ManhuntAgentEntity hunter, ServerPlayerEntity runner,
                     ManhuntConfig cfg, TeamCoordinator coordinator) {
        ManhuntConfig.DifficultyProfile profile = cfg.resolveProfile();

        // 1. Highest priority: survival clutch while falling or in lava
        if (movement.tryEmergencyClutch(hunter, profile)) {
            state = State.CLUTCH;
            return;
        }

        boolean sameDimension = hunter.getEntityWorld().getRegistryKey().equals(runner.getEntityWorld().getRegistryKey());
        double distSq = sameDimension ? hunter.squaredDistanceTo(runner) : Double.MAX_VALUE;

        // 2. Low-health retreat and healing using actual food / golden apples
        if (hunter.getHealth() <= profile.retreatHealthThreshold && hasHealing(hunter)) {
            state = State.RETREAT_HEAL;
            combat.retreatAndHeal(hunter, runner.getEntityPos(), movement, cfg);
            return;
        }

        // 3. Evaluate hunting readiness vs survival progression (Section 14.F)
        double myGear = progression.computeGearScore(hunter);
        double runnerGear = progression.computeGearScore(runner);
        double requiredGear = switch (cfg.hunters.teamStrategy) {
            case RELENTLESS_RUSH -> 3.0;
            case RESOURCE_FIRST -> 14.0;
            default -> 8.5;
        };

        boolean readyToEngage = !cfg.advanced.strictSurvivalProgression
                || myGear >= requiredGear
                || (sameDimension && distSq < 196.0 && myGear * profile.engageConfidenceBias >= runnerGear * 0.75)
                || (hunter.getRole() == TeamCoordinator.HunterRole.TRACKER && myGear >= 4.0 && distSq < 400.0);

        // 4. Close-quarters or ranged PvP engagement
        if (sameDimension && distSq < 256.0 && readyToEngage) {
            state = State.COMBAT;
            combat.tickCombat(hunter, runner, profile, coordinator.getAdaptation(), movement, cfg);
            return;
        }

        // 5. Survival progression when under-geared or assigned gathering
        if (!readyToEngage || !sameDimension && cfg.advanced.allowNetherProgression) {
            state = State.SURVIVAL_GATHER;
            if (progression.tickProgression(hunter, movement, coordinator, cfg)) {
                return;
            }
        }

        // 6. Track last-known Speedrunner position using shared compass sighting
        Vec3d waypoint = coordinator.getAssignedFlankWaypoint(hunter, runner);
        state = distSq < 900.0 ? State.FLANK : State.TRACK;
        movement.moveToward(hunter, waypoint, true, true, cfg);
    }

    private boolean hasHealing(ManhuntAgentEntity hunter) {
        return hunter.countItem(Items.GOLDEN_APPLE) > 0
                || hunter.countItem(Items.ENCHANTED_GOLDEN_APPLE) > 0
                || hunter.countItem(Items.COOKED_BEEF) > 0
                || hunter.countItem(Items.COOKED_PORKCHOP) > 0
                || hunter.countItem(Items.BREAD) > 0
                || hunter.countItem(Items.APPLE) > 0;
    }

    public State getState() {
        return state;
    }
}
