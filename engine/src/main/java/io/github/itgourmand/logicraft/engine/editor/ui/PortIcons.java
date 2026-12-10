package io.github.itgourmand.logicraft.engine.editor.ui;

final class PortIcons {
    private static final int[] PALETTE = {0xFF3478E0, 0xFF2B2F36, 0xFF1D2026, 0xFF3A3F48, 0xFFFFFFFF, 0xFF8CC0FF, 0xFFE0782F, 0xFFFF5A2A};
    private static final String[] INPUT_PORT = {
            "aaaaaaaaaaaaaaaa",
            "abbbbbbbbbbbbbba",
            "abccccccacccccba",
            "abccccccacccccba",
            "abccccccacccccba",
            "abcccddddddcccba",
            "abcccddddddcccba",
            "abcccddddddcccba",
            "abaaaddddddaaaba",
            "abcccddddddcccba",
            "abcccddddddcccba",
            "abccccccacccccba",
            "abccccccacccccba",
            "abccccccacccccba",
            "abbbbbbbbbbbbbba",
            "aaaaaaaaaaaaaaaa",
    };
    private static final String[] INPUT_PORT_ON = {
            "aaaaaaaaaaaaaaaa",
            "abbbbbbbbbbbbbba",
            "abccccccecccccba",
            "abccccccecccccba",
            "abccccccecccccba",
            "abcccffffffcccba",
            "abcccffffffcccba",
            "abcccffffffcccba",
            "abeeeffffffeeeba",
            "abcccffffffcccba",
            "abcccffffffcccba",
            "abccccccecccccba",
            "abccccccecccccba",
            "abccccccecccccba",
            "abbbbbbbbbbbbbba",
            "aaaaaaaaaaaaaaaa",
    };
    private static final String[] OUTPUT_PORT = {
            "gggggggggggggggg",
            "gbbbbbbbbbbbbbbg",
            "gbccccccccccccbg",
            "gbccccccccccccbg",
            "gbccccccccccccbg",
            "gbcccddddddcccbg",
            "gbcccddddddcccbg",
            "gbgcgddddddgcgbg",
            "ggcgcddddddcgcgg",
            "gbcccddddddcccbg",
            "gbcccddddddcccbg",
            "gbccccccccccccbg",
            "gbccccccccccccbg",
            "gbccccccccccccbg",
            "gbbbbbbbbbbbbbbg",
            "gggggggggggggggg",
    };
    private static final String[] OUTPUT_PORT_ON = {
            "gggggggggggggggg",
            "gbbbbbbbbbbbbbbg",
            "gbccccccccccccbg",
            "gbccccccccccccbg",
            "gbccccccccccccbg",
            "gbccchhhhhhcccbg",
            "gbccchhhhhhcccbg",
            "gbecehhhhhhecebg",
            "gecechhhhhhceceg",
            "gbccchhhhhhcccbg",
            "gbccchhhhhhcccbg",
            "gbccccccccccccbg",
            "gbccccccccccccbg",
            "gbccccccccccccbg",
            "gbbbbbbbbbbbbbbg",
            "gggggggggggggggg",
    };

    private PortIcons() {
    }

    static void draw(Painter painter, boolean input, boolean powered, int x, int y) {
        String[] rows = input ? (powered ? INPUT_PORT_ON : INPUT_PORT) : (powered ? OUTPUT_PORT_ON : OUTPUT_PORT);
        for (int row = 0; row < rows.length; row++) {
            String line = rows[row];
            int column = 0;
            while (column < line.length()) {
                char code = line.charAt(column);
                int runStart = column;
                while (column < line.length() && line.charAt(column) == code) column++;
                painter.fill(x + runStart, y + row, x + column, y + row + 1, PALETTE[code - 'a']);
            }
        }
    }
}
