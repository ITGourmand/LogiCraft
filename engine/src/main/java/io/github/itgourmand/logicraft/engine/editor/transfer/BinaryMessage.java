package io.github.itgourmand.logicraft.engine.editor.transfer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

public final class BinaryMessage {
    public static final int MAXIMUM_TEXT_BYTES = 8 * 1024 * 1024;

    private BinaryMessage() {
    }

    public static final class Writer {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final DataOutputStream output = new DataOutputStream(bytes);

        public Writer text(String value) {
            byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
            varInt(encoded.length);
            write(encoded);
            return this;
        }

        public Writer varInt(int value) {
            int remaining = value;
            try {
                while ((remaining & ~0x7F) != 0) {
                    output.writeByte((remaining & 0x7F) | 0x80);
                    remaining >>>= 7;
                }
                output.writeByte(remaining);
            } catch (IOException impossible) {
                throw new UncheckedIOException(impossible);
            }
            return this;
        }

        public Writer signedVarInt(int value) {
            return varInt((value << 1) ^ (value >> 31));
        }

        public Writer bool(boolean value) {
            return varInt(value ? 1 : 0);
        }

        public Writer longValue(long value) {
            try {
                output.writeLong(value);
            } catch (IOException impossible) {
                throw new UncheckedIOException(impossible);
            }
            return this;
        }

        private void write(byte[] data) {
            try {
                output.write(data);
            } catch (IOException impossible) {
                throw new UncheckedIOException(impossible);
            }
        }

        public byte[] toCompressedBytes() {
            return compress(bytes.toByteArray());
        }
    }

    public static final class Reader {
        private final DataInputStream input;

        public Reader(byte[] compressed, int maximumBytes) throws IOException {
            this.input = new DataInputStream(new ByteArrayInputStream(decompress(compressed, maximumBytes)));
        }

        public String text() throws IOException {
            int length = varInt();
            if (length < 0 || length > MAXIMUM_TEXT_BYTES) throw new IOException("Text too long: " + length);
            byte[] encoded = input.readNBytes(length);
            if (encoded.length != length) throw new IOException("Truncated text");
            return new String(encoded, StandardCharsets.UTF_8);
        }

        public int varInt() throws IOException {
            int value = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int next = input.readUnsignedByte();
                value |= (next & 0x7F) << shift;
                if ((next & 0x80) == 0) return value;
            }
            throw new IOException("VarInt too long");
        }

        public int signedVarInt() throws IOException {
            int encoded = varInt();
            return (encoded >>> 1) ^ -(encoded & 1);
        }

        public boolean bool() throws IOException {
            return varInt() != 0;
        }

        public long longValue() throws IOException {
            return input.readLong();
        }
    }

    public static byte[] compress(byte[] raw) {
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try {
            deflater.setInput(raw);
            deflater.finish();
            ByteArrayOutputStream compressed = new ByteArrayOutputStream(Math.max(64, raw.length / 4));
            byte[] buffer = new byte[8192];
            while (!deflater.finished()) compressed.write(buffer, 0, deflater.deflate(buffer));
            return compressed.toByteArray();
        } finally {
            deflater.end();
        }
    }

    public static byte[] decompress(byte[] compressed, int maximumBytes) throws IOException {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            ByteArrayOutputStream raw = new ByteArrayOutputStream(Math.min(maximumBytes, Math.max(256, compressed.length * 4)));
            byte[] buffer = new byte[8192];
            while (!inflater.finished()) {
                int produced = inflater.inflate(buffer);
                if (produced == 0 && (inflater.needsInput() || inflater.needsDictionary())) throw new IOException("Truncated compressed data");
                if (raw.size() + produced > maximumBytes) throw new IOException("Message larger than " + maximumBytes + " bytes");
                raw.write(buffer, 0, produced);
            }
            return raw.toByteArray();
        } catch (DataFormatException corrupted) {
            throw new IOException("Corrupted compressed data", corrupted);
        } finally {
            inflater.end();
        }
    }
}
