package com.manhuntai.client.gui;

import com.manhuntai.config.ConfigManager;
import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.network.ManhuntNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.text.Text;

public class ManhuntScreen extends Screen {
    private final ManhuntConfig draft;
    private final boolean matchActive;

    public ManhuntScreen(ManhuntConfig syncedConfig, boolean matchActive) {
        super(Text.translatable("screen.manhunt-ai.title"));
        this.draft = syncedConfig;
        this.matchActive = matchActive;
    }

    @Override
    protected void init() {
        int panelW = 340;
        int left = (this.width - panelW) / 2;
        int y = Math.max(36, (this.height - 250) / 2);
        int rowH = 24;
        int halfW = (panelW - 8) / 2;

        // Start / Stop Manhunt
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Start Manhunt"), btn -> {
            syncConfig();
            ClientPlayNetworking.send(new ManhuntNetworking.ManhuntActionC2SPayload("start"));
            this.close();
        }).dimensions(left, y, halfW, 20).build());

        ButtonWidget stopBtn = ButtonWidget.builder(Text.literal("Stop Manhunt"), btn -> {
            ClientPlayNetworking.send(new ManhuntNetworking.ManhuntActionC2SPayload("stop"));
            this.close();
        }).dimensions(left + halfW + 8, y, halfW, 20).build();
        stopBtn.active = this.matchActive;
        this.addDrawableChild(stopBtn);
        y += rowH + 6;

        // Game Mode
        this.addDrawableChild(CyclingButtonWidget.<ManhuntConfig.GameMode>builder(mode ->
                        Text.literal(mode == ManhuntConfig.GameMode.I_AM_THE_HUNTER ? "I AM THE HUNTER" : "Classic Manhunt"), draft.gameMode)
                .values(ManhuntConfig.GameMode.values())
                .build(left, y, panelW, 20, Text.literal("Game Mode"), (btn, val) -> {
                    draft.gameMode = val;
                    draft.clamp();
                    syncConfig();
                }));
        y += rowH;

        // Speedrunner Goal
        this.addDrawableChild(CyclingButtonWidget.<ManhuntConfig.SpeedrunnerGoal>builder(g ->
                        Text.literal(pretty(g.name())), draft.goal.type)
                .values(ManhuntConfig.SpeedrunnerGoal.values())
                .build(left, y, panelW, 20, Text.literal("Speedrunner Goal"), (btn, val) -> {
                    draft.goal.type = val;
                    syncConfig();
                }));
        y += rowH;

        // Hunter Difficulty
        this.addDrawableChild(CyclingButtonWidget.<ManhuntConfig.HunterDifficulty>builder(d ->
                        Text.literal(pretty(d.name())), draft.hunters.difficulty)
                .values(ManhuntConfig.HunterDifficulty.values())
                .build(left, y, panelW, 20, Text.literal("Hunter Difficulty"), (btn, val) -> {
                    draft.hunters.difficulty = val;
                    syncConfig();
                }));
        y += rowH;

        // Hunter Quantity (- / count / +)
        this.addDrawableChild(ButtonWidget.builder(Text.literal("- Hunters"), btn -> {
            draft.hunters.count = Math.max(draft.gameMode == ManhuntConfig.GameMode.I_AM_THE_HUNTER ? 0 : 1, draft.hunters.count - 1);
            syncConfig();
            this.clearAndInit();
        }).dimensions(left, y, 80, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("AI Hunters: " + draft.hunters.count), btn -> {
            int[] presets = {1, 2, 3, 5, 10};
            for (int p : presets) {
                if (p > draft.hunters.count) {
                    draft.hunters.count = p;
                    syncConfig();
                    this.clearAndInit();
                    return;
                }
            }
            draft.hunters.count = 1;
            syncConfig();
            this.clearAndInit();
        }).dimensions(left + 84, y, panelW - 168, 20).build());

        this.addDrawableChild(ButtonWidget.builder(Text.literal("+ Hunters"), btn -> {
            draft.hunters.count = Math.min(20, draft.hunters.count + 1);
            syncConfig();
            this.clearAndInit();
        }).dimensions(left + panelW - 80, y, 80, 20).build());
        y += rowH;

        // Equipment Preset
        this.addDrawableChild(CyclingButtonWidget.<ManhuntConfig.EquipmentPreset>builder(e ->
                        Text.literal(pretty(e.name())), draft.hunters.equipmentPreset)
                .values(ManhuntConfig.EquipmentPreset.values())
                .build(left, y, panelW, 20, Text.literal("Equipment"), (btn, val) -> {
                    draft.hunters.equipmentPreset = val;
                    draft.advanced.strictSurvivalProgression = (val == ManhuntConfig.EquipmentPreset.EMPTY_SURVIVAL);
                    syncConfig();
                }));
        y += rowH;

        // Team Strategy
        this.addDrawableChild(CyclingButtonWidget.<ManhuntConfig.TeamStrategy>builder(s ->
                        Text.literal(pretty(s.name())), draft.hunters.teamStrategy)
                .values(ManhuntConfig.TeamStrategy.values())
                .build(left, y, panelW, 20, Text.literal("Team Strategy"), (btn, val) -> {
                    draft.hunters.teamStrategy = val;
                    syncConfig();
                }));
        y += rowH;

        // Advanced Quick Toggles
        this.addDrawableChild(CyclingButtonWidget.onOffBuilder(draft.advanced.strictSurvivalProgression)
                .build(left, y, halfW, 20, Text.literal("Strict Survival"), (btn, val) -> {
                    draft.advanced.strictSurvivalProgression = val;
                    draft.clamp();
                    syncConfig();
                }));

        this.addDrawableChild(CyclingButtonWidget.onOffBuilder(draft.advanced.behavioralAdaptation)
                .build(left + halfW + 8, y, halfW, 20, Text.literal("Adaptation"), (btn, val) -> {
                    draft.advanced.behavioralAdaptation = val;
                    syncConfig();
                }));
        y += rowH + 6;

        // Done button
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Save & Close"), btn -> {
            syncConfig();
            this.close();
        }).dimensions(left + 70, y, panelW - 140, 20).build());
    }

    private void syncConfig() {
        ClientPlayNetworking.send(new ManhuntNetworking.UpdateConfigC2SPayload(ConfigManager.toJson(draft)));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, 16, 0xFFFFFF);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static String pretty(String enumName) {
        String[] parts = enumName.toLowerCase().split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
        }
        return sb.toString();
    }
}
