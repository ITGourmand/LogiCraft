package io.github.itgourmand.logicraft.engine.editor.ui;

final class IoBlockTextures {
    static final String BLANK = "io_blank";

    private IoBlockTextures() {
    }

    static String forVariable(boolean input, boolean powered) {
        return (input ? "io_input" : "io_output") + (powered ? "_powered" : "");
    }
}
