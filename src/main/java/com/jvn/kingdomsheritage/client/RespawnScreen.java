package com.jvn.kingdomsheritage.client;

import com.jvn.kingdomsheritage.network.HeritageNetwork;
import com.jvn.kingdomsheritage.network.HeritageNetwork.RespawnChoice;
import com.jvn.kingdomsheritage.network.HeritageNetwork.RespawnOptions;
import com.jvn.kingdomsheritage.network.HeritageNetwork.RespawnRules;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.lwjgl.glfw.GLFW;

public final class RespawnScreen extends Screen {
    private static final String TEXT = "screen.kingdomsheritage.respawn.";
    private static final int ICON_SIZE = 16;
    private static final int ITEM_HIT_WIDTH = 54;
    private static final int ITEM_HIT_HEIGHT = 52;
    private static Set<RespawnChoice> serverChoices = Set.of();

    private enum Destination {
        WORLD(RespawnChoice.WORLD, "world", Items.COMPASS, RespawnOptions::world),
        ORIGINAL(RespawnChoice.ORIGINAL, "original", Items.MAP, RespawnOptions::original),
        SAVED(RespawnChoice.SAVED, "saved", Items.RED_BED, RespawnOptions::saved);

        private final RespawnChoice choice;
        private final String key;
        private final Item icon;
        private final Function<RespawnOptions, GlobalPos> position;

        Destination(RespawnChoice choice, String key, Item icon, Function<RespawnOptions, GlobalPos> position) {
            this.choice = choice;
            this.key = key;
            this.icon = icon;
            this.position = position;
        }
    }

    private final DeathScreen deathScreen;
    private final Set<RespawnChoice> choices;
    private RespawnOptions options;
    private final CarouselMotion carousel = new CarouselMotion();
    private boolean submitting;
    private boolean rejected;
    private final List<DestinationButton> destinations = new ArrayList<>();
    private Button previous;
    private Button next;
    private Button confirm;
    private Button back;
    private int headingY;
    private int iconY;
    private int sideOffset;
    private int itemHitWidth;

    private RespawnScreen(DeathScreen deathScreen, Set<RespawnChoice> choices) {
        super(Component.translatable(TEXT + "title"));
        this.deathScreen = deathScreen;
        this.choices = choices;
        carousel.snap(0, Util.getMillis());
    }

    static void receiveRules(RespawnRules rules) {
        serverChoices = Set.copyOf(rules.choices());
    }

    static void clearRules() {
        serverChoices = Set.of();
    }

    public static Set<RespawnChoice> enabledChoices() {
        if (!available()) return Set.of();
        var connection = Minecraft.getInstance().getConnection().getConnection();
        return NetworkRegistry.hasChannel(connection, ConnectionProtocol.PLAY, RespawnRules.TYPE.id())
                ? serverChoices : Set.of(RespawnChoice.WORLD, RespawnChoice.ORIGINAL, RespawnChoice.SAVED);
    }

    private static boolean available() {
        var listener = Minecraft.getInstance().getConnection();
        return listener != null
                && NetworkRegistry.hasChannel(listener.getConnection(), ConnectionProtocol.PLAY, HeritageNetwork.RespawnRequest.TYPE.id())
                && NetworkRegistry.hasChannel(listener.getConnection(), ConnectionProtocol.PLAY, HeritageNetwork.RespawnOptions.TYPE.id());
    }

