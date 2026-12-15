package com.radin6262.create.astronauts.client;

import com.radin6262.create.astronauts.blockentity.SiliconMachineBlockEntity;
import com.radin6262.create.astronauts.menu.SiliconMachineMenu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Plain drawn screen: input and output slots, a progress bar, a status line and the player inventory. */
public class SiliconMachineScreen extends AbstractContainerScreen<SiliconMachineMenu> {
    private static final int TEXT = 0xFFE6E6E6;
    private static final int DIM = 0xFF9AA4B0;

    public SiliconMachineScreen(SiliconMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 184;
        this.inventoryLabelY = SiliconMachineMenu.PLAYER_Y - 11;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + this.imageWidth, y + this.imageHeight, 0xFF1B2027);
        graphics.fill(x, y, x + this.imageWidth, y + 2, 0xFF3C4653);
        graphics.fill(x, y + this.imageHeight - 2, x + this.imageWidth, y + this.imageHeight, 0xFF3C4653);

        slot(graphics, x + 43, y + 34);
        slot(graphics, x + 115, y + 44);

        graphics.fill(x + 66, y + 40, x + 106, y + 50, 0xFF0E1116);
        int progress = this.menu.getProgress();
        int width = Math.min(40, progress * 40 / Math.max(1, this.menu.getWorkTicks()));
        graphics.fill(x + 66, y + 40, x + 66 + width, y + 50, 0xFF4FC3F7);

        // player inventory
        int top = y + SiliconMachineMenu.PLAYER_Y - 1;
        graphics.fill(x + 6, top, x + 170, top + 83, 0xFF151A21);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                slot(graphics, x + 8 + col * 18, y + SiliconMachineMenu.PLAYER_Y + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            slot(graphics, x + 8 + col * 18, y + SiliconMachineMenu.PLAYER_Y + 58);
        }
    }

    private void slot(GuiGraphics graphics, int x, int y) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF0E1116);
        graphics.fill(x, y, x + 16, y + 16, 0xFF2C333D);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(this.font, this.title, 8, 8, TEXT, false);
        Component status = switch (this.menu.getStatus()) {
            case SiliconMachineBlockEntity.STATUS_NO_HEAT -> Component.translatable("createastronauts.machine.no_heat");
            case SiliconMachineBlockEntity.STATUS_NO_SUPER_HEAT -> Component.translatable("createastronauts.machine.no_super_heat");
            case SiliconMachineBlockEntity.STATUS_NO_POWER -> Component.translatable("createastronauts.machine.no_power");
            case SiliconMachineBlockEntity.STATUS_WORKING -> Component.translatable("createastronauts.machine.working",
                    this.menu.getProgress() * 100 / Math.max(1, this.menu.getWorkTicks()));
            case SiliconMachineBlockEntity.STATUS_OUTPUT_FULL -> Component.translatable("createastronauts.machine.output_full");
            default -> Component.translatable("createastronauts.machine.idle");
        };
        graphics.drawString(this.font, status, 8, 80, DIM, false);
        graphics.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, DIM, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
    }
}
