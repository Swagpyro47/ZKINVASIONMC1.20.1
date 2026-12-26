package com.zerok.invasion;

import java.util.List;
import java.util.Locale;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;

/** Runs the invasion: waves, income, squad releases and the /zerok command. */
public final class Director {
    private Director() {}

    public static BotEntity spawn(ServerLevel level, UnitType type, Vec3 at, int baseId, float yaw) {
        BotEntity bot = ZKInvasion.UNITS.get(type).get().create(level);
        if (bot == null) return null;
        bot.moveTo(at.x, at.y, at.z, yaw, 0);
        bot.setYBodyRot(yaw);
        bot.setYHeadRot(yaw);
        bot.join(baseId);
        level.addFreshEntity(bot);
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1, at.z, 20, type.width / 3, 1, type.width / 3, 0.05);
        return bot;
    }

    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ServerLevel level = event.getServer().overworld();
        if (level.getGameTime() % 20 != 0) return;
        BaseData data = BaseData.get(level);
        boolean peaceful = level.getDifficulty() == Difficulty.PEACEFUL;

        if (!data.paused && !peaceful && Config.INVASION_ENABLED.get() && !level.players().isEmpty()) {
            data.ticks += 20;
            if (data.nextWave < 0) data.nextWave = data.ticks + Config.FIRST_WAVE_MINUTES.get() * 1200L;
            if (data.ticks >= data.nextWave) {
                boolean landed = wave(level, data);
                data.nextWave = data.ticks + (landed ? Config.WAVE_INTERVAL_MINUTES.get() * 1200L : 600L);
            }
            data.setDirty();
        }
        if (!peaceful) run(level, data);
    }

    private static void run(ServerLevel level, BaseData data) {
        float rate = Config.ECONOMY_SPEED.get().floatValue();
        for (BaseData.Base base : List.copyOf(data.bases.values())) {
            if (!level.isPositionEntityTicking(base.centre)
                    || !level.areEntitiesLoaded(new ChunkPos(base.centre).toLong())) continue;
            List<BotEntity> mine = Construction.members(level, base.id);
            boolean alive = mine.stream().anyMatch(b -> b.unit().isBuilding() || b.unit().isBuilder());
            base.established |= alive;
            base.emptySeconds = alive ? 0 : base.emptySeconds + 1;
            // Wait a while before giving up on a base, in case its builders are just out of range.
            if (base.emptySeconds > 30 && (base.established || mine.isEmpty())) {
                // Nothing left that can rebuild: the survivors go on a last attack.
                mine.forEach(BotEntity::attack);
                data.bases.remove(base.id);
                data.setDirty();
                if (base.established) announce(level, "A Zero-K base has been destroyed.", ChatFormatting.GREEN);
                continue;
            }
            float metal = 0, energy = 0;
            for (BotEntity b : mine) {
                if (!b.isFinished()) continue;
                if (b.unit() == UnitType.COMMANDER) { metal += 4; energy += 6; }
                if (b.unit() == UnitType.MEX) metal += 2;
                if (b.unit() == UnitType.SOLAR) energy += 2;
            }
            base.metal = Math.min(BaseData.STORAGE, base.metal + metal * rate);
            base.energy = Math.min(BaseData.STORAGE, base.energy + energy * rate);

            List<BotEntity> reserve = mine.stream().filter(b -> b.unit().isCombat() && !b.isAttacking()).toList();
            int needed = Math.min(Config.UNITS_PER_BASE.get() - 5, Config.SQUAD_SIZE.get() + base.squadsSent * 2);
            if (reserve.size() >= Math.max(1, needed)) {
                reserve.forEach(BotEntity::attack);
                base.squadsSent++;
                announce(level, "A squad of " + reserve.size() + " bots is on the move.", ChatFormatting.RED);
            }
            data.setDirty();
        }
    }

    /** Drop a new Commander, or reinforcements once the base limit is reached. */
    public static boolean wave(ServerLevel level, BaseData data) {
        if (level.players().isEmpty()) return false;
        ServerPlayer player = level.players().get(level.random.nextInt(level.players().size()));
        BlockPos at = landingZone(level, player.blockPosition());
        if (at == null) return false;

        boolean newBase = data.bases.size() < Config.MAX_BASES.get();
        data.wave++;
        BaseData.Base base;
        int escorts;
        if (newBase) {
            base = data.found(at);
            spawn(level, UnitType.COMMANDER, Vec3.atBottomCenterOf(at), base.id, level.random.nextInt(360));
            escorts = Math.min(8, (data.wave - 1) * 2);
        } else {
            base = data.bases.values().stream().skip(level.random.nextInt(data.bases.size())).findFirst().orElseThrow();
            escorts = Math.min(12, 2 + data.wave);
        }
        UnitType[] pool = data.wave < 4
                ? new UnitType[] {UnitType.GLAIVE, UnitType.DART, UnitType.DUCK}
                : new UnitType[] {UnitType.GLAIVE, UnitType.RONIN, UnitType.REAVER, UnitType.SCORCHER,
                                  UnitType.RAVAGER, UnitType.DUCK, UnitType.SCALLOP};
        for (int i = 0; i < escorts; i++) {
            Vec3 p = Vec3.atBottomCenterOf(at).add(level.random.nextInt(9) - 4, 1, level.random.nextInt(9) - 4);
            BotEntity b = spawn(level, pool[level.random.nextInt(pool.length)], p, base.id, 0);
            if (b != null && !newBase) b.attack();
        }
        level.playSound(null, player.blockPosition(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 0.6f, 1.4f);
        announce(level, (newBase ? "A Zero-K Commander has warped in near " : "Zero-K reinforcements have landed near ")
                + at.getX() + ", " + at.getZ() + ".", ChatFormatting.RED);
        data.setDirty();
        return true;
    }

    private static BlockPos landingZone(ServerLevel level, BlockPos around) {
        for (int i = 0; i < 60; i++) {
            double angle = level.random.nextDouble() * Math.PI * 2;
            double dist = 64 + level.random.nextInt(48);
            int x = around.getX() + (int) (Math.cos(angle) * dist);
            int z = around.getZ() + (int) (Math.sin(angle) * dist);
            if (!level.isPositionEntityTicking(new BlockPos(x, around.getY(), z))) continue;
            BlockPos spot = Construction.flat(level, x, z, 3, i > 40 ? 4 : 2);
            if (spot != null) return spot;
        }
        return null;
    }

    private static void announce(ServerLevel level, String text, ChatFormatting colour) {
        level.getServer().getPlayerList().broadcastSystemMessage(Component.literal(text).withStyle(colour), false);
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("zerok").requires(s -> s.hasPermission(2))
                .then(Commands.literal("wave").executes(c -> {
                    ServerLevel level = c.getSource().getServer().overworld();
                    boolean ok = wave(level, BaseData.get(level));
                    return reply(c.getSource(), ok ? "Wave sent." : "No flat, loaded ground found nearby. Try again.");
                }))
                .then(Commands.literal("status").executes(c -> {
                    ServerLevel level = c.getSource().getServer().overworld();
                    BaseData data = BaseData.get(level);
                    reply(c.getSource(), "Waves: " + data.wave + (data.paused ? " (paused)" : "") + ", next in "
                            + Math.max(0, (data.nextWave - data.ticks) / 20) + "s");
                    for (BaseData.Base b : data.bases.values()) {
                        reply(c.getSource(), "Base " + b.id + " at " + b.centre.toShortString() + ": metal "
                                + (int) b.metal + ", energy " + (int) b.energy + ", loaded units "
                                + Construction.members(level, b.id).size());
                    }
                    return 1;
                }))
                .then(Commands.literal("pause").executes(c -> pause(c.getSource(), true)))
                .then(Commands.literal("resume").executes(c -> pause(c.getSource(), false)))
                .then(Commands.literal("clear").executes(c -> {
                    ServerLevel level = c.getSource().getServer().overworld();
                    BaseData data = BaseData.get(level);
                    int n = 0;
                    for (var e : level.getAllEntities()) {
                        if (e instanceof BotEntity || e instanceof ShellEntity) { e.discard(); n++; }
                    }
                    data.bases.clear();
                    data.wave = 0;
                    data.nextWave = -1;
                    data.setDirty();
                    return reply(c.getSource(), "Removed " + n + " loaded Zero-K entities and reset the invasion.");
                }))
                .then(Commands.literal("spawn").then(Commands.argument("unit", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                java.util.Arrays.stream(UnitType.values()).map(UnitType::id), b))
                        .executes(c -> {
                            ServerLevel level = c.getSource().getLevel();
                            if (level != level.getServer().overworld()) {
                                return reply(c.getSource(), "The invasion only runs in the Overworld.");
                            }
                            UnitType type;
                            try {
                                type = UnitType.valueOf(StringArgumentType.getString(c, "unit").toUpperCase(Locale.ROOT));
                            } catch (IllegalArgumentException e) {
                                return reply(c.getSource(), "Unknown unit.");
                            }
                            Vec3 at = c.getSource().getPosition();
                            BaseData data = BaseData.get(level);
                            BaseData.Base base = data.bases.values().stream()
                                    .filter(b -> b.centre.closerThan(BlockPos.containing(at), 48))
                                    .findFirst().orElseGet(() -> data.found(BlockPos.containing(at)));
                            spawn(level, type, at, base.id, 0);
                            return reply(c.getSource(), "Spawned " + type.displayName + ".");
                        }))));
    }

    private static int pause(CommandSourceStack source, boolean paused) {
        BaseData data = BaseData.get(source.getServer().overworld());
        data.paused = paused;
        data.setDirty();
        return reply(source, paused ? "Waves paused." : "Waves resumed.");
    }

    private static int reply(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
