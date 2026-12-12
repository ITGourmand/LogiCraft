package io.github.itgourmand.logicraft.network;

import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.engine.editor.transfer.ChunkedTransfer;
import io.github.itgourmand.logicraft.engine.text.WholeCharacters;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class EditorPayloads {
    public static final int MAXIMUM_PART_BYTES = ChunkedTransfer.CLIENTBOUND_PART_BYTES;
    private static final int MAXIMUM_TEXT = 256;

    private EditorPayloads() {
    }

    public record OpenPart(BlockPos target, int transferId, int index, int count, byte[] bytes) implements CustomPacketPayload {
        public static final Type<OpenPart> TYPE = new Type<>(LogiCraft.id("editor_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenPart> STREAM_CODEC = StreamCodec.ofMember(OpenPart::write, OpenPart::read);

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeBlockPos(target);
            buffer.writeVarInt(transferId);
            buffer.writeVarInt(index);
            buffer.writeVarInt(count);
            buffer.writeByteArray(bytes);
        }

        private static OpenPart read(RegistryFriendlyByteBuf buffer) {
            return new OpenPart(buffer.readBlockPos(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readByteArray(MAXIMUM_PART_BYTES));
        }

        public ChunkedTransfer.Part part() {
            return new ChunkedTransfer.Part(transferId, index, count, bytes);
        }

        @Override
        public Type<OpenPart> type() {
            return TYPE;
        }
    }

    public record LiveState(BlockPos target, byte[] bytes) implements CustomPacketPayload {
        public static final Type<LiveState> TYPE = new Type<>(LogiCraft.id("editor_live"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LiveState> STREAM_CODEC = StreamCodec.ofMember(LiveState::write, LiveState::read);

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeBlockPos(target);
            buffer.writeByteArray(bytes);
        }

        private static LiveState read(RegistryFriendlyByteBuf buffer) {
            return new LiveState(buffer.readBlockPos(), buffer.readByteArray(MAXIMUM_PART_BYTES));
        }

        @Override
        public Type<LiveState> type() {
            return TYPE;
        }
    }

    public record Feedback(BlockPos target, int kind, String circuitHash, String messageKey, String argument) implements CustomPacketPayload {
        public static final int SAVED = 0;
        public static final int SAVE_FAILED = 1;
        public static final int INFORMATION = 2;
        public static final int ERROR = 3;
        public static final int CLOSE_SCREEN = 4;

        public static final Type<Feedback> TYPE = new Type<>(LogiCraft.id("editor_feedback"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Feedback> STREAM_CODEC = StreamCodec.ofMember(Feedback::write, Feedback::read);

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeBlockPos(target);
            buffer.writeVarInt(kind);
            buffer.writeUtf(circuitHash, 64);
            buffer.writeUtf(messageKey, MAXIMUM_TEXT);
            buffer.writeUtf(argument, 1024);
        }

        private static Feedback read(RegistryFriendlyByteBuf buffer) {
            return new Feedback(buffer.readBlockPos(), buffer.readVarInt(), buffer.readUtf(64), buffer.readUtf(MAXIMUM_TEXT), buffer.readUtf(1024));
        }

        @Override
        public Type<Feedback> type() {
            return TYPE;
        }
    }

    public record SavePart(BlockPos target, int transferId, int index, int count, byte[] bytes) implements CustomPacketPayload {
        public static final Type<SavePart> TYPE = new Type<>(LogiCraft.id("editor_save"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SavePart> STREAM_CODEC = StreamCodec.ofMember(SavePart::write, SavePart::read);

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeBlockPos(target);
            buffer.writeVarInt(transferId);
            buffer.writeVarInt(index);
            buffer.writeVarInt(count);
            buffer.writeByteArray(bytes);
        }

        private static SavePart read(RegistryFriendlyByteBuf buffer) {
            return new SavePart(buffer.readBlockPos(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readByteArray(ChunkedTransfer.SERVERBOUND_PART_BYTES));
        }

        public ChunkedTransfer.Part part() {
            return new ChunkedTransfer.Part(transferId, index, count, bytes);
        }

        @Override
        public Type<SavePart> type() {
            return TYPE;
        }
    }

    public record Action(BlockPos target, int action, String first, String second, int number) implements CustomPacketPayload {
        public static final int SCREEN_CLOSED = 0;
        public static final int SHOW_PROJECT_LIST = 1;
        public static final int CREATE_PROJECT = 2;
        public static final int RENAME_PROJECT = 3;
        public static final int DELETE_PROJECT = 4;
        public static final int OPEN_PROJECT = 5;
        public static final int LINK_PORT = 6;

        public static final Type<Action> TYPE = new Type<>(LogiCraft.id("editor_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> STREAM_CODEC = StreamCodec.ofMember(Action::write, Action::read);

        public static Action of(BlockPos target, int action, String first, String second) {
            return new Action(target, action, first, second, 0);
        }

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeBlockPos(target);
            buffer.writeVarInt(action);
            // Writing a longer text would throw and close the connection, and a pin of a Logisim file can have a label of any length.
            buffer.writeUtf(WholeCharacters.first(first, MAXIMUM_TEXT), MAXIMUM_TEXT);
            buffer.writeUtf(WholeCharacters.first(second, MAXIMUM_TEXT), MAXIMUM_TEXT);
            buffer.writeVarInt(number);
        }

        private static Action read(RegistryFriendlyByteBuf buffer) {
            return new Action(buffer.readBlockPos(), buffer.readVarInt(), buffer.readUtf(MAXIMUM_TEXT), buffer.readUtf(MAXIMUM_TEXT), buffer.readVarInt());
        }

        @Override
        public Type<Action> type() {
            return TYPE;
        }
    }
}
