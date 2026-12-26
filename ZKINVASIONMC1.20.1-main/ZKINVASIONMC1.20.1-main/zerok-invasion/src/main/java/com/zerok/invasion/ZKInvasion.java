package com.zerok.invasion;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(ZKInvasion.MODID)
public class ZKInvasion {
    public static final String MODID = "zerok";

    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MODID);

    public static final Map<UnitType, RegistryObject<EntityType<BotEntity>>> UNITS = new EnumMap<>(UnitType.class);
    public static final Map<String, RegistryObject<SoundEvent>> SOUND_MAP = new java.util.HashMap<>();
    public static final RegistryObject<EntityType<ShellEntity>> SHELL;

    static {
        for (UnitType unit : UnitType.values()) {
            UNITS.put(unit, ENTITIES.register(unit.id(), () -> EntityType.Builder
                    .<BotEntity>of(BotEntity::new, MobCategory.MISC)
                    .sized(unit.width, unit.height)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build(unit.id())));
        }
        SHELL = ENTITIES.register("shell", () -> EntityType.Builder
                .<ShellEntity>of(ShellEntity::new, MobCategory.MISC)
                .sized(0.25f, 0.25f)
                .clientTrackingRange(8)
                .updateInterval(1)
                .noSave()
                .build("shell"));
        for (String name : List.of("arty", "cannon", "cannon_hit", "disrupt", "emg", "heatray", "heavy_emg",
                "impulse", "laser", "lightning", "missile", "pulse", "rocket", "rocket_hit", "shotgun")) {
            SOUND_MAP.put(name, SOUNDS.register(name,
                    () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(MODID, name))));
        }
    }

    public ZKInvasion() {
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(this::attributes);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        MinecraftForge.EVENT_BUS.addListener(Director::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(Director::onRegisterCommands);
    }

    private void attributes(EntityAttributeCreationEvent event) {
        UNITS.forEach((unit, type) -> event.put(type.get(), BotEntity.attributes(unit).build()));
    }
}
