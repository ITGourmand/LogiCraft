package io.github.itgourmand.logicraft.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.itgourmand.logicraft.project.LogiCraftServer;
import io.github.itgourmand.logicraft.registry.LogiCraftContent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class LogicCoreBlockEntity extends BlockEntity {
    public record LegacyCircuit(String circuitHash, String label, String sourceFileName, int clockTicks) {
        static final Codec<LegacyCircuit> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.optionalFieldOf("circuit", "").forGetter(LegacyCircuit::circuitHash),
                Codec.STRING.optionalFieldOf("label", "").forGetter(LegacyCircuit::label),
                Codec.STRING.optionalFieldOf("source", "").forGetter(LegacyCircuit::sourceFileName),
                Codec.INT.optionalFieldOf("clock_ticks", 1).forGetter(LegacyCircuit::clockTicks)
        ).apply(instance, LegacyCircuit::new));
    }

    private LegacyCircuit legacy;

    public LogicCoreBlockEntity(BlockPos position, BlockState state) {
        super(LogiCraftContent.LOGIC_CORE_ENTITY, position, state);
    }

    void serverTick(ServerLevel level) {
        LogiCraftServer server = LogiCraftServer.of(level.getServer());
        if (legacy != null) {
            if (!legacy.circuitHash().isEmpty()) server.adoptLegacyCircuit(legacy);
            legacy = null;
            setChanged();
        }
        server.stepIfNeeded();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (legacy != null) output.store("core", LegacyCircuit.CODEC, legacy);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        legacy = input.read("core", LegacyCircuit.CODEC).orElse(null);
    }
}
