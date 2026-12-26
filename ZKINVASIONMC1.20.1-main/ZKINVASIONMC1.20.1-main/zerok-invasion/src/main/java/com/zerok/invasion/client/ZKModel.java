package com.zerok.invasion.client;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.zerok.invasion.ZKInvasion;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** A Zero-K model (piece tree of triangles) converted from .s3o / .dae. Units are elmos. */
public final class ZKModel {
    public static final class Piece {
        public String name;
        public float x, y, z;
        /** 8 floats per vertex (position, normal, uv), 3 vertices per triangle. */
        public float[] data;
        public final List<Piece> children = new ArrayList<>();
    }

    public final List<Piece> roots = new ArrayList<>();

    public static ZKModel load(String name) {
        ZKModel model = new ZKModel();
        var location = new ResourceLocation(ZKInvasion.MODID, "models/zk/" + name + ".bin");
        try (DataInputStream in = new DataInputStream(
                Minecraft.getInstance().getResourceManager().open(location))) {
            if (in.readInt() != 0x5A4B4D31) throw new IOException("bad header");
            int count = in.readInt();
            List<Piece> all = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                Piece p = new Piece();
                byte[] n = new byte[in.readUnsignedShort()];
                in.readFully(n);
                p.name = new String(n, java.nio.charset.StandardCharsets.UTF_8);
                int parent = in.readInt();
                p.x = in.readFloat();
                p.y = in.readFloat();
                p.z = in.readFloat();
                p.data = new float[in.readInt() * 24];
                for (int j = 0; j < p.data.length; j++) p.data[j] = in.readFloat();
                all.add(p);
                if (parent < 0) model.roots.add(p);
                else all.get(parent).children.add(p);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load Zero-K model " + location, e);
        }
        return model;
    }
}
