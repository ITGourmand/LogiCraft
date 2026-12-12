package io.github.itgourmand.logicraft.engine.editor;

import io.github.itgourmand.logicraft.engine.text.WholeCharacters;

import java.util.List;

public sealed interface AttributeSpec {
    String name();

    String step(String current, int direction);

    default boolean isTyped() {
        return false;
    }

    default String normalize(String typed) {
        return typed;
    }

    record Choice(String name, List<String> values) implements AttributeSpec {
        @Override
        public String step(String current, int direction) {
            int index = values.indexOf(current);
            if (index < 0) return values.get(0);
            return values.get(Math.floorMod(index + direction, values.size()));
        }
    }

    record Number(String name, int minimum, int maximum) implements AttributeSpec {
        @Override
        public String step(String current, int direction) {
            int value;
            try {
                value = Integer.parseInt(current.trim());
            } catch (NumberFormatException | NullPointerException unreadable) {
                value = minimum;
            }
            return String.valueOf(Math.max(minimum, Math.min(maximum, value + direction)));
        }

        @Override
        public boolean isTyped() {
            return true;
        }

        @Override
        public String normalize(String typed) {
            try {
                return String.valueOf(Math.max(minimum, Math.min(maximum, Integer.parseInt(typed.trim()))));
            } catch (NumberFormatException unreadable) {
                return null;
            }
        }
    }

    record Toggle(String name) implements AttributeSpec {
        @Override
        public String step(String current, int direction) {
            return Boolean.parseBoolean(current) ? "false" : "true";
        }
    }

    record Text(String name, int maximumLength) implements AttributeSpec {
        @Override
        public String step(String current, int direction) {
            return current;
        }

        @Override
        public boolean isTyped() {
            return true;
        }

        @Override
        public String normalize(String typed) {
            String cleaned = WholeCharacters.withoutHalves(typed).replace('\n', ' ').replace('\r', ' ').strip();
            return WholeCharacters.first(cleaned, maximumLength);
        }
    }

    record HexValue(String name, String widthAttribute) implements AttributeSpec {
        @Override
        public String step(String current, int direction) {
            return format(parse(current) + direction);
        }

        @Override
        public boolean isTyped() {
            return true;
        }

        @Override
        public String normalize(String typed) {
            String trimmed = typed.trim().toLowerCase();
            try {
                long value = trimmed.startsWith("0x") ? Long.parseLong(trimmed.substring(2), 16) : Long.parseLong(trimmed);
                return format(value);
            } catch (NumberFormatException unreadable) {
                return null;
            }
        }

        static long parse(String text) {
            if (text == null) return 0;
            String trimmed = text.trim().toLowerCase();
            try {
                return trimmed.startsWith("0x") ? Long.parseLong(trimmed.substring(2), 16) : Long.parseLong(trimmed);
            } catch (NumberFormatException unreadable) {
                return 0;
            }
        }

        static String format(long value) {
            return "0x" + Long.toHexString(value & 0xFFFFFFFFL);
        }
    }
}
