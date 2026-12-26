package com.zerok.invasion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Base building: what constructors and factories decide to do. */
public final class Construction {
    private static final int MAX_ECONOMY = 6;

    private Construction() {}

    /** Metal a builder can spend in the half second between decisions. */
    public static float buildStep(UnitType builder) {
        return (float) (builder.buildPower * 0.5 * Config.ECONOMY_SPEED.get());
    }

    public static List<BotEntity> members(ServerLevel level, int baseId) {
        List<BotEntity> out = new ArrayList<>();
        for (var e : level.getAllEntities()) {
            if (e instanceof BotEntity b && b.isAlive() && b.unit() != UnitType.WRECK && b.baseId() == baseId) out.add(b);
        }
        return out;
    }

    private static long count(List<BotEntity> list, UnitType type) {
        return list.stream().filter(b -> b.unit() == type).count();
    }

    public static void work(ServerLevel level, BotEntity builder) {
        BaseData data = BaseData.get(level);
        BaseData.Base base = data.base(builder.baseId());
        builder.setWorking(false);
        if (base == null) return;
        Vec3 home = Vec3.atBottomCenterOf(base.centre);
        if (builder.position().distanceTo(home) > 40) {
            builder.walkToward(level, home);
            return;
        }
        List<BotEntity> mine = members(level, base.id);

        // 1. finish or repair buildings
        BotEntity job = mine.stream()
                .filter(b -> b.unit().isBuilding() && (!b.isFinished() || b.getHealth() < b.getMaxHealth() * 0.9f))
                .min(Comparator.comparingDouble(builder::distanceToSqr)).orElse(null);
        if (job != null) {
            if (approach(builder, job)) {
                float metal = data.spend(base, buildStep(builder.unit()));
                if (job.isFinished()) job.heal(metal / job.unit().cost * job.getMaxHealth());
                else job.construct(metal);
                spray(level, builder, job);
            }
            return;
        }

        // 2. reclaim wreckage
        BotEntity wreck = level.getEntitiesOfClass(BotEntity.class, builder.getBoundingBox().inflate(20),
                        b -> b.unit() == UnitType.WRECK && b.isAlive())
                .stream().min(Comparator.comparingDouble(builder::distanceToSqr)).orElse(null);
        if (wreck != null && base.metal < BaseData.STORAGE - 100) {
            if (approach(builder, wreck)) {
                base.metal = Math.min(BaseData.STORAGE, base.metal + wreck.wreckMetal());
                data.setDirty();
                spray(level, wreck, builder);
                wreck.discard();
            }
            return;
        }

        // 3. start something new
        UnitType next = plan(level, mine);
        if (next != null) {
            BlockPos spot = findSpot(level, base.centre, next);
            if (spot != null) {
                float yaw = level.random.nextInt(4) * 90f;
                BotEntity frame = Director.spawn(level, next, Vec3.atBottomCenterOf(spot), base.id, yaw);
                if (frame != null) frame.startNanoframe();
                return;
            }
        }

        // 4. assist a factory
        BotEntity factory = mine.stream().filter(b -> b.unit().isFactory() && b.order() != null)
                .min(Comparator.comparingDouble(builder::distanceToSqr)).orElse(null);
        if (factory != null && approach(builder, factory)) {
            factory.assist(data.spend(base, buildStep(builder.unit())));
            spray(level, builder, factory);
        }
    }

    private static boolean approach(BotEntity builder, BotEntity job) {
        double reach = 4 + job.getBbWidth() / 2 + builder.getBbWidth() / 2;
        if (builder.distanceTo(job) > reach) {
            builder.getNavigation().moveTo(job, 1.0);
            return false;
        }
        builder.getNavigation().stop();
        builder.getLookControl().setLookAt(job, 60f, 60f);
        builder.setWorking(true);
        return true;
    }

    private static void spray(ServerLevel level, BotEntity from, BotEntity to) {
        Combat.line(level, ParticleTypes.HAPPY_VILLAGER, from.position().add(0, from.getBbHeight() * 0.7, 0),
                to.position().add(0, to.getBbHeight() * 0.4, 0), 0.8, 0.15);
    }

