package com.example.gateguardian;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(GateGuardianMod.MODID)
public class GateGuardianMod {
    public static final String MODID = "gateguardian";

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, MODID);

    public static final RegistryObject<EntityType<GateGuardianEntity>> GUARDIAN =
            ENTITIES.register("gate_guardian", () -> EntityType.Builder
                    .<GateGuardianEntity>of(GateGuardianEntity::new, MobCategory.MONSTER)
                    .sized(2.2F, 6.0F).fireImmune().clientTrackingRange(10).updateInterval(1)
                    .build("gate_guardian"));

    public static final RegistryObject<EntityType<HolyPillarEntity>> PILLAR =
            ENTITIES.register("holy_pillar", () -> EntityType.Builder
                    .<HolyPillarEntity>of(HolyPillarEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F).fireImmune().noSave().clientTrackingRange(8)
                    .build("holy_pillar"));

    public static final RegistryObject<Item> GUARDIAN_EGG =
            ITEMS.register("gate_guardian_spawn_egg", () ->
                    new ForgeSpawnEggItem(GUARDIAN, 0xFFF3D0, 0xFFB020, new Item.Properties()));

    public static final RegistryObject<Item> FLAMING_SWORD =
            ITEMS.register("flaming_sword", FlamingSwordItem::new);

    public GateGuardianMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener(this::attributes);
        bus.addListener(this::creativeTabs);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, GuardianConfig.SPEC);
    }

    private void attributes(EntityAttributeCreationEvent event) {
        event.put(GUARDIAN.get(), GateGuardianEntity.createAttributes().build());
    }

    private void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) event.accept(GUARDIAN_EGG);
        if (event.getTabKey() == CreativeModeTabs.COMBAT) event.accept(FLAMING_SWORD);
    }
}
