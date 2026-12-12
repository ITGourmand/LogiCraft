package io.github.itgourmand.logicraft.engine.text;

/** Cuts and cleans text without ever leaving half of a character that takes two Java chars, such as an emoji. */
public final class WholeCharacters {
    private WholeCharacters() {
    }

    public static String first(String text, int maximumLength) {
        if (text.length() <= maximumLength) return text;
        int end = Math.max(0, maximumLength);
        if (end > 0 && Character.isHighSurrogate(text.charAt(end - 1)) && Character.isLowSurrogate(text.charAt(end))) end--;
        return text.substring(0, end);
    }

    public static String withoutHalves(String text) {
        StringBuilder whole = null;
        for (int index = 0; index < text.length(); index++) {
            char current = text.charAt(index);
            boolean pairStart = Character.isHighSurrogate(current) && index + 1 < text.length() && Character.isLowSurrogate(text.charAt(index + 1));
            if (pairStart) {
                if (whole != null) whole.append(current).append(text.charAt(index + 1));
                index++;
            } else if (Character.isSurrogate(current)) {
                if (whole == null) whole = new StringBuilder(text.length()).append(text, 0, index);
            } else if (whole != null) {
                whole.append(current);
            }
        }
        return whole == null ? text : whole.toString();
    }
}
