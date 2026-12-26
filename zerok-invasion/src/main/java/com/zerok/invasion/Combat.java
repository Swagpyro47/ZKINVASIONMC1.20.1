package com.zerok.invasion;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class Combat {
    private Combat() {}

    /** Everything alive that is not one of ours. */
    public static boolean isEnemy(LivingEntity e) {
        if (e instanceof BotEntity || e instanceof ArmorStand || !e.isAlive() || !e.canBeSeenAsEnemy()) return false;
        if (e instanceof Player || e instanceof Enemy) return true;
        if (e instanceof AbstractVillager) return Config.ATTACK_VILLAGERS.get();
        return Config.ATTACK_PASSIVE.get();
    }

    public static void damage(LivingEntity target, DamageSource source, float amount) {
        if (target instanceof BotEntity) return;
        if (target instanceof Player) {
            // Keep vanilla invulnerability frames and never one-shot a geared player.
            amount = Math.min(16f, (float) (amount * Config.PLAYER_DAMAGE.get()));
        } else {
            target.invulnerableTime = 0;
        }
        target.hurt(source, amount);
    }

    public static void blast(ServerLevel level, Vec3 at, double radius, float amount, DamageSource source, double knock) {
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
                new net.minecraft.world.phys.AABB(at, at).inflate(radius), Combat::isEnemy)) {
            Vec3 centre = e.getBoundingBox().getCenter();
            double dist = Math.max(0, centre.distanceTo(at) - e.getBbWidth() / 2);
            if (dist > radius) continue;
            damage(e, source, (float) (amount * (1 - 0.5 * dist / radius)));
            if (knock > 0) e.knockback(knock, at.x - e.getX(), at.z - e.getZ());
        }
    }

    public static void stun(LivingEntity e, int ticks, int level) {
        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, level));
        e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 0));
    }

    public static void line(ServerLevel level, ParticleOptions particle, Vec3 from, Vec3 to, double step, double jitter) {
        Vec3 delta = to.subtract(from);
        int n = (int) Math.min(80, delta.length() / step);
        for (int i = 0; i <= n; i++) {
            Vec3 p = from.add(delta.scale(i / (double) Math.max(1, n)));
            level.sendParticles(particle, p.x, p.y, p.z, 1, jitter, jitter, jitter, 0);
        }
    }

    public static void sound(Entity from, String name, float volume) {
        var sound = ZKInvasion.SOUND_MAP.get(name);
        if (sound != null) {
            from.level().playSound(null, from.getX(), from.getY(), from.getZ(), sound.get(),
                    SoundSource.HOSTILE, volume, 0.9f + from.level().random.nextFloat() * 0.2f);
        }
    }

    /** Fire one weapon volley from a bot at a target. */
    public static void fire(BotEntity bot, LivingEntity target, UnitType.Weapon w) {
        ServerLevel level = (ServerLevel) bot.level();
        Vec3 muzzle = bot.position().add(0, bot.getBbHeight() * 0.7, 0);
        Vec3 aim = target.getBoundingBox().getCenter();
        Vec3 dir = aim.subtract(muzzle).normalize();
        muzzle = muzzle.add(dir.scale(bot.getBbWidth() * 0.6));
        sound(bot, w.sound(), 1.0f);

        if (w.isHitscan()) {
            DamageSource source = level.damageSources().mobAttack(bot);
            float amount = w.mcDamage() * w.shots();
            switch (w.kind()) {
                case LIGHTNING -> {
                    line(level, ParticleTypes.ELECTRIC_SPARK, muzzle, aim, 0.3, 0.12);
                    damage(target, source, amount);
                    stun(target, 20, 3);
                }
                case HEAT -> {
                    // Zero-K heat rays lose damage with distance.
                    double falloff = 1.0 - 0.6 * Math.min(1, muzzle.distanceTo(aim) / w.mcRange());
                    line(level, ParticleTypes.FLAME, muzzle, aim, 0.6, 0.02);
                    damage(target, source, (float) (amount * falloff));
                    if (!(target instanceof Player)) target.setSecondsOnFire(2);
                }
                case PULSE -> {
                    line(level, ParticleTypes.ENCHANTED_HIT, muzzle, aim, 0.4, 0);
                    damage(target, source, amount);
                    stun(target, 40, 1);
                }
                default -> {
                    line(level, new DustParticleOptions(new Vector3f(1f, 0.15f, 0.1f), 1.2f), muzzle, aim, 0.3, 0);
                    damage(target, source, amount);
                }
            }
            return;
        }

        // Amphbots switch to torpedoes under water.
        UnitType.Kind kind = bot.isInWater() && bot.unit().isAmphibious() ? UnitType.Kind.TORPEDO : w.kind();
        for (int i = 0; i < w.shots(); i++) {
            ShellEntity shell = new ShellEntity(ZKInvasion.SHELL.get(), level);
            shell.launch(bot, target, muzzle, kind, w, w.shots() > 1 ? 0.06 : 0.0);
            level.addFreshEntity(shell);
        }
    }
}
