package com.zerok.invasion.client;

import com.zerok.invasion.ZKInvasion;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ZKInvasion.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        ZKInvasion.UNITS.forEach((unit, type) ->
                event.registerEntityRenderer(type.get(), context -> new BotRenderer(context, unit)));
        event.registerEntityRenderer(ZKInvasion.SHELL.get(), NoopRenderer::new);
    }
}
