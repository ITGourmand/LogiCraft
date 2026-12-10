package io.github.itgourmand.logicraft.forge;

import io.github.itgourmand.logicraft.platform.PlatformHelper;
import io.github.itgourmand.logicraft.registry.BlockEntityFactory;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.PacketDistributor;

import java.nio.file.Path;
import java.util.Set;

public final class ForgePlatformHelper implements PlatformHelper {
    static Channel<CustomPacketPayload> editorChannel;

    @Override
    public Path gameDirectory() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        editorChannel.send(payload, PacketDistributor.PLAYER.with(player));
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        editorChannel.send(payload, PacketDistributor.SERVER.noArg());
    }

    @Override
    public <T extends BlockEntity> BlockEntityType<T> createBlockEntityType(BlockEntityFactory<T> factory, Block block) {
        return new BlockEntityType<>(factory::create, Set.of(block));
    }
}
