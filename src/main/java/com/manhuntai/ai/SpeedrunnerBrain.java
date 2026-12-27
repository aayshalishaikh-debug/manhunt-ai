package com.manhuntai.ai;

import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.entity.ManhuntAgentEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

public final class SpeedrunnerBrain {
    private final MovementAndClutchController movement = new MovementAndClutchController();
    private final SurvivalProgressionController progression = new SurvivalProgressionController();
    private final ManhuntConfig.DifficultyProfile runnerProfile =
            ManhuntConfig.DifficultyProfile.forDifficulty(ManhuntConfig.HunterDifficulty.EXPERT);

    public void tick(ManhuntAgentEntity runner, MinecraftServer server,
                     ManhuntConfig cfg, TeamCoordinator coordinator) {
        if (movement.tryEmergencyClutch(runner, runnerProfile)) {
            return;
        }

        // Check nearest human or AI Hunter
        Vec3d nearestThreat = null;
        double nearestDistSq = 256.0;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (p.getUuid().equals(runner.getUuid()) || p.isSpectator()) continue;
            if (!p.getEntityWorld().getRegistryKey().equals(runner.getEntityWorld().getRegistryKey())) continue;
            double d2 = p.squaredDistanceTo(runner);
            if (d2 < nearestDistSq) {
                nearestDistSq = d2;
                nearestThreat = p.getEntityPos();
            }
        }

        // Flee when a Hunter closes in and Speedrunner is under-geared or low HP
        if (nearestThreat != null && (nearestDistSq < 120.0 || runner.getHealth() < 13.0f)) {
            Vec3d escape = runner.getEntityPos().subtract(nearestThreat).normalize().multiply(16.0);
            movement.moveToward(runner, runner.getEntityPos().add(escape), true, true, cfg);
            return;
        }

        // Progress through authentic survival tiers
        progression.tickProgression(runner, movement, coordinator, cfg);
    }
}