    /** Opening: mex, solar, factory, then grow the economy and add the other factories. */
    private static UnitType plan(ServerLevel level, List<BotEntity> mine) {
        long mex = count(mine, UnitType.MEX), solar = count(mine, UnitType.SOLAR);
        List<UnitType> missing = new ArrayList<>(List.of(
                UnitType.CLOAK_FACTORY, UnitType.ROVER_FACTORY, UnitType.AMPH_FACTORY));
        missing.removeIf(f -> count(mine, f) > 0);
        long factories = 3 - missing.size();

        if (mex < 1) return UnitType.MEX;
        if (solar < 1) return UnitType.SOLAR;
        if (factories == 0) return missing.get(level.random.nextInt(missing.size()));
        if (mex < 2 + factories && mex <= solar && mex < MAX_ECONOMY) return UnitType.MEX;
        if (solar < 2 + factories && solar < MAX_ECONOMY) return UnitType.SOLAR;
        if (!missing.isEmpty()) return missing.get(level.random.nextInt(missing.size()));
        if (mex < MAX_ECONOMY) return UnitType.MEX;
        if (solar < MAX_ECONOMY) return UnitType.SOLAR;
        return null;
    }

    public static UnitType chooseOrder(ServerLevel level, BotEntity factory) {
        List<BotEntity> mine = members(level, factory.baseId());
        long mobile = mine.stream().filter(b -> !b.unit().isBuilding()).count();
        if (mobile >= Config.UNITS_PER_BASE.get()) return null;

        List<UnitType> roster = factory.unit().roster();
        long builders = mine.stream().filter(b -> b.unit().isBuilder()).count();
        if (builders < 3 && count(mine, roster.get(0)) == 0) return roster.get(0);

        // Cheap units are picked more often than expensive ones.
        List<UnitType> combat = roster.stream().filter(UnitType::isCombat).toList();
        double total = combat.stream().mapToDouble(u -> 1 / Math.sqrt(u.cost)).sum();
        double roll = level.random.nextDouble() * total;
        for (UnitType u : combat) {
            roll -= 1 / Math.sqrt(u.cost);
            if (roll <= 0) return u;
        }
        return combat.get(0);
    }

    /** Find flat, dry, unobstructed ground. The invaders never edit blocks. */
    public static BlockPos findSpot(ServerLevel level, BlockPos centre, UnitType type) {
        int half = (int) Math.ceil(type.width / 2);
        for (int attempt = 0; attempt < 80; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double radius = 6 + level.random.nextDouble() * (10 + attempt / 4.0);
            int x = centre.getX() + (int) (Math.cos(angle) * radius);
            int z = centre.getZ() + (int) (Math.sin(angle) * radius);
            BlockPos spot = flat(level, x, z, half, attempt > 50 ? 3 : 1);
            if (spot == null) continue;
            AABB box = new AABB(x - half, spot.getY() + 0.05, z - half, x + half + 1, spot.getY() + type.height, z + half + 1);
            if (!level.noCollision(box)) continue;
            if (!level.getEntitiesOfClass(BotEntity.class, box.inflate(1), b -> b.unit().isBuilding()
                    && b.unit() != UnitType.WRECK).isEmpty()) continue;
            return spot;
        }
        return null;
    }

    /** Top of the highest column if the footprint is level enough, otherwise null. */
    public static BlockPos flat(ServerLevel level, int x, int z, int half, int tolerance) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int dx = -half; dx <= half; dx += Math.max(1, half)) {
            for (int dz = -half; dz <= half; dz += Math.max(1, half)) {
                if (!level.hasChunk((x + dx) >> 4, (z + dz) >> 4)) return null;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
                BlockPos below = new BlockPos(x + dx, y - 1, z + dz);
                BlockState ground = level.getBlockState(below);
                if (!ground.getFluidState().isEmpty() || !ground.isFaceSturdy(level, below, Direction.UP)) return null;
                min = Math.min(min, y);
                max = Math.max(max, y);
            }
        }
        return max - min <= tolerance ? new BlockPos(x, max, z) : null;
    }
}
