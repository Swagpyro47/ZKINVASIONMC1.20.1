package com.zerok.invasion.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.zerok.invasion.BotEntity;
import com.zerok.invasion.UnitType;
import com.zerok.invasion.ZKInvasion;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

public class BotRenderer extends EntityRenderer<BotEntity> {
    private final UnitType unit;
    private final ResourceLocation texture;
    private ZKModel model;

    /** Per-frame animation state and draw settings. */
    private record Frame(float walk, float swing, float aim, float spin, VertexConsumer out,
                         int light, int overlay, float r, float g, float b, float a) {}

    public BotRenderer(EntityRendererProvider.Context context, UnitType unit) {
        super(context);
        this.unit = unit;
        this.texture = new ResourceLocation(ZKInvasion.MODID, "textures/zk/" + unit.id() + ".png");
        this.shadowRadius = unit == UnitType.WRECK ? 0 : unit.width / 2;
    }

    @Override
    public ResourceLocation getTextureLocation(BotEntity entity) {
        return texture;
    }

    @Override
    public void render(BotEntity bot, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (model == null) model = ZKModel.load(unit.id());
        float body = Mth.rotLerp(partial, bot.yBodyRotO, bot.yBodyRot);
        float head = Mth.rotLerp(partial, bot.yHeadRotO, bot.yHeadRot);
        float built = bot.built();
        boolean translucent = built < 1f || bot.isCloaked();

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-body));
        if (bot.deathTime > 0 && !unit.isBuilding()) {
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(1f, (bot.deathTime + partial) / 20f) * 80f));
        }
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        if (built < 1f) pose.scale(1f, Math.max(0.1f, built), 1f);

        float r = 1, g = 1, b = 1, a = 1;
        if (bot.isCloaked()) a = 0.12f;
        if (built < 1f) { r = 0.3f; b = 0.4f; a = 0.35f + 0.5f * built; }

        var type = translucent ? RenderType.entityTranslucent(texture) : RenderType.entityCutoutNoCull(texture);
        boolean factoryBusy = unit.isFactory() && bot.isWorking();
        Frame frame = new Frame(
                unit.isBuilding() ? 0 : bot.walkAnimation.position(partial),
                unit.isBuilding() ? 0 : Math.min(1f, bot.walkAnimation.speed(partial)),
                unit.isBuilding() ? 0 : Mth.wrapDegrees(head - body),
                factoryBusy ? (bot.tickCount + partial) * 4f : 0,
                buffers.getBuffer(type), light,
                OverlayTexture.pack(OverlayTexture.u(0f), OverlayTexture.v(bot.hurtTime > 0 || bot.deathTime > 0)),
                r, g, b, a);
        for (ZKModel.Piece piece : model.roots) draw(piece, pose, frame);
        pose.popPose();
        super.render(bot, yaw, partial, pose, buffers, light);
    }

    private void draw(ZKModel.Piece piece, PoseStack pose, Frame f) {
        pose.pushPose();
        pose.translate(piece.x, piece.y, piece.z);
        animate(piece.name, pose, f);

        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float[] d = piece.data;
        for (int tri = 0; tri < d.length; tri += 24) {
            // Entity render types take quads, so repeat the last corner.
            for (int corner = 0; corner < 4; corner++) {
                int i = tri + Math.min(corner, 2) * 8;
                f.out.vertex(m, d[i], d[i + 1], d[i + 2])
                        .color(f.r, f.g, f.b, f.a)
                        .uv(d[i + 6], d[i + 7])
                        .overlayCoords(f.overlay)
                        .uv2(f.light)
                        .normal(n, d[i + 3], d[i + 4], d[i + 5])
                        .endVertex();
            }
        }
        for (ZKModel.Piece child : piece.children) draw(child, pose, f);
        pose.popPose();
    }

    /** Procedural replacement for Zero-K's Lua animation scripts, keyed on piece names. */
    private void animate(String name, PoseStack pose, Frame f) {
        if (!unit.turretPiece.isEmpty() && name.equals(unit.turretPiece)) {
            pose.mulPose(Axis.YP.rotationDegrees(unit.isBuilding() ? f.spin : -f.aim));
        }
        if (unit.isBuilding()) return;
        if (unit.chassis == UnitType.Chassis.ROVER) {
            if (name.contains("wheel")) pose.mulPose(Axis.XP.rotation(f.walk * 1.5f));
            return;
        }
        boolean thigh = name.endsWith("thigh") || name.startsWith("hip") && !name.equals("hips")
                || name.matches("[lr][fb]?leg");
        boolean shin = name.endsWith("shin") || name.startsWith("calf") || name.matches("[lr][fb]?foot");
        if (!thigh && !shin) return;

        boolean left = name.startsWith("l") || name.endsWith("left");
        boolean back = name.length() > 1 && name.charAt(1) == 'b';
        float phase = (left ^ back) ? 0 : Mth.PI;
        float cycle = f.walk * 0.8f + phase;
        if (thigh) pose.mulPose(Axis.XP.rotation(Mth.sin(cycle) * 0.55f * f.swing));
        else pose.mulPose(Axis.XP.rotation(Math.max(0, Mth.cos(cycle)) * 0.45f * f.swing));
    }
}
