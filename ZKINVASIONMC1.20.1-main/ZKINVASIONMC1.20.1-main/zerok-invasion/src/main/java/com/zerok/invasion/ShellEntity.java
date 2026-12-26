package com.zerok.invasion;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/** A physical, dodgeable projectile. Never damages blocks. */
public class ShellEntity extends Entity {
    private static final EntityDataAccessor<Integer> KIND =
            SynchedEntityData.defineId(ShellEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> ARMED =
            SynchedEntityData.defineId(ShellEntity.class, EntityDataSerializers.BOOLEAN);

    private BotEntity owner;
    private LivingEntity homing;
    private float damage;
    private double blast, gravity;
    private int life = 100;

    public ShellEntity(EntityType<? extends ShellEntity> type, Level level) {
        super(type, level);
    }

    public void launch(BotEntity owner, LivingEntity target, Vec3 from, UnitType.Kind kind,
                       UnitType.Weapon w, double spread) {
        this.owner = owner;
        this.damage = w.mcDamage();
        this.blast = w.mcBlast();
        this.entityData.set(KIND, kind.ordinal());
        if (kind == UnitType.Kind.ROCKET && owner.unit() == UnitType.DUCK) this.homing = target;
        this.gravity = kind == UnitType.Kind.SHELL ? 0.02 : kind == UnitType.Kind.MINE ? 0.05 : 0.0;
        setPos(from.x, from.y, from.z);

        double speed = kind == UnitType.Kind.TORPEDO ? 0.6 : Math.max(0.3, w.mcVelocity());
        Vec3 delta = target.getBoundingBox().getCenter().subtract(from);
        if (kind == UnitType.Kind.MINE) delta = target.position().subtract(from);
        double time = Math.max(1, delta.length() / speed);
        Vec3 v = delta.scale(1 / time).add(0, 0.5 * gravity * (time + 1), 0);
        v = v.add(random.nextGaussian() * spread, random.nextGaussian() * spread, random.nextGaussian() * spread);
        setDeltaMovement(v);
        this.life = (int) Math.min(200, w.mcRange() / speed * 1.6 + 10);
    }

    private UnitType.Kind kind() {
        return UnitType.Kind.values()[entityData.get(KIND)];
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 from = position();
        Vec3 velocity = getDeltaMovement();

        if (level().isClientSide) {
            if (!entityData.get(ARMED)) {
                level().addParticle(trail(), getX(), getY(), getZ(), 0, 0, 0);
                setPos(from.add(velocity));
            } else if (tickCount % 20 == 0) {
                level().addParticle(ParticleTypes.SMALL_FLAME, getX(), getY() + 0.3, getZ(), 0, 0, 0);
            }
            return;
        }

        ServerLevel level = (ServerLevel) level();
        if (owner == null || --life <= 0) {
            discard();
            return;
        }

        if (entityData.get(ARMED)) {
            if (tickCount % 5 == 0 && !level.getEntitiesOfClass(LivingEntity.class,
                    getBoundingBox().inflate(1.8), Combat::isEnemy).isEmpty()) {
                explode(level, position().add(0, 0.3, 0));
            }
            return;
        }

        if (homing != null && homing.isAlive()) {
            Vec3 want = homing.getBoundingBox().getCenter().subtract(from).normalize().scale(velocity.length());
            velocity = velocity.lerp(want, 0.15);
        }
        Vec3 to = from.add(velocity);
        HitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level, this, from, end,
                getBoundingBox().expandTowards(velocity).inflate(0.5),
                e -> e instanceof LivingEntity living && Combat.isEnemy(living));

        if (entity != null) {
            LivingEntity hit = (LivingEntity) entity.getEntity();
            if (blast < 0.5) {
                Combat.damage(hit, level.damageSources().mobProjectile(this, owner), damage);
                discard();
            } else {
                explode(level, hit.getBoundingBox().getCenter());
            }
        } else if (block.getType() != HitResult.Type.MISS) {
            if (kind() == UnitType.Kind.MINE) {
                // Badger: the shell lays a proximity mine where it lands.
                setPos(end.x, end.y + 0.05, end.z);
                setDeltaMovement(Vec3.ZERO);
                entityData.set(ARMED, true);
                life = 600;
            } else {
                explode(level, end);
            }
        } else {
            setPos(to.x, to.y, to.z);
            setDeltaMovement(velocity.add(0, -gravity, 0));
        }
    }

    private void explode(ServerLevel level, Vec3 at) {
        var source = level.damageSources().mobProjectile(this, owner);
        if (blast >= 0.5) {
            double knock = owner.unit() == UnitType.RIPPER ? 0.9 : 0.2;
            Combat.blast(level, at, blast, damage, source, knock);
            if (blast >= 1.2) level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.02);
            Combat.sound(this, kind() == UnitType.Kind.ROCKET ? "rocket_hit" : "cannon_hit", 0.8f);
        }
        if (kind() == UnitType.Kind.DISRUPT) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
                    getBoundingBox().inflate(2), Combat::isEnemy)) {
                Combat.stun(e, 40, 1);
            }
        }
        discard();
    }

    private ParticleOptions trail() {
        return switch (kind()) {
            case ROCKET -> ParticleTypes.SMOKE;
            case TORPEDO -> ParticleTypes.BUBBLE;
            case DISRUPT -> ParticleTypes.WITCH;
            case SHELL, MINE -> ParticleTypes.FLAME;
            default -> ParticleTypes.CRIT;
        };
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(KIND, 0);
        entityData.define(ARMED, false);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
