package org.dalvsync.client;

import java.util.Arrays;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.dalvsync.ChalkItem;
import org.dalvsync.ChalkMarkBlockEntity;
import org.dalvsync.ChalkNetworking;

public class ChalkDrawingScreen extends Screen {
    private static final int BUTTON_MIN_WIDTH = 54;
    private static final int BUTTON_HEIGHT = 18;
    private static final int BUTTON_GAP = 6;

    private final BlockPos markPos;
    private final Direction facing;
    private final Hand hand;
    private final Direction drawingUpDirection;
    private final int[] drawing;
    private final int chalkPixel;
    private final int faceColor;
    private final ItemStack faceStack;

    private int cellSize;
    private int gridSize;
    private int gridLeft;
    private int gridTop;
    private int buttonWidth;
    private int doneLeft;
    private int clearLeft;
    private int cancelLeft;
    private int buttonTop;
    private boolean closedByButton;

    public ChalkDrawingScreen(BlockPos markPos, Direction facing, Hand hand, Direction drawingUpDirection, int[] drawing, ChalkItem chalk, BlockState supportState, int faceColor) {
        super(new TranslatableText("screen.chalkplus.drawing"));
        this.markPos = markPos;
        this.facing = facing;
        this.hand = hand;
        this.drawingUpDirection = drawingUpDirection;
        this.drawing = Arrays.copyOf(drawing, ChalkMarkBlockEntity.PIXEL_COUNT);
        for (int i = 0; i < this.drawing.length; i++) {
            this.drawing[i] = ChalkMarkBlockEntity.sanitizePixel(this.drawing[i]);
        }
        this.chalkPixel = ChalkMarkBlockEntity.encodePixel(chalk.getTintColor(), chalk.isGlowing(), chalk.isWaxed());
        this.faceColor = faceColor == 0 ? 0x5E5E5E : faceColor;
        this.faceStack = new ItemStack(supportState.getBlock());
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.layout();
        this.renderBackground(matrices);

        int panelPadding = 16;
        int buttonRowWidth = this.buttonWidth * 3 + BUTTON_GAP * 2;
        int contentWidth = Math.max(this.gridSize, buttonRowWidth);
        int panelLeft = this.width / 2 - contentWidth / 2 - panelPadding;
        int panelTop = this.gridTop - 40;
        int panelRight = this.width / 2 + contentWidth / 2 + panelPadding;
        int panelBottom = this.buttonTop + BUTTON_HEIGHT + 12;

        DrawableHelper.fill(matrices, panelLeft - 2, panelTop - 2, panelRight + 2, panelBottom + 2, 0xFF000000);
        DrawableHelper.fill(matrices, panelLeft, panelTop, panelRight, panelBottom, 0xFFC6C6C6);
        DrawableHelper.fill(matrices, panelLeft + 3, panelTop + 3, panelRight - 3, panelBottom - 3, 0xFF4B4B4B);
        DrawableHelper.fill(matrices, panelLeft + 6, panelTop + 6, panelRight - 6, panelBottom - 6, 0xFF262626);
        DrawableHelper.drawCenteredText(matrices, this.textRenderer, this.title, this.width / 2, panelTop + 12, 0xFFFFFF);

        Text sideText = new TranslatableText("screen.chalkplus.side", this.facing.getName());
        this.textRenderer.drawWithShadow(matrices, sideText, panelLeft + 14, panelTop + 28, 0xE0E0E0);
        if (!this.faceStack.isEmpty()) {
            this.itemRenderer.renderGuiItemIcon(this.faceStack, panelRight - 30, panelTop + 22);
        }

        this.renderDrawingArea(matrices);
        this.renderButton(matrices, this.doneLeft, this.buttonTop, "screen.chalkplus.done", mouseX, mouseY);
        this.renderButton(matrices, this.clearLeft, this.buttonTop, "screen.chalkplus.clear", mouseX, mouseY);
        this.renderButton(matrices, this.cancelLeft, this.buttonTop, "screen.chalkplus.cancel", mouseX, mouseY);

        super.render(matrices, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.isButtonHovered(mouseX, mouseY, this.doneLeft, this.buttonTop)) {
            this.saveAndClose();
            return true;
        }

        if (this.isButtonHovered(mouseX, mouseY, this.clearLeft, this.buttonTop)) {
            Arrays.fill(this.drawing, 0);
            return true;
        }

        if (this.isButtonHovered(mouseX, mouseY, this.cancelLeft, this.buttonTop)) {
            this.closedByButton = true;
            this.client.openScreen(null);
            return true;
        }

        return this.paintAt(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return this.paintAt(mouseX, mouseY, button) || super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 257 || keyCode == 335) {
            this.saveAndClose();
            return true;
        }

        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (!this.closedByButton) {
            this.sendDrawing();
        }

        this.client.openScreen(null);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void renderDrawingArea(MatrixStack matrices) {
        DrawableHelper.fill(matrices, this.gridLeft - 2, this.gridTop - 2, this.gridLeft + this.gridSize + 2, this.gridTop + this.gridSize + 2, 0xFF1F1F1F);
        DrawableHelper.fill(matrices, this.gridLeft, this.gridTop, this.gridLeft + this.gridSize, this.gridTop + this.gridSize, 0xFF000000 | this.faceColor);

        for (int row = 0; row < ChalkMarkBlockEntity.DRAWING_SIZE; row++) {
            for (int column = 0; column < ChalkMarkBlockEntity.DRAWING_SIZE; column++) {
                int index = row * ChalkMarkBlockEntity.DRAWING_SIZE + column;
                int x = this.gridLeft + column * this.cellSize;
                int y = this.gridTop + row * this.cellSize;
                if (ChalkMarkBlockEntity.hasPixelColor(this.drawing[index])) {
                    DrawableHelper.fill(matrices, x + 1, y + 1, x + this.cellSize, y + this.cellSize, 0xFF000000 | ChalkMarkBlockEntity.getPixelColor(this.drawing[index]));
                }

                DrawableHelper.fill(matrices, x, y, x + 1, y + this.cellSize, 0x55202020);
                DrawableHelper.fill(matrices, x, y, x + this.cellSize, y + 1, 0x55202020);
            }
        }
    }

    private void renderButton(MatrixStack matrices, int left, int top, String key, int mouseX, int mouseY) {
        boolean hovered = this.isButtonHovered(mouseX, mouseY, left, top);
        int border = hovered ? 0xFFE0E0E0 : 0xFF8A8A8A;
        int innerBorder = hovered ? 0xFF5F5F5F : 0xFF3F3F3F;
        int fill = hovered ? 0xFF4A4A4A : 0xFF303030;
        int textColor = hovered ? 0xFFFFFFFF : 0xFFE6E6E6;

        DrawableHelper.fill(matrices, left - 1, top - 1, left + this.buttonWidth + 1, top + BUTTON_HEIGHT + 1, 0xFF000000);
        DrawableHelper.fill(matrices, left, top, left + this.buttonWidth, top + BUTTON_HEIGHT, border);
        DrawableHelper.fill(matrices, left + 1, top + 1, left + this.buttonWidth - 1, top + BUTTON_HEIGHT - 1, innerBorder);
        DrawableHelper.fill(matrices, left + 2, top + 2, left + this.buttonWidth - 2, top + BUTTON_HEIGHT - 2, fill);
        DrawableHelper.drawCenteredText(matrices, this.textRenderer, new TranslatableText(key), left + this.buttonWidth / 2, top + 5, textColor);
    }

    private boolean paintAt(double mouseX, double mouseY, int button) {
        if (button != 0 && button != 1) {
            return false;
        }

        if (mouseX < this.gridLeft || mouseX >= this.gridLeft + this.gridSize || mouseY < this.gridTop || mouseY >= this.gridTop + this.gridSize) {
            return false;
        }

        int column = (int) ((mouseX - this.gridLeft) / this.cellSize);
        int row = (int) ((mouseY - this.gridTop) / this.cellSize);
        if (row < 0 || row >= ChalkMarkBlockEntity.DRAWING_SIZE || column < 0 || column >= ChalkMarkBlockEntity.DRAWING_SIZE) {
            return false;
        }

        this.drawing[row * ChalkMarkBlockEntity.DRAWING_SIZE + column] = button == 0 ? this.chalkPixel : 0;
        return true;
    }

    private boolean isButtonHovered(double mouseX, double mouseY, int left, int top) {
        return mouseX >= left && mouseX < left + this.buttonWidth && mouseY >= top && mouseY < top + BUTTON_HEIGHT;
    }

    private void saveAndClose() {
        this.closedByButton = true;
        this.sendDrawing();
        this.client.openScreen(null);
    }

    private void sendDrawing() {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBlockPos(this.markPos);
        buf.writeEnumConstant(this.facing);
        buf.writeEnumConstant(this.hand);
        buf.writeEnumConstant(this.drawingUpDirection);
        for (int pixel : this.drawing) {
            buf.writeInt(ChalkMarkBlockEntity.sanitizePixel(pixel));
        }
        ClientPlayNetworking.send(ChalkNetworking.SAVE_DRAWING, buf);
    }

    private void layout() {
        int maxCellByWidth = Math.max(4, (this.width - 96) / ChalkMarkBlockEntity.DRAWING_SIZE);
        int maxCellByHeight = Math.max(4, (this.height - 116) / ChalkMarkBlockEntity.DRAWING_SIZE);
        this.cellSize = Math.min(14, Math.min(maxCellByWidth, maxCellByHeight));
        this.gridSize = this.cellSize * ChalkMarkBlockEntity.DRAWING_SIZE;
        this.gridLeft = (this.width - this.gridSize) / 2;
        this.gridTop = Math.max(54, (this.height - this.gridSize) / 2 - 8);
        this.buttonTop = this.gridTop + this.gridSize + 12;
        this.buttonWidth = Math.max(BUTTON_MIN_WIDTH, (this.gridSize - BUTTON_GAP * 2) / 3);
        int totalButtonWidth = this.buttonWidth * 3 + BUTTON_GAP * 2;
        this.doneLeft = this.width / 2 - totalButtonWidth / 2;
        this.clearLeft = this.doneLeft + this.buttonWidth + BUTTON_GAP;
        this.cancelLeft = this.clearLeft + this.buttonWidth + BUTTON_GAP;
    }
}
