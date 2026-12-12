package io.github.itgourmand.logicraft.block;

import io.github.itgourmand.logicraft.circuit.RedstoneEncoding;
import io.github.itgourmand.logicraft.component.PortLink;
import io.github.itgourmand.logicraft.project.LogiCraftServer;
import io.github.itgourmand.logicraft.registry.LogiCraftContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Optional;

public class PortBlockEntity extends BlockEntity {
    private PortLink link;

    public PortBlockEntity(BlockPos position, BlockState state) {
        super(LogiCraftContent.PORT_ENTITY, position, state);
    }

    public Optional<PortLink> link() {
        return Optional.ofNullable(link);
    }

    public void setLink(PortLink newLink) {
        if (java.util.Objects.equals(link, newLink)) return;
        link = newLink;
        if (link == null) showBlank();
        else if (!link.hasPin()) showDisconnected();
        setChanged();
    }

    public PortMode mode() {
        return getBlockState().getValue(PortBlock.MODE);
    }

    public static Component displayName(PortLink link) {
        if (link == null) return Component.translatable("block.logicraft.port");
        if (!link.hasPin()) return Component.translatable("logicraft.port.named_project", link.projectName());
        return Component.translatable("logicraft.port.named", link.pinName(), link.projectName());
    }

    public ItemStack toItemStack() {
        ItemStack stack = new ItemStack(LogiCraftContent.PORT_ITEM);
        if (link != null) {
            stack.set(LogiCraftContent.PORT_LINK, link);
            stack.set(DataComponents.ITEM_NAME, displayName(link));
        }
        return stack;
    }

    public int readSignal(ServerLevel level) {
        BlockState state = getBlockState();
        int strongest = 0;
        for (Direction direction : Direction.values()) {
            if (!PortBlock.isFaceOpen(state, direction)) continue;
            strongest = Math.max(strongest, level.getSignal(getBlockPos().relative(direction), direction));
            if (strongest >= RedstoneEncoding.MAXIMUM_SIGNAL) return RedstoneEncoding.MAXIMUM_SIGNAL;
        }
        return strongest;
    }

    public void showBlank() {
        showState(PortMode.BLANK, false, 0);
    }

    public void showDisconnected() {
        showState(mode(), false, 0);
    }

    public void showUnpowered() {
        showState(mode(), getBlockState().getValue(PortBlock.CONNECTED), 0);
    }

    public void showConnected(PortMode mode, int power) {
        showState(mode, true, power);
    }

    private void showState(PortMode mode, boolean connected, int power) {
        if (level == null || isRemoved()) return;
        BlockState state = getBlockState();
        if (!state.hasProperty(PortBlock.MODE)) return;
        BlockState shown = state.setValue(PortBlock.MODE, mode)
                .setValue(PortBlock.CONNECTED, connected && mode != PortMode.BLANK)
                .setValue(PortBlock.POWER, power);
        if (shown == state) return;
        boolean givesOff = state.getValue(PortBlock.MODE) == PortMode.OUTPUT || mode == PortMode.OUTPUT;
        level.setBlock(getBlockPos(), shown, givesOff ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS);
    }

    void serverTick(ServerLevel level) {
        LogiCraftServer.of(level.getServer()).portTicked(this, level);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (link != null) output.store("link", PortLink.CODEC, link);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        link = input.read("link", PortLink.CODEC).orElse(null);
    }
}
