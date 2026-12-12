package io.github.itgourmand.logicraft.registry;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.block.LogicCoreBlock;
import io.github.itgourmand.logicraft.block.LogicCoreBlockEntity;
import io.github.itgourmand.logicraft.block.PortBlock;
import io.github.itgourmand.logicraft.block.PortBlockEntity;
import io.github.itgourmand.logicraft.component.PortLink;
import io.github.itgourmand.logicraft.platform.Services;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.List;

public final class LogiCraftContent {
    public static DataComponentType<PortLink> PORT_LINK;

    public static Block LOGIC_CORE;
    public static Block PORT;

    public static Item LOGIC_CORE_ITEM;
    public static Item PORT_ITEM;

    public static BlockEntityType<LogicCoreBlockEntity> LOGIC_CORE_ENTITY;
    public static BlockEntityType<PortBlockEntity> PORT_ENTITY;

    private LogiCraftContent() {
    }

    public static void registerEverything(RegistrationSink sink) {
        registerComponents(sink);
        registerBlocks(sink);
        registerItems(sink);
        registerBlockEntities(sink);
    }

    public static void registerFor(ResourceKey<? extends Registry<?>> registryKey, RegistrationSink sink) {
        if (registryKey.equals(Registries.DATA_COMPONENT_TYPE)) registerComponents(sink);
        else if (registryKey.equals(Registries.BLOCK)) registerBlocks(sink);
        else if (registryKey.equals(Registries.ITEM)) registerItems(sink);
        else if (registryKey.equals(Registries.BLOCK_ENTITY_TYPE)) registerBlockEntities(sink);
    }

    public static List<Item> creativeItems() {
        return List.of(LOGIC_CORE_ITEM, PORT_ITEM);
    }

    private static void registerComponents(RegistrationSink sink) {
        sink.register(Registries.DATA_COMPONENT_TYPE, LogiCraft.id("port_link"), () -> PORT_LINK =
                DataComponentType.<PortLink>builder().persistent(PortLink.CODEC).networkSynchronized(PortLink.STREAM_CODEC).build());
    }

    private static void registerBlocks(RegistrationSink sink) {
        sink.register(Registries.BLOCK, LogiCraft.id("logic_core"), () -> LOGIC_CORE =
                new LogicCoreBlock(blockProperties("logic_core").mapColor(MapColor.COLOR_BLACK).strength(2.0f).sound(SoundType.METAL)));
        sink.register(Registries.BLOCK, LogiCraft.id("port"), () -> PORT =
                new PortBlock(blockProperties("port").mapColor(MapColor.COLOR_BLACK).strength(1.0f).sound(SoundType.METAL)
                        .lightLevel(PortBlock::lightEmission).isRedstoneConductor(PortBlock::neverPassesPowerOn)));
    }

    private static void registerItems(RegistrationSink sink) {
        sink.register(Registries.ITEM, LogiCraft.id("logic_core"), () -> LOGIC_CORE_ITEM = new BlockItem(LOGIC_CORE, itemProperties("logic_core")));
        sink.register(Registries.ITEM, LogiCraft.id("port"), () -> PORT_ITEM = new BlockItem(PORT, itemProperties("port")));
    }

    private static void registerBlockEntities(RegistrationSink sink) {
        sink.register(Registries.BLOCK_ENTITY_TYPE, LogiCraft.id("logic_core"), () -> LOGIC_CORE_ENTITY =
                Services.PLATFORM.createBlockEntityType(LogicCoreBlockEntity::new, LOGIC_CORE));
        sink.register(Registries.BLOCK_ENTITY_TYPE, LogiCraft.id("port"), () -> PORT_ENTITY =
                Services.PLATFORM.createBlockEntityType(PortBlockEntity::new, PORT));
    }

    private static BlockBehaviour.Properties blockProperties(String name) {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, LogiCraft.id(name)));
    }

    private static Item.Properties itemProperties(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, LogiCraft.id(name))).useBlockDescriptionPrefix();
    }
}
