package com.zerok.invasion;

import java.util.Comparator;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fluids.FluidType;

/** Every Zero-K unit and building. Behaviour is driven by its {@link UnitType}. */
public class BotEntity extends PathfinderMob implements Enemy {
    private static final EntityDataAccessor<Float> BUILT =
            SynchedEntityData.defineId(BotEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> CLOAKED =
            SynchedEntityData.defineId(BotEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> WORKING =
            SynchedEntityData.defineId(BotEntity.class, EntityDataSerializers.BOOLEAN);

    private int baseId;
    private boolean attacking;
    private UnitType order;          // factory: unit being produced
    private float orderProgress;     // factory: metal spent on it
    private float wreckMetal;
    private int cooldown, dgunCooldown, cloakTicks, revealTicks, lastHurtTick;

    private UnitType unit;

    public BotEntity(EntityType<? extends BotEntity> type, Level level) {
        super(type, level);
        if (unit().isAmphibious()) setPathfindingMalus(BlockPathTypes.WATER, 0.0f);
        setMaxUpStep(unit().chassis == UnitType.Chassis.ROVER ? 1.05f : 1.25f);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes(UnitType u) {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, u.mcHealth())
                .add(Attributes.MOVEMENT_SPEED, u.isBuilding() ? 0 : u.mcSpeed())
                .add(Attributes.FOLLOW_RANGE, 48)
                .add(Attributes.ARMOR, u == UnitType.WRECK ? 0 : 4)
                .add(Attributes.KNOCKBACK_RESISTANCE, u.isBuilding() ? 1.0 : Math.min(0.9, u.zkHealth / 3000.0));
    }

    public UnitType unit() {
        // Derived from the entity type because vanilla calls into us before our fields exist.
        if (unit == null) {
            for (var entry : ZKInvasion.UNITS.entrySet()) {
                if (entry.getValue().get() == getType()) unit = entry.getKey();
            }
        }
        return unit;
    }

    public int baseId()            { return baseId; }
    public boolean isAttacking()   { return attacking; }
    public void attack()           { attacking = true; }
    public float built()           { return entityData.get(BUILT); }
    public boolean isFinished()    { return built() >= 1f; }
    public boolean isCloaked()     { return entityData.get(CLOAKED); }
    public boolean isWorking()     { return entityData.get(WORKING); }
    public UnitType order()        { return order; }
    public float wreckMetal()      { return wreckMetal; }

    public void join(int baseId) { this.baseId = baseId; }

    /** Turn a fresh building into an unfinished "nanoframe". */
    public void startNanoframe() {
        entityData.set(BUILT, 0.02f);
        setHealth(getMaxHealth() * 0.05f);
    }

    /** A constructor contributes metal-worth of build power. */
    public void construct(float metal) {
        float before = built();
        float after = Math.min(1f, before + metal / unit().cost);
        entityData.set(BUILT, after);
        heal((after - before) * getMaxHealth());
    }

    /** A constructor assists this factory's current order. */
    public void assist(float metal) {
        if (order != null) orderProgress += metal;
    }

    // ---------------------------------------------------------------- ticking

    @Override
    protected void registerGoals() {
        if (!unit().isAmphibious() && !unit().isBuilding()) goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return unit().isAmphibious() ? new AmphibiousPathNavigation(this, level) : super.createNavigation(level);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        UnitType u = unit();

        if (u == UnitType.WRECK) {
            if (tickCount > 20 * 180) discard();
            return;
        }
        if (cooldown > 0) cooldown--;
        if (dgunCooldown > 0) dgunCooldown--;
        if (cloakTicks > 0) cloakTicks--;
        if (revealTicks > 0) revealTicks--;
        regenerate();

        if ((tickCount + getId()) % 10 == 0) {
            updateCloak(level);
            if (u.weapon != null) acquireTarget(level);
        }

        if (u.isBuilding()) {
            if (u.isFactory() && isFinished() && tickCount % 10 == 0) produce(level);
            return;
        }

        LivingEntity target = getTarget();
        if (target != null && (!Combat.isEnemy(target) || distanceTo(target) > u.mcSight() * 1.5)) {
            setTarget(null);
            target = null;
        }
        if (target != null) {
            fight(level, target);
            if (tickCount % 10 == 0) entityData.set(WORKING, false);
        } else if ((tickCount + getId()) % 10 == 0) {
            if (u.isBuilder() || (u == UnitType.COMMANDER)) Construction.work(level, this);
            else travel(level);
        }
    }

    private void regenerate() {
        if (!isFinished() || tickCount % 20 != 0 || getHealth() >= getMaxHealth()) return;
        if (unit().isAmphibious() && isInWater()) heal(1.0f);                 // Zero-K amph_regen
        else if (tickCount - lastHurtTick > 100) heal(unit() == UnitType.COMMANDER ? 2.0f : 1.3f);
    }

    private void updateCloak(ServerLevel level) {
        // The Conjurer is Zero-K's mobile area cloaker.
        if (unit() == UnitType.CONJURER && !isWorking() && revealTicks == 0) {
            for (BotEntity ally : level.getEntitiesOfClass(BotEntity.class, getBoundingBox().inflate(9),
                    b -> !b.unit().isBuilding())) {
                ally.cloakTicks = 30;
            }
        }
        boolean cloak = cloakTicks > 0 && revealTicks == 0
                && level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(4), Combat::isEnemy).isEmpty();
        entityData.set(CLOAKED, cloak);
    }

    private void acquireTarget(ServerLevel level) {
        if (getTarget() != null && hasLineOfSight(getTarget())
                && distanceTo(getTarget()) <= unit().weapon.mcRange()) return;
        double sight = Math.max(unit().mcSight(), unit().weapon.mcRange());
        LivingEntity attacker = getLastHurtByMob();
        if (attacker != null && Combat.isEnemy(attacker) && distanceTo(attacker) <= sight) {
            setTarget(attacker);
            return;
        }
        level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(sight, sight / 2, sight),
                        e -> Combat.isEnemy(e) && hasLineOfSight(e))
                .stream()
                .min(Comparator.comparingDouble(this::distanceToSqr))
                .ifPresent(this::setTarget);
    }

