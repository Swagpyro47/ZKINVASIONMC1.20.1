package com.zerok.invasion;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Saved per world: each base's Zero-K style metal and energy economy, plus the wave clock. */
public class BaseData extends SavedData {
    public static final float STORAGE = 1000f;

    public static class Base {
        public final int id;
        public final BlockPos centre;
        public float metal = 300, energy = 300;
        public int squadsSent;
        public boolean established;
        int emptySeconds;

        Base(int id, BlockPos centre) {
            this.id = id;
            this.centre = centre;
        }
    }

    public final Map<Integer, Base> bases = new LinkedHashMap<>();
    public int nextId = 1, wave = 0;
    public long ticks = 0, nextWave = -1;
    public boolean paused = false;

    public static BaseData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(BaseData::load, BaseData::new, "zerok_invasion");
    }

    public Base base(int id) {
        return bases.get(id);
    }

    public Base found(BlockPos centre) {
        Base b = new Base(nextId++, centre);
        bases.put(b.id, b);
        setDirty();
        return b;
    }

    /** Spend up to {@code want} of both resources; a stalled economy builds slowly. */
    public float spend(Base base, float want) {
        float got = Math.max(0, Math.min(want, Math.min(base.metal, base.energy)));
        base.metal -= got;
        base.energy -= got;
        setDirty();
        return got;
    }

    private static BaseData load(CompoundTag tag) {
        BaseData d = new BaseData();
        d.nextId = tag.getInt("nextId");
        d.wave = tag.getInt("wave");
        d.ticks = tag.getLong("ticks");
        d.nextWave = tag.getLong("nextWave");
        d.paused = tag.getBoolean("paused");
        for (Tag t : tag.getList("bases", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            Base b = new Base(c.getInt("id"), BlockPos.of(c.getLong("centre")));
            b.metal = c.getFloat("metal");
            b.energy = c.getFloat("energy");
            b.squadsSent = c.getInt("squads");
            b.established = c.getBoolean("established");
            d.bases.put(b.id, b);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("nextId", nextId);
        tag.putInt("wave", wave);
        tag.putLong("ticks", ticks);
        tag.putLong("nextWave", nextWave);
        tag.putBoolean("paused", paused);
        ListTag list = new ListTag();
        for (Base b : bases.values()) {
            CompoundTag c = new CompoundTag();
            c.putInt("id", b.id);
            c.putLong("centre", b.centre.asLong());
            c.putFloat("metal", b.metal);
            c.putFloat("energy", b.energy);
            c.putInt("squads", b.squadsSent);
            c.putBoolean("established", b.established);
            list.add(c);
        }
        tag.put("bases", list);
        return tag;
    }
}
