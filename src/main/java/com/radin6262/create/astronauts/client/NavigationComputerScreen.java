package com.radin6262.create.astronauts.client;

import java.util.ArrayList;
import java.util.List;

import com.radin6262.create.astronauts.blockentity.NavigationComputerBlockEntity;
import com.radin6262.create.astronauts.menu.NavigationComputerMenu;
import com.radin6262.create.astronauts.rocket.Planet;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Plain drawn screen: two item slots, one button per planet, a calculate button, a progress bar and the player inventory. */
public class NavigationComputerScreen extends AbstractContainerScreen<NavigationComputerMenu> {
    private static final int TEXT = 0xFFE6E6E6;
    private static final int DIM = 0xFF9AA4B0;

    private final List<Button> targetButtons = new ArrayList<>();
    private Button calculateButton;

    public NavigationComputerScreen(NavigationComputerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 242;
        this.inventoryLabelY = NavigationComputerMenu.PLAYER_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        this.targetButtons.clear();

        Planet[] planets = Planet.values();
        for (int i = 0; i < planets.length; i++) {
            Planet planet = planets[i];
            int index = i;
            Button button = Button.builder(
                    planet.displayName().copy().append(Component.literal(" " + planet.minutes() + "m")),
                    b -> sendButton(NavigationComputerMenu.BUTTON_TARGET_OFFSET + index))
                    .bounds(this.leftPos + 92, this.topPos + 22 + i * 18, 76, 16)
                    .build();
            this.targetButtons.add(button);
            this.addRenderableWidget(button);
        }

        this.calculateButton = Button.builder(
                Component.translatable("createastronauts.computer.calculate"),
                b -> sendButton(NavigationComputerMenu.BUTTON_CALCULATE))
                .bounds(this.leftPos + 8, this.topPos + 113, 76, 18)
                .build();
        this.addRenderableWidget(this.calculateButton);
    }

    private void sendButton(int id) {
        if (this.minecraft != null && this.minecraft.gameMode != null) {
            this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, id);
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        int state = this.menu.getState();
        if (this.calculateButton != null) {
            this.calculateButton.active = state == NavigationComputerBlockEntity.STATE_READY;
        }
        for (Button button : this.targetButtons) {
            button.active = state != NavigationComputerBlockEntity.STATE_CALCULATING;
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + this.imageWidth, y + this.imageHeight, 0xFF1B2027);
        graphics.fill(x, y, x + this.imageWidth, y + 2, 0xFF3C4653);
        graphics.fill(x, y + this.imageHeight - 2, x + this.imageWidth, y + this.imageHeight, 0xFF3C4653);

        // item slots
        graphics.fill(x + 23, y + 29, x + 41, y + 47, 0xFF0E1116);
        graphics.fill(x + 24, y + 30, x + 40, y + 46, 0xFF2C333D);
        graphics.fill(x + 23, y + 55, x + 41, y + 73, 0xFF0E1116);
        graphics.fill(x + 24, y + 56, x + 40, y + 72, 0xFF2C333D);

        // selected target frame
        int selected = this.menu.getTarget();
        if (selected >= 0 && selected < this.targetButtons.size()) {
            Button button = this.targetButtons.get(selected);
            graphics.fill(button.getX() - 2, button.getY() - 2, button.getX() + button.getWidth() + 2,
                    button.getY() + button.getHeight() + 2, 0xFF4FC3F7);
        }

        // progress bar
        int progress = this.menu.getProgress();
        graphics.fill(x + 8, y + 134, x + 168, y + 142, 0xFF0E1116);
        graphics.fill(x + 8, y + 134, x + 8 + 160 * progress / 1000, y + 142, 0xFF4FC3F7);

        // player inventory
        int top = y + NavigationComputerMenu.PLAYER_Y - 1;
        graphics.fill(x + 6, top, x + 170, top + 83, 0xFF151A21);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                slot(graphics, x + 8 + col * 18, y + NavigationComputerMenu.PLAYER_Y + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            slot(graphics, x + 8 + col * 18, y + NavigationComputerMenu.PLAYER_Y + 58);
        }
    }

    private void slot(GuiGraphics graphics, int x, int y) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF0E1116);
        graphics.fill(x, y, x + 16, y + 16, 0xFF2C333D);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(this.font, this.title, 8, 8, TEXT, false);
        graphics.drawString(this.font, Component.translatable("createastronauts.computer.target",
                this.menu.getTargetPlanet().displayName()), 48, 32, DIM, false);

        Component status = switch (this.menu.getState()) {
            case NavigationComputerBlockEntity.STATE_READY -> Component.translatable("createastronauts.computer.status.ready");
            case NavigationComputerBlockEntity.STATE_CALCULATING -> Component.translatable("createastronauts.computer.status.calculating", this.menu.getProgress() / 10);
            case NavigationComputerBlockEntity.STATE_DONE -> Component.translatable("createastronauts.computer.status.done", this.menu.getTargetPlanet().displayName());
            default -> Component.translatable("createastronauts.computer.status.needs_materials");
        };
        graphics.drawString(this.font, status, 8, 147, DIM, false);
        graphics.drawString(this.font, this.playerInventoryTitle, 8, this.inventoryLabelY, DIM, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
    }
}