    private void fight(ServerLevel level, LivingEntity target) {
        UnitType.Weapon w = unit().weapon;
        if (w == null) return;
        double dist = distanceTo(target) - target.getBbWidth() / 2;
        boolean sees = hasLineOfSight(target);
        getLookControl().setLookAt(target, 60f, 60f);

        if (dist > w.mcRange() * 0.9 || !sees) {
            if (tickCount % 10 == 0) getNavigation().moveTo(target, 1.0);
        } else if (w.mcRange() > 12 && dist < w.mcRange() * 0.35) {
            // Skirmishers back away, like Zero-K's skirm AI.
            if (tickCount % 10 == 0) {
                Vec3 away = position().add(position().subtract(target.position()).normalize().scale(6));
                getNavigation().moveTo(away.x, away.y, away.z, 1.0);
            }
        } else {
            getNavigation().stop();
        }

        if (unit() == UnitType.COMMANDER && dgunCooldown == 0 && sees && dist < 10 && target.getMaxHealth() >= 40) {
            // Disintegrator gun
            dgunCooldown = 600;
            Combat.line(level, ParticleTypes.SOUL_FIRE_FLAME, getEyePosition(),
                    target.getBoundingBox().getCenter(), 0.25, 0.15);
            Combat.sound(this, "arty", 2.0f);
            Combat.damage(target, level.damageSources().mobAttack(this), 130f);
        }

        if (cooldown == 0 && sees && dist <= w.mcRange()) {
            cooldown = w.reloadTicks();
            revealTicks = 60;
            entityData.set(CLOAKED, false);
            Combat.fire(this, target, w);
        }
    }

    /** Idle combat units hold at base, or march on the nearest player once a squad is released. */
    private void travel(ServerLevel level) {
        BaseData.Base base = BaseData.get(level).base(baseId);
        if (attacking) {
            Player prey = level.getNearestPlayer(getX(), getY(), getZ(), 256,
                    e -> e instanceof Player p && !p.isCreative() && !p.isSpectator());
            if (prey != null) {
                walkToward(level, prey.position());
                return;
            }
            if (getNavigation().isDone()) wander(position(), 24);
        } else if (base != null) {
            Vec3 home = Vec3.atBottomCenterOf(base.centre);
            if (position().distanceTo(home) > 28) walkToward(level, home);
            else if (getNavigation().isDone() && random.nextInt(8) == 0) wander(home, 20);
        }
    }

