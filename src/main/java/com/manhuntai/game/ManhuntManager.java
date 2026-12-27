package com.manhuntai.game;

import com.manhuntai.ManhuntMod;
import com.manhuntai.ai.TeamCoordinator;
import com.manhuntai.config.ConfigManager;
import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.entity.ManhuntAgentEntity;
import net.minecraft.entity.Entity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class ManhuntManager {
    private static final ManhuntManager INSTANCE = new ManhuntManager();

    public enum MatchState { IDLE, WAITING_FOR_MOVE, ACTIVE, FINISHED }

    private MatchState state = MatchState.IDLE;
    private UUID speedrunnerUuid;
    private Vec3d speedrunnerStartPos;
    private final List<ManhuntAgentEntity> spawnedAgents = new ArrayList<>();
    private final TeamCoordinator coordinator = new TeamCoordinator();
    private long elapsedTicks = 0;

    private ManhuntManager() {}

    public static ManhuntManager getInstance() {
        return INSTANCE;
    }

    public boolean isRunning() {
        return state == MatchState.WAITING_FOR_MOVE || state == MatchState.ACTIVE;
    }

    public MatchState getState() {
        return state;
    }

    public TeamCoordinator getCoordinator() {
        return coordinator;
    }

    public void start(MinecraftServer server, ServerPlayerEntity initiator) {
        stop(server, false);
        ManhuntConfig cfg = ConfigManager.get();
        cfg.clamp();

        ServerWorld overworld = server.getOverworld();
        ServerPlayerEntity human = initiator != null ? initiator : server.getPlayerManager().getPlayerList().stream().findFirst().orElse(null);
        if (human == null) {
            ManhuntMod.LOGGER.warn("Cannot start Manhunt with no connected players.");
            return;
        }

        BlockPos anchor = human.getBlockPos();
        coordinator.reset();

        if (cfg.gameMode == ManhuntConfig.GameMode.CLASSIC_MANHUNT) {
            this.speedrunnerUuid = human.getUuid();
            this.speedrunnerStartPos = human.getEntityPos();
        } else {
            // I AM THE HUNTER: spawn autonomous AI Speedrunner; human is on Hunter team
            BlockPos srPos = findSafeSurfacePos(overworld, anchor, cfg.advanced.spawnMinRadius, cfg.advanced.spawnMaxRadius, 0.0);
            ManhuntAgentEntity aiRunner = ManhuntAgentEntity.spawn(overworld, "Speedrunner_AI", srPos, true, cfg);
            spawnedAgents.add(aiRunner);
            this.speedrunnerUuid = aiRunner.getUuid();
            this.speedrunnerStartPos = aiRunner.getEntityPos();
        }

        int aiHunters = cfg.hunters.count;
        for (int i = 0; i < aiHunters; i++) {
            double angle = (Math.PI * 2.0 * i) / Math.max(1, aiHunters);
            BlockPos spawnPos = findSafeSurfacePos(overworld, anchor, cfg.advanced.spawnMinRadius, cfg.advanced.spawnMaxRadius, angle);
            ManhuntAgentEntity hunter = ManhuntAgentEntity.spawn(overworld, "Hunter_" + (i + 1), spawnPos, false, cfg);
            spawnedAgents.add(hunter);
        }

        elapsedTicks = 0;
        state = cfg.advanced.activateOnFirstMove ? MatchState.WAITING_FOR_MOVE : MatchState.ACTIVE;
        if (state == MatchState.ACTIVE) {
            activateAllHunters();
        }

        broadcast(server, state == MatchState.WAITING_FOR_MOVE
                ? "Manhunt started! " + aiHunters + " AI Hunters are waiting for the Speedrunner to move."
                : "Manhunt started! All Hunters are active.");
    }

    public void stop(MinecraftServer server, boolean announce) {
        ManhuntConfig cfg = ConfigManager.get();
        if (cfg.advanced.autoCleanupOnStop || !isRunning()) {
            for (ManhuntAgentEntity agent : spawnedAgents) {
                if (!agent.isRemoved()) {
                    agent.discard();
                }
            }
            spawnedAgents.clear();
        }
        state = MatchState.IDLE;
        speedrunnerUuid = null;
        elapsedTicks = 0;
        if (announce && server != null) {
            broadcast(server, "Manhunt stopped and AI entities cleaned up.");
        }
    }

    public void tick(MinecraftServer server) {
        if (!isRunning()) return;
        ManhuntConfig cfg = ConfigManager.get();
        ServerPlayerEntity runner = resolveSpeedrunner(server);
        if (runner == null || runner.isDead()) {
            finish(server, false, "The Speedrunner was eliminated! Hunters win.");
            return;
        }

        if (state == MatchState.WAITING_FOR_MOVE) {
            if (speedrunnerStartPos != null && runner.getEntityPos().squaredDistanceTo(speedrunnerStartPos) >= 0.25) {
                state = MatchState.ACTIVE;
                activateAllHunters();
                broadcast(server, "The Speedrunner moved! All Hunters are now active.");
            }
            return;
        }

        elapsedTicks++;
        if (elapsedTicks % cfg.advanced.compassUpdateIntervalTicks == 0) {
            coordinator.updateTargetSighting(runner.getEntityWorld().getRegistryKey(), runner.getEntityPos(), elapsedTicks);
        }
        coordinator.tick(server, spawnedAgents, runner, cfg, elapsedTicks);

        // Tick spawned AI agents (server-side AI brains)
        for (ManhuntAgentEntity agent : List.copyOf(spawnedAgents)) {
            if (agent.isRemoved()) continue;
            agent.tickAgentAI(server, runner, cfg, coordinator);
        }

        checkSpeedrunnerGoal(server, runner, cfg);
    }

    public void onEnderDragonDefeated(MinecraftServer server) {
        if (state != MatchState.ACTIVE) return;
        if (ConfigManager.get().goal.type == ManhuntConfig.SpeedrunnerGoal.DEFEAT_ENDER_DRAGON) {
            finish(server, true, "The Ender Dragon was defeated! Speedrunner wins!");
        }
    }

    private void checkSpeedrunnerGoal(MinecraftServer server, ServerPlayerEntity runner, ManhuntConfig cfg) {
        switch (cfg.goal.type) {
            case REACH_END -> {
                if (runner.getEntityWorld().getRegistryKey().equals(World.END)) {
                    finish(server, true, "The Speedrunner reached The End! Speedrunner wins!");
                }
            }
            case OBTAIN_ITEM -> {
                Item target = Registries.ITEM.get(Identifier.tryParse(cfg.goal.targetItemId));
                if (target != null && runner.getInventory().contains(new ItemStack(target))) {
                    finish(server, true, "The Speedrunner obtained " + cfg.goal.targetItemId + "! Speedrunner wins!");
                }
            }
            case SURVIVE_TIME -> {
                if (elapsedTicks >= cfg.goal.surviveSeconds * 20L) {
                    finish(server, true, "Time expired! The Speedrunner survived and wins!");
                }
            }
            case CUSTOM_OBJECTIVE -> {
                String criteria = cfg.goal.customCriteria;
                if (criteria != null && criteria.startsWith("dimension:minecraft:the_nether")
                        && runner.getEntityWorld().getRegistryKey().equals(World.NETHER)) {
                    finish(server, true, "Completed custom objective: " + cfg.goal.customName);
                }
            }
            case DEFEAT_ENDER_DRAGON -> { /* triggered by EnderDragonFightMixin */ }
        }
    }

    private void finish(MinecraftServer server, boolean runnerWon, String message) {
        state = MatchState.FINISHED;
        broadcast(server, message);
        stop(server, false);
    }

    private void activateAllHunters() {
        for (ManhuntAgentEntity agent : spawnedAgents) {
            agent.setActivated(true);
        }
    }

    private ServerPlayerEntity resolveSpeedrunner(MinecraftServer server) {
        if (speedrunnerUuid == null) return null;
        ServerPlayerEntity online = server.getPlayerManager().getPlayer(speedrunnerUuid);
        if (online != null) return online;
        for (ManhuntAgentEntity agent : spawnedAgents) {
            if (agent.getUuid().equals(speedrunnerUuid) && !agent.isRemoved()) return agent;
        }
        return null;
    }

    public static BlockPos findSafeSurfacePos(ServerWorld world, BlockPos center, int minR, int maxR, double angle) {
        for (int r = minR; r <= maxR + 12; r += 2) {
            for (int step = 0; step < 8; step++) {
                double a = angle + step * (Math.PI / 4.0);
                int x = center.getX() + (int) Math.round(Math.cos(a) * r);
                int z = center.getZ() + (int) Math.round(Math.sin(a) * r);
                int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos candidate = new BlockPos(x, y, z);
                if (world.getFluidState(candidate.down()).isEmpty()
                        && world.getBlockState(candidate).isAir()
                        && world.getBlockState(candidate.up()).isAir()) {
                    return candidate;
                }
            }
        }
        return center.up();
    }

    public String getStatusSummary() {
        return "Manhunt state=" + state + ", elapsed=" + (elapsedTicks / 20) + "s, agents=" + spawnedAgents.size();
    }

    private static void broadcast(MinecraftServer server, String msg) {
        server.getPlayerManager().broadcast(Text.literal("[Manhunt] " + msg), false);
    }

    public boolean isAgent(Entity entity) {
        return entity instanceof ManhuntAgentEntity;
    }
}