    public static Button openButton(DeathScreen deathScreen, Button vanilla) {
        int size = vanilla.getHeight();
        vanilla.setWidth(vanilla.getWidth() - size - 4);
        Component label = Component.translatable(TEXT + "open");
        var button = new Button(vanilla.getX() + vanilla.getWidth() + 4, vanilla.getY(), size, size,
                Component.empty(), ignored -> {
                    if (!vanilla.active || !available()) return;
                    var choices = enabledChoices();
                    if (choices.size() < 2) return;
                    Minecraft.getInstance().setScreen(new RespawnScreen(deathScreen, choices));
                    PacketDistributor.sendToServer(new HeritageNetwork.RespawnRequest(RespawnChoice.LIST));
                }, ignored -> Component.translatable("gui.narrate.button", label)) {
            private final ItemStack icon = new ItemStack(Items.RECOVERY_COMPASS);

            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                super.renderWidget(graphics, mouseX, mouseY, partialTick);
                graphics.renderFakeItem(icon, getX() + (getWidth() - 16) / 2, getY() + (getHeight() - 16) / 2);
                if (!active) {
                    graphics.pose().pushPose();
                    graphics.pose().translate(0, 0, 200);
                    graphics.fill(getX() + 2, getY() + 2, getX() + getWidth() - 2, getY() + getHeight() - 2, 0x66000000);
                    graphics.pose().popPose();
                }
            }
        };
        button.active = vanilla.active;
        button.setTooltip(Tooltip.create(label));
        return button;
    }

    static void receive(RespawnOptions options) {
        if (Minecraft.getInstance().screen instanceof RespawnScreen screen) {
            screen.options = options;
            screen.submitting = false;
            screen.rejected = options.rejected();
            if (screen.position(screen.selectedDestination()) == null) {
                for (int index = 0; index < screen.choices.size(); index++) {
                    if (screen.position(screen.destinations.get(index).destination) != null) {
                        screen.carousel.snap(index, Util.getMillis());
                        break;
                    }
                }
            }
            if (screen.rejected) SelectionSounds.ERROR.play();
            screen.updateButtons();
            screen.updateDestinationTooltips();
        }
    }

    @Override
    protected void init() {
        int center = width / 2;
        headingY = Math.max(8, (height - 116) / 2 - 2);
        iconY = headingY + 38;
        sideOffset = Math.min(76, width / 4);
        int arrowOffset = Math.min(40, sideOffset / 2 + 2);
        addRenderableOnly(this::renderDestinations);
        previous = addWidget(SelectionControls.arrow(0, 0, false, Component.translatable(TEXT + "previous"),
                button -> cycle(-1)));
        next = addWidget(SelectionControls.arrow(0, 0, true, Component.translatable(TEXT + "next"),
                button -> cycle(1)));
        addRenderableOnly(this::renderArrows);
        int arrowSize = 24;
        itemHitWidth = Math.max(1, Math.min(ITEM_HIT_WIDTH, 2 * Math.min(arrowOffset, sideOffset - arrowOffset) - arrowSize));
        int arrowLeft = center - arrowSize / 2;
        int arrowTop = iconY - arrowSize / 2;
        previous.setRectangle(arrowSize, arrowSize, arrowLeft - arrowOffset, arrowTop);
        next.setRectangle(arrowSize, arrowSize, arrowLeft + arrowOffset, arrowTop);
        var enabled = Arrays.stream(Destination.values()).filter(destination -> choices.contains(destination.choice)).toList();
        destinations.clear();
        // two copies keep an outgoing icon available while its next copy scrolls in
        for (int index = 0; index < enabled.size() * 2; index++) {
            destinations.add(addWidget(new DestinationButton(enabled.get(index % enabled.size()), index)));
        }
        int confirmWidth = Math.min(90, Math.max(width - 16, 1));
        confirm = addRenderableWidget(HeritageStyles.button(center - confirmWidth / 2, headingY + 94, confirmWidth, 20,
                Component.translatable("deathScreen.respawn"), button -> submit()));
        back = addRenderableWidget(SelectionControls.cornerArrow(height, Component.translatable(TEXT + "back"), this::onClose, false));
        updateButtons();
        updateDestinationTooltips();
    }

    private Destination selectedDestination() {
        return destinations.get(carousel.selected()).destination;
    }

    private GlobalPos position(Destination destination) {
        return options == null ? null : destination.position.apply(options);
    }

    private Component destinationDetail(Destination destination) {
        var target = position(destination);
        return target == null ? Component.translatable(TEXT + "no_" + destination.key) : location(target);
    }

    private void updateDestinationTooltips() {
        if (options == null) return;
        for (var button : destinations) {
            button.setTooltip(Tooltip.create(button.getMessage().copy().append("\n").append(destinationDetail(button.destination))));
        }
    }

    private void select(int slot, long now) {
        carousel.select(slot, now);
        carousel.wrap(destinations.size());
        rejected = false;
        updateButtons();
    }

    private void selectPreview(int index) {
        long now = Util.getMillis();
        select(nearestSlot(index, carousel.position(now)), now);
    }

    private int nearestSlot(int index, float position) {
        int count = destinations.size();
        return index + Math.round((position - index) / count) * count;
    }

    private boolean cycle(int steps) {
        if (steps == 0 || options == null || submitting) return false;
        select(carousel.selected() + steps, Util.getMillis());
        return true;
    }

    private void submit() {
        var destination = selectedDestination();
        if (submitting || position(destination) == null || !available()) return;
        submitting = true;
        updateButtons();
        PacketDistributor.sendToServer(new HeritageNetwork.RespawnRequest(destination.choice));
    }

    private void updateButtons() {
        boolean loaded = options != null;
        boolean picking = loaded && !submitting;
        for (var destination : destinations) destination.active = picking;
        previous.visible = next.visible = confirm.visible = loaded;
        previous.active = next.active = picking;
        confirm.active = picking && position(selectedDestination()) != null;
        confirm.setMessage(Component.translatable(submitting ? TEXT + "applying" : "deathScreen.respawn"));
        back.active = !submitting;
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !minecraft.player.isDeadOrDying()) minecraft.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean shouldCloseOnEsc() { return !submitting; }

    @Override
    public void onClose() {
        if (!submitting) minecraft.setScreen(deathScreen);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (options != null && !submitting && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT)) {
            if (cycle(key == GLFW.GLFW_KEY_LEFT ? -1 : 1)) SelectionSounds.CLICK.play();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical == 0) return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
        if (options != null && !submitting && cycle(-carousel.scrollSteps(vertical))) SelectionSounds.CLICK.play();
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        SelectionBackground.render(graphics, width, height);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int center = width / 2;
        int labelWidth = Math.max(1, width - 24);
        SelectionText.centeredFitted(graphics, font, getTitle(), center, headingY, labelWidth, 1, 0xffffffff);
        if (options == null) {
            HeritageStyles.loading(graphics, center, iconY, Util.getMillis(), 255);
            SelectionText.centeredFitted(graphics, font, Component.translatable(TEXT + "loading"), center, iconY + 20, labelWidth, 1, 0xffcccccc);
            return;
        }

        var button = destinations.get(carousel.selected());
        var destination = button.destination;
        SelectionText.centeredFitted(graphics, font, button.getMessage(), center, headingY + 68, labelWidth, 1, 0xffffffff);
        Component detail;
        int detailColor = 0xffcccccc;
        if (rejected && !submitting) {
            detail = Component.translatable(TEXT + "unavailable");
            detailColor = 0xffffaaaa;
        } else {
            detail = destinationDetail(destination);
        }
        SelectionText.centeredFitted(graphics, font, detail, center, headingY + 81, labelWidth, 0.9F, detailColor);
    }

    private void renderDestinations(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (options == null) return;
        float position = carousel.position(Util.getMillis());
        for (int index = 0; index < destinations.size(); index++) {
            destinations.get(index).place(nearestSlot(index, position) - position);
        }
        int hoverX = previous.isMouseOver(mouseX, mouseY) || next.isMouseOver(mouseX, mouseY) ? -1 : mouseX;
        destinations.stream().filter(button -> button.visible)
                .sorted(Comparator.comparingDouble((DestinationButton button) -> Math.abs(button.offset)).reversed())
                .forEach(button -> button.render(graphics, hoverX, mouseY, partialTick));
    }

    private void renderArrows(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var pose = graphics.pose();
        pose.pushPose();
        try {
            // vanilla item rendering raises the icons above regular widget depth
            pose.translate(0, 0, 200);
            previous.render(graphics, mouseX, mouseY, partialTick);
            next.render(graphics, mouseX, mouseY, partialTick);
        } finally {
            pose.popPose();
        }
    }

    private static Component location(GlobalPos target) {
        var pos = target.pos();
        var dimension = target.dimension();
        Component name = dimension.equals(Level.OVERWORLD) ? Component.translatable(TEXT + "overworld")
                : dimension.equals(Level.NETHER) ? Component.translatable(TEXT + "nether")
                : dimension.equals(Level.END) ? Component.translatable(TEXT + "end")
                : Component.literal(dimension.location().toString());
        return Component.translatable(TEXT + "location", name, pos.getX(), pos.getY(), pos.getZ());
    }

    private final class DestinationButton extends SelectionControls.SoundButton {
        private final Destination destination;
        private final ItemStack icon;
        private float offset;

        private DestinationButton(Destination destination, int index) {
            super(0, 0, 0, 0, Component.translatable(TEXT + destination.key), button -> selectPreview(index));
            this.destination = destination;
            this.icon = new ItemStack(destination.icon);
            visible = false;
        }

        private void place(float offset) {
            this.offset = offset;
            setAlpha(Mth.clamp(2 - Math.abs(offset), 0, 1));
            visible = alpha * 255 >= 4;
            if (!visible) updateHoverSound(false);
            int center = Math.round(RespawnScreen.this.width / 2 + offset * sideOffset);
            int hitWidth = Math.max(1, Math.round(itemHitWidth * alpha));
            setRectangle(hitWidth, ITEM_HIT_HEIGHT, center - hitWidth / 2, iconY - 25);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            float depth = Math.min(1, Math.abs(offset));
            updateHoverSound(depth >= 0.5F);
            boolean highlighted = active && isHoveredOrFocused();
            boolean available = position(destination) != null;
            float emphasis = highlighted ? 1 : 1 - depth;
            float brightness = available ? Mth.lerp(emphasis, 0.57F, 1F) : Mth.lerp(emphasis, 0.28F, 0.48F);
            float scale = Mth.lerp(depth, 3F, 1.5F) * alpha;
            float center = RespawnScreen.this.width / 2 + offset * sideOffset;
            graphics.setColor(brightness, brightness, brightness, alpha);
            graphics.pose().pushPose();
            graphics.pose().translate(center - ICON_SIZE * scale / 2, iconY - ICON_SIZE * scale / 2, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.renderFakeItem(icon, 0, 0);
            graphics.pose().popPose();
            graphics.setColor(1, 1, 1, 1);

            int opacity = Math.round(alpha * Mth.clamp((depth - 0.8F) / 0.2F, 0, 1) * 255);
            if (opacity >= 4) {
                int labelCenter = Math.round(center);
                int edge = Math.min(labelCenter, RespawnScreen.this.width - labelCenter);
                int labelWidth = Math.max(1, Math.min(sideOffset + 10, edge * 2 - 12));
                int color = highlighted ? 0xeeeeee : available ? 0xa4a4a4 : 0x787878;
                SelectionText.centeredFitted(graphics, font, getMessage(), labelCenter, iconY + 16, labelWidth, 0.8F, opacity << 24 | color);
            }
        }
    }
}
