package io.github.itgourmand.logicraft.engine.circ;

public record LogisimVersion(int major, int minor, int release, int revision) implements Comparable<LogisimVersion> {
    public static final LogisimVersion CLASSIC_2_7_2 = new LogisimVersion(2, 7, 2, 0);

    public static LogisimVersion parse(String text) {
        if (text == null || text.isBlank()) return CLASSIC_2_7_2;
        String[] parts = text.trim().split("\\.");
        int[] numbers = new int[4];
        for (int partIndex = 0; partIndex < Math.min(parts.length, 4); partIndex++) {
            numbers[partIndex] = leadingInteger(parts[partIndex]);
        }
        return new LogisimVersion(numbers[0], numbers[1], numbers[2], numbers[3]);
    }

    private static int leadingInteger(String part) {
        int end = 0;
        while (end < part.length() && Character.isDigit(part.charAt(end))) end++;
        return end == 0 ? 0 : Integer.parseInt(part.substring(0, end));
    }

    public boolean isAtLeast(int major, int minor, int release, int revision) {
        return compareTo(new LogisimVersion(major, minor, release, revision)) >= 0;
    }

    @Override
    public int compareTo(LogisimVersion other) {
        if (major != other.major) return Integer.compare(major, other.major);
        if (minor != other.minor) return Integer.compare(minor, other.minor);
        if (release != other.release) return Integer.compare(release, other.release);
        return Integer.compare(revision, other.revision);
    }
}
