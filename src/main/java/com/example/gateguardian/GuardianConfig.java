package com.example.gateguardian;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;

/** Valori regolabili dal file config/gateguardian-common.toml */
public class GuardianConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue PHASE_ONE_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue PHASE_TWO_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue MAX_HEALTH;
    public static final ForgeConfigSpec.DoubleValue MELEE_DAMAGE;
    public static final ForgeConfigSpec.IntValue JUDGMENT_COOLDOWN;
    public static final ForgeConfigSpec.IntValue WRATH_COOLDOWN;
    public static final ForgeConfigSpec.IntValue AWAKEN_AGGRO_RANGE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.comment("SCP-001 The Gate Guardian").push("guardian");

        PHASE_ONE_THRESHOLD = builder
                .comment("Frazione di vita sotto la quale inizia la Fase 2 (0.0 - 1.0)")
                .defineInRange("phaseTwoThreshold", 0.66D, 0.05D, 0.95D);
        PHASE_TWO_THRESHOLD = builder
                .comment("Frazione di vita sotto la quale inizia la Fase 3 (0.0 - 1.0)")
                .defineInRange("phaseThreeThreshold", 0.33D, 0.02D, 0.9D);
        MAX_HEALTH = builder
                .comment("Vita massima del Guardiano")
                .defineInRange("maxHealth", 700.0D, 20.0D, 5000.0D);
        MELEE_DAMAGE = builder
                .comment("Danno base dei colpi")
                .defineInRange("meleeDamage", 16.0D, 1.0D, 200.0D);
        JUDGMENT_COOLDOWN = builder
                .comment("Secondi di ricarica di Divine Judgment")
                .defineInRange("judgmentCooldownSeconds", 25, 5, 600);
        WRATH_COOLDOWN = builder
                .comment("Secondi di ricarica di Wrath of Eden")
                .defineInRange("wrathCooldownSeconds", 45, 5, 900);
        AWAKEN_AGGRO_RANGE = builder
                .comment("Distanza entro cui il Guardiano in Fase 1 si sveglia")
                .defineInRange("awakenRange", 6, 2, 32);
        builder.pop();
        SPEC = builder.build();
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(GateGuardianMod.MODID, path);
    }

    private GuardianConfig() { }
}
