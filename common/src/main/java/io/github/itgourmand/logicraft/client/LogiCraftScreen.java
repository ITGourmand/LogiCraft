package io.github.itgourmand.logicraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.itgourmand.logicraft.engine.editor.ui.EditorInput;
import io.github.itgourmand.logicraft.engine.editor.ui.ScreenView;
import io.github.itgourmand.logicraft.network.EditorPayloads;
import io.github.itgourmand.logicraft.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class LogiCraftScreen extends Screen {
    private static final int TEXT_INPUT_MAXIMUM_LENGTH = 256;
    private static final int TEXT_INPUT_MINIMUM_SIZE = 10;

    private final BlockPos target;
    private final ScreenView view;
    private final Runnable actionReplacingClose;
    private final Screen parent;
    private boolean serverAlreadyKnowsItClosed;
    // Never drawn: focusing a text box is what turns on Minecraft's text input and the input method window.
    private EditBox hiddenTextInputFocus;

    LogiCraftScreen(Component title, BlockPos target, ScreenView view, Runnable actionReplacingClose) {
        this(title, target, view, actionReplacingClose, null);
    }

    private LogiCraftScreen(Component title, BlockPos target, ScreenView view, Runnable actionReplacingClose, Screen parent) {
        super(title);
        this.target = target;
        this.view = view;
        this.actionReplacingClose = actionReplacingClose;
        this.parent = parent;
    }

    /** A screen of the client alone, such as the settings opened from the mod list: no block, no server, back to parent when closed. */
    static LogiCraftScreen withoutBlock(Component title, ScreenView view, Screen parent) {
        return new LogiCraftScreen(title, null, view, null, parent);
    }

    private boolean tiedToBlock() {
        return target != null;
    }

    public BlockPos target() {
        return target;
    }

    public ScreenView view() {
        return view;
    }

    void replacedByServer() {
        serverAlreadyKnowsItClosed = true;
    }

    void closeWithoutTellingServer() {
        serverAlreadyKnowsItClosed = true;
        super.onClose();
    }

    @Override
    protected void init() {
        EditorClient.loadColorsOnce();
        view.resize(this.width, this.height);
        hiddenTextInputFocus = new EditBox(this.font, 0, 0, TEXT_INPUT_MINIMUM_SIZE, TEXT_INPUT_MINIMUM_SIZE, Component.empty());
        hiddenTextInputFocus.setMaxLength(TEXT_INPUT_MAXIMUM_LENGTH);
        addWidget(hiddenTextInputFocus);
    }

    private void focusTextInputWhileViewEditsText() {
        if (hiddenTextInputFocus == null) return;
        boolean editing = view.isEditingText();
        if (editing && getFocused() != hiddenTextInputFocus) {
            int[] area = view.textFieldArea();
            hiddenTextInputFocus.setX(area[0]);
            hiddenTextInputFocus.setY(area[1]);
            hiddenTextInputFocus.setWidth(Math.max(TEXT_INPUT_MINIMUM_SIZE, area[2]));
            setFocused(hiddenTextInputFocus);
        } else if (!editing && getFocused() == hiddenTextInputFocus) {
            setFocused(null);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (!tiedToBlock()) super.extractBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        view.resize(this.width, this.height);
        view.render(new MinecraftPainter(graphics, this.font), mouseX, mouseY, System.currentTimeMillis());
        focusTextInputWhileViewEditsText();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean used = view.mousePressed(event.x(), event.y(), editorButton(event.button()), heldModifiers(), doubleClick);
        focusTextInputWhileViewEditsText();
        return used;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return view.mouseReleased(event.x(), event.y(), editorButton(event.button()), heldModifiers());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        return view.mouseDragged(event.x(), event.y(), editorButton(event.button()), heldModifiers());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return view.mouseScrolled(mouseX, mouseY, scrollY, heldModifiers());
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = ClientVersionBridge.editorKeyCode(event);
        if (view.keyPressed(keyCode, heldModifiers())) {
            focusTextInputWhileViewEditsText();
            return true;
        }
        if (keyCode == EditorInput.KEY_ESCAPE) {
            if (view.mayClose()) onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return view.charTyped(event.codepoint()) || super.charTyped(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (actionReplacingClose != null) {
            actionReplacingClose.run();
            return;
        }
        if (!tiedToBlock()) {
            ClientVersionBridge.showScreen(parent);
            return;
        }
        tellServerItClosed();
        super.onClose();
    }

    @Override
    public void removed() {
        tellServerItClosed();
    }

    private void tellServerItClosed() {
        if (serverAlreadyKnowsItClosed || !tiedToBlock()) return;
        serverAlreadyKnowsItClosed = true;
        Services.PLATFORM.sendToServer(EditorPayloads.Action.of(target, EditorPayloads.Action.SCREEN_CLOSED, "", ""));
    }

    private static int editorButton(int minecraftButton) {
        if (minecraftButton == InputConstants.MOUSE_BUTTON_RIGHT) return EditorInput.BUTTON_RIGHT;
        if (minecraftButton == InputConstants.MOUSE_BUTTON_MIDDLE) return EditorInput.BUTTON_MIDDLE;
        return EditorInput.BUTTON_LEFT;
    }

    private static int heldModifiers() {
        Minecraft minecraft = Minecraft.getInstance();
        int modifiers = 0;
        if (minecraft.hasShiftDown()) modifiers |= EditorInput.SHIFT;
        if (minecraft.hasControlDown()) modifiers |= EditorInput.CONTROL;
        if (minecraft.hasAltDown()) modifiers |= EditorInput.ALT;
        return modifiers;
    }
}
