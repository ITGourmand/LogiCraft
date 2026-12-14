package io.github.itgourmand.logicraft.client;

import com.mojang.blaze3d.platform.Window;
import io.github.itgourmand.logicraft.LogiCraft;
import io.github.itgourmand.logicraft.engine.editor.ui.Painter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class MinecraftPainter implements Painter {
    private static final Map<String, Identifier> BLOCK_TEXTURES = new HashMap<>();
    private static final int BLOCK_TEXTURE_SIZE = 16;

    private final GuiGraphicsExtractor graphics;
    private final Font font;

    MinecraftPainter(GuiGraphicsExtractor graphics, Font font) {
        this.graphics = graphics;
        this.font = font;
    }

    @Override
    public void fill(int x0, int y0, int x1, int y1, int argb) {
        graphics.fill(x0, y0, x1, y1, argb);
    }

    @Override
    public void fill(float x0, float y0, float x1, float y1, int argb) {
        if (x0 == (int) x0 && y0 == (int) y0 && x1 == (int) x1 && y1 == (int) y1) {
            graphics.fill((int) x0, (int) y0, (int) x1, (int) y1, argb);
            return;
        }
        if (x1 <= x0 || y1 <= y0) return;
        graphics.pose().pushMatrix();
        // fill only takes whole units: a fractional rectangle is a unit square stretched by the pose.
        graphics.pose().translate(x0, y0);
        graphics.pose().scale(x1 - x0, y1 - y0);
        graphics.fill(0, 0, 1, 1, argb);
        graphics.pose().popMatrix();
    }

    @Override
    public void text(String text, int x, int y, int argb) {
        graphics.text(font, FormattedCharSequence.forward(text, Style.EMPTY), x, y, argb, false);
    }

    @Override
    public void blockTexture(String textureName, int x, int y, int size) {
        Identifier texture = BLOCK_TEXTURES.computeIfAbsent(textureName, name -> LogiCraft.id("textures/block/" + name + ".png"));
        float scale = size / (float) BLOCK_TEXTURE_SIZE;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0f, 0f, BLOCK_TEXTURE_SIZE, BLOCK_TEXTURE_SIZE, BLOCK_TEXTURE_SIZE, BLOCK_TEXTURE_SIZE);
        graphics.pose().popMatrix();
    }

    @Override
    public int textWidth(String text) {
        return font.width(text);
    }

    @Override
    public int lineHeight() {
        return font.lineHeight;
    }

    @Override
    public void pushClip(int x0, int y0, int x1, int y1) {
        graphics.enableScissor(x0, y0, x1, y1);
    }

    @Override
    public void popClip() {
        graphics.disableScissor();
    }

    @Override
    public void pushTransform(float translateX, float translateY, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(translateX, translateY);
        graphics.pose().scale(scale, scale);
    }

    @Override
    public void popTransform() {
        graphics.pose().popMatrix();
    }

    @Override
    public void tooltip(List<String> lines, int mouseX, int mouseY) {
        List<Component> components = new ArrayList<>(lines.size());
        for (String line : lines) components.add(Component.literal(line));
        graphics.setComponentTooltipForNextFrame(font, components, mouseX, Math.max(mouseY, MINIMUM_TOOLTIP_ANCHOR));
    }

    @Override
    public int realPixelsPerUnit() {
        Window window = Minecraft.getInstance().getWindow();
        return Math.max(1, Math.round(window.getWidth() / (float) Math.max(1, window.getGuiScaledWidth())));
    }

    // Minecraft pulls a tooltip back from the bottom edge but never from the top one.
    private static final int MINIMUM_TOOLTIP_ANCHOR = 16;
}
