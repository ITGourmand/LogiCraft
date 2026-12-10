package io.github.itgourmand.logicraft.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

public record PortLink(UUID projectId, String projectName, String pinName) {
    public static final Codec<PortLink> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("project").forGetter(PortLink::projectId),
            Codec.STRING.optionalFieldOf("project_name", "").forGetter(PortLink::projectName),
            Codec.STRING.optionalFieldOf("pin", "").forGetter(PortLink::pinName)
    ).apply(instance, PortLink::new));

    public static final StreamCodec<ByteBuf, PortLink> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PortLink::projectId,
            ByteBufCodecs.STRING_UTF8, PortLink::projectName,
            ByteBufCodecs.STRING_UTF8, PortLink::pinName,
            PortLink::new);

    public boolean hasPin() {
        return !pinName.isEmpty();
    }

    public PortLink withProjectName(String newProjectName) {
        return new PortLink(projectId, newProjectName, pinName);
    }

    public PortLink withoutPin() {
        return new PortLink(projectId, projectName, "");
    }
}
