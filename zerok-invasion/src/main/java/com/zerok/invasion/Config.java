package com.zerok.invasion;

import net.minecraftforge.common.ForgeConfigSpec;

public final class Config {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue INVASION_ENABLED, ATTACK_PASSIVE, ATTACK_VILLAGERS;
    public static final ForgeConfigSpec.IntValue FIRST_WAVE_MINUTES, WAVE_INTERVAL_MINUTES, MAX_BASES,
            UNITS_PER_BASE, SQUAD_SIZE;
    public static final ForgeConfigSpec.DoubleValue ECONOMY_SPEED, PLAYER_DAMAGE;

    static {
        var b = new ForgeConfigSpec.Builder();
        b.push("invasion");
        INVASION_ENABLED = b.comment("Waves arrive on their own").define("enabled", true);
        FIRST_WAVE_MINUTES = b.defineInRange("firstWaveMinutes", 20, 1, 1000);
        WAVE_INTERVAL_MINUTES = b.defineInRange("waveIntervalMinutes", 20, 1, 1000);
        MAX_BASES = b.defineInRange("maxBases", 2, 1, 10);
        UNITS_PER_BASE = b.comment("Lower this if the game lags").defineInRange("unitsPerBase", 24, 4, 100);
        SQUAD_SIZE = b.comment("Army size before the first attack").defineInRange("squadSize", 6, 1, 50);
        b.pop().push("balance");
        ECONOMY_SPEED = b.comment("1.0 = Zero-K speed").defineInRange("economySpeed", 0.35, 0.05, 5.0);
        PLAYER_DAMAGE = b.defineInRange("playerDamageMultiplier", 0.6, 0.0, 5.0);
        b.pop().push("targets");
        ATTACK_PASSIVE = b.comment("Bots kill animals and other passive mobs").define("passiveMobs", true);
        ATTACK_VILLAGERS = b.define("villagers", true);
        b.pop();
        SPEC = b.build();
    }

    private Config() {}
}