    /** Long journeys are taken in hops the pathfinder can handle. */
    public void walkToward(ServerLevel level, Vec3 goal) {
        Vec3 delta = goal.subtract(position());
        if (delta.horizontalDistance() > 24) {
            Vec3 step = position().add(new Vec3(delta.x, 0, delta.z).normalize().scale(20));
            int x = (int) Math.floor(step.x), z = (int) Math.floor(step.z);
            if (!level.hasChunk(x >> 4, z >> 4)) return;
            goal = new Vec3(step.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), step.z);
        }
        getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0);
    }

    private void wander(Vec3 around, int radius) {
        getNavigation().moveTo(around.x + random.nextInt(radius * 2 + 1) - radius, around.y,
                around.z + random.nextInt(radius * 2 + 1) - radius, 0.8);
    }

    private void produce(ServerLevel level) {
        BaseData data = BaseData.get(level);
        BaseData.Base base = data.base(baseId);
        if (base == null) return;
        if (order == null) {
            order = Construction.chooseOrder(level, this);
            orderProgress = 0;
        }
        entityData.set(WORKING, order != null);
        if (order == null) return;

        orderProgress += data.spend(base, Construction.buildStep(unit()));
        if (orderProgress >= order.cost) {
            // Roll out of the front door (+Z of the model).
            Vec3 front = position().add(Vec3.directionFromRotation(0, getYRot()).scale(getBbWidth() / 2 + 2));
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    (int) Math.floor(front.x), (int) Math.floor(front.z));
            Director.spawn(level, order, new Vec3(front.x, y, front.z), baseId, getYRot());
            order = null;
        }
    }

    // ---------------------------------------------------------------- damage

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof BotEntity) return false;
        boolean hurt = super.hurt(source, amount);
        if (hurt) {
            lastHurtTick = tickCount;
            revealTicks = 60;
        }
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level().isClientSide) return;
        ServerLevel level = (ServerLevel) level();
        UnitType u = unit();
        boolean byPlayer = source.getEntity() instanceof Player;

        if (u == UnitType.WRECK) {
            if (byPlayer) drop(Items.IRON_NUGGET, 1 + (int) (wreckMetal / 40));
            return;
        }
        level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 1, getZ(), u.isBuilding() ? 8 : 2,
                getBbWidth() / 3, 0.5, getBbWidth() / 3, 0);
        if (byPlayer) {
            drop(Items.IRON_NUGGET, 1 + (int) (u.cost / 60));
            if (u.cost >= 300) drop(Items.REDSTONE, 2 + (int) (u.cost / 200));
            if (u == UnitType.COMMANDER) drop(Items.DIAMOND, 3);
        }
        if (u == UnitType.COMMANDER) {
            // Commanders go out with a bang (entities only; blocks are safe).
            Combat.blast(level, position().add(0, 1, 0), 8, 30f, level.damageSources().explosion(this, this), 1.2);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
        }
        if (isFinished()) {
            BotEntity wreck = ZKInvasion.UNITS.get(UnitType.WRECK).get().create(level);
            if (wreck != null) {
                wreck.moveTo(getX(), getY(), getZ(), getYRot(), 0);
                wreck.wreckMetal = u.cost * 0.4f;
                level.addFreshEntity(wreck);
            }
        }
    }

    private void drop(net.minecraft.world.item.Item item, int count) {
        level().addFreshEntity(new ItemEntity(level(), getX(), getY() + 0.5, getZ(), new ItemStack(item, count)));
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return unit() != UnitType.WRECK && super.canBeSeenAsEnemy();
    }

    @Override
    public double getVisibilityPercent(Entity looker) {
        return isCloaked() ? 0.1 : super.getVisibilityPercent(looker);
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        MobEffect e = effect.getEffect();
        return e != MobEffects.POISON && e != MobEffects.WITHER && e != MobEffects.REGENERATION
                && super.canBeAffected(effect);
    }

    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean isPushable() { return !unit().isBuilding() && super.isPushable(); }
    @Override public void push(double x, double y, double z) { if (!unit().isBuilding()) super.push(x, y, z); }
    @Override protected void doPush(Entity other) { if (!unit().isBuilding()) super.doPush(other); }
    @Override public boolean canBreatheUnderwater() { return unit().isAmphibious() || unit().isBuilding(); }
    @Override public boolean canDrownInFluidType(FluidType type) { return !canBreatheUnderwater(); }
    @Override protected float getWaterSlowDown() { return unit().isAmphibious() ? 0.92f : super.getWaterSlowDown(); }
    @Override public int getMaxHeadYRot() { return 180; }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(3, 1, 3); }

    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.IRON_GOLEM_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.GENERIC_EXPLODE; }

    // ---------------------------------------------------------------- data

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(BUILT, 1f);
        entityData.define(CLOAKED, false);
        entityData.define(WORKING, false);
    }

    public void setWorking(boolean working) { entityData.set(WORKING, working); }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("ZKBase", baseId);
        tag.putBoolean("ZKAttacking", attacking);
        tag.putFloat("ZKBuilt", built());
        tag.putFloat("ZKWreck", wreckMetal);
        tag.putFloat("ZKProgress", orderProgress);
        if (order != null) tag.putString("ZKOrder", order.name());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        baseId = tag.getInt("ZKBase");
        attacking = tag.getBoolean("ZKAttacking");
        if (tag.contains("ZKBuilt")) entityData.set(BUILT, tag.getFloat("ZKBuilt"));
        wreckMetal = tag.getFloat("ZKWreck");
        orderProgress = tag.getFloat("ZKProgress");
        order = null;
        for (UnitType u : UnitType.values()) {
            if (u.name().equals(tag.getString("ZKOrder"))) order = u;
        }
    }
}
