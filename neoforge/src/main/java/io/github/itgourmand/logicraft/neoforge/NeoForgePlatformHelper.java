package io.github.itgourmand.logicraft.neoforge;

import io.github.itgourmand.logicraft.platform.PlatformHelper;
import io.github.itgourmand.logicraft.registry.BlockEntityFactory;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Path;

public final class NeoForgePlatformHelper implements PlatformHelper {
    private static final boolean ONLY_OPERATORS_MAY_LOAD_BLOCK_ENTITY_DATA = false;

    @Override
    public Path gameDirectory() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }

    @Override
    public <T extends BlockEntity> BlockEntityType<T> createBlockEntityType(BlockEntityFactory<T> factory, Block block) {
        return new BlockEntityType<>(factory::create, ONLY_OPERATORS_MAY_LOAD_BLOCK_ENTITY_DATA, block);
    }
}
