package io.github.itgourmand.logicraft.engine.editor.transfer;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ChunkedTransfer {
    public static final int SERVERBOUND_PART_BYTES = 24 * 1024;
    public static final int CLIENTBOUND_PART_BYTES = 256 * 1024;
    public static final int MAXIMUM_PARTS = 512;

    private ChunkedTransfer() {
    }

    public record Part(int transferId, int index, int count, byte[] bytes) {
    }

    public static List<Part> split(int transferId, byte[] message, int partBytes) {
        int count = Math.max(1, (message.length + partBytes - 1) / partBytes);
        if (count > MAXIMUM_PARTS) throw new IllegalArgumentException("Message too large: " + message.length + " bytes");
        List<Part> parts = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            int start = index * partBytes;
            parts.add(new Part(transferId, index, count, Arrays.copyOfRange(message, start, Math.min(message.length, start + partBytes))));
        }
        return parts;
    }

    public static final class Assembler {
        private final int maximumBytes;
        private int transferId = Integer.MIN_VALUE;
        private int expectedCount;
        private int nextIndex;
        private ByteArrayOutputStream collected;

        public Assembler(int maximumBytes) {
            this.maximumBytes = maximumBytes;
        }

        public byte[] accept(Part part) {
            if (part.count() < 1 || part.count() > MAXIMUM_PARTS || part.index() < 0 || part.index() >= part.count()) {
                reset();
                return null;
            }
            if (part.index() == 0) {
                transferId = part.transferId();
                expectedCount = part.count();
                nextIndex = 0;
                collected = new ByteArrayOutputStream();
            }
            if (collected == null || part.transferId() != transferId || part.count() != expectedCount || part.index() != nextIndex) {
                reset();
                return null;
            }
            if (collected.size() + part.bytes().length > maximumBytes) {
                reset();
                return null;
            }
            collected.writeBytes(part.bytes());
            nextIndex++;
            if (nextIndex < expectedCount) return null;
            byte[] message = collected.toByteArray();
            reset();
            return message;
        }

        private void reset() {
            collected = null;
            transferId = Integer.MIN_VALUE;
            expectedCount = 0;
            nextIndex = 0;
        }
    }
}
