package io.github.itgourmand.logicraft.block;

import io.github.itgourmand.logicraft.component.PortLink;
import io.github.itgourmand.logicraft.project.ProjectSessions;
import io.github.itgourmand.logicraft.registry.LogiCraftContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;
import java.util.Map;

public class PortBlock extends Block implements EntityBlock {
    public static final EnumProperty<PortMode> MODE = EnumProperty.create("mode", PortMode.class);
    public static final BooleanProperty CONNECTED = BooleanProperty.create("connected");
    public static final IntegerProperty POWER = BlockStateProperties.POWER;
    private static final int LIGHT_WHILE_POWERED = 15;
    private static final Map<Direction, BooleanProperty> FACES = Map.of(
            Direction.NORTH, BlockStateProperties.NORTH, Direction.SOUTH, BlockStateProperties.SOUTH,
            Direction.EAST, BlockStateProperties.EAST, Direction.WEST, BlockStateProperties.WEST,
            Direction.UP, BlockStateProperties.UP, Direction.DOWN, BlockStateProperties.DOWN);

    public PortBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(MODE, PortMode.BLANK).setValue(CONNECTED, false).setValue(POWER, 0);
        for (BooleanProperty face : FACES.values()) state = state.setValue(face, true);
        registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MODE, CONNECTED, POWER);
        for (BooleanProperty face : FACES.values()) builder.add(face);
    }

    public static boolean isFaceOpen(BlockState state, Direction face) {
        BooleanProperty property = FACES.get(face);
        return !state.hasProperty(property) || state.getValue(property);
    }

    public static boolean isPowered(BlockState state) {
        return state.getValue(CONNECTED) && state.getValue(POWER) > 0;
    }

    public static int lightEmission(BlockState state) {
        return isPowered(state) ? LIGHT_WHILE_POWERED : 0;
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    // Like a block of redstone: what powers an IO is read by that IO alone, never handed to the blocks around it.
    public static boolean neverPassesPowerOn(BlockState state, BlockGetter level, BlockPos position) {
        return false;
    }

    // The direction points from the asking block towards this port, so the touched face is its opposite.
    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos position, Direction direction) {
        if (state.getValue(MODE) != PortMode.OUTPUT || !state.getValue(CONNECTED) || !isFaceOpen(state, direction.getOpposite())) return 0;
        return state.getValue(POWER);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos position, BlockState state) {
        return new PortBlockEntity(position, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != LogiCraftContent.PORT_ENTITY) return null;
        return (tickLevel, tickPosition, tickState, blockEntity) -> ((PortBlockEntity) blockEntity).serverTick((ServerLevel) tickLevel);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos position, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, position, state, placer, stack);
        PortLink link = stack.get(LogiCraftContent.PORT_LINK);
        if (link != null && level.getBlockEntity(position) instanceof PortBlockEntity port) port.setLink(link);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos position, Player player, BlockHitResult hit) {
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown()) {
            Direction face = hit.getDirection();
            level.setBlock(position, state.setValue(FACES.get(face), !isFaceOpen(state, face)), Block.UPDATE_ALL);
        } else if (level.getBlockEntity(position) instanceof PortBlockEntity port) {
            ProjectSessions.openPortSetup(port, serverPlayer);
        }
        return InteractionResult.SUCCESS;
    }

    // The IO keeps its link whatever breaks it: a player, an explosion, a command.
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder parameters) {
        BlockEntity broken = parameters.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        return List.of(broken instanceof PortBlockEntity port ? port.toItemStack() : new ItemStack(LogiCraftContent.PORT_ITEM));
    }
}
