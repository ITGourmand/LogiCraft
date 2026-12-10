package io.github.itgourmand.logicraft.engine.catalog;

import io.github.itgourmand.logicraft.engine.geometry.Facing;

import java.util.Map;

public final class AttributeReader {
    private final Map<String, String> rawAttributes;
    private final String componentDescription;

    public AttributeReader(Map<String, String> rawAttributes, String componentDescription) {
        this.rawAttributes = rawAttributes;
        this.componentDescription = componentDescription;
    }

    public boolean has(String name) {
        return rawAttributes.containsKey(name);
    }

    public String text(String name, String defaultValue) {
        String value = rawAttributes.get(name);
        return value == null ? defaultValue : value;
    }

    public Facing facing(String name, Facing defaultValue) {
        String value = rawAttributes.get(name);
        if (value == null) return defaultValue;
        try {
            return Facing.parse(value);
        } catch (IllegalArgumentException badValue) {
            throw invalid(name, value);
        }
    }

    public int bitWidth(String name, int defaultValue) {
        int width = decimal(name, defaultValue);
        if (width < 1 || width > 32) throw invalid(name, String.valueOf(width));
        return width;
    }

    public int decimal(String name, int defaultValue) {
        String value = rawAttributes.get(name);
        if (value == null) return defaultValue;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException badNumber) {
            throw invalid(name, value);
        }
    }

    public int hexadecimal(String name, int defaultValue) {
        String value = rawAttributes.get(name);
        if (value == null) return defaultValue;
        String trimmed = value.trim();
        try {
            if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
                return (int) Long.parseLong(trimmed.substring(2), 16);
            }
            return (int) Long.parseLong(trimmed);
        } catch (NumberFormatException badNumber) {
            throw invalid(name, value);
        }
    }

    public boolean bool(String name, boolean defaultValue) {
        String value = rawAttributes.get(name);
        if (value == null) return defaultValue;
        return Boolean.parseBoolean(value.trim());
    }

    public String option(String name, String defaultValue, String... allowedValues) {
        String value = rawAttributes.get(name);
        if (value == null) return defaultValue;
        String trimmed = value.trim();
        for (String allowed : allowedValues) {
            if (allowed.equals(trimmed)) return trimmed;
        }
        throw invalid(name, value);
    }

    private UnsupportedCircuitException invalid(String name, String value) {
        return new UnsupportedCircuitException("Invalid value '" + value + "' for attribute '" + name + "' of " + componentDescription);
    }
}
