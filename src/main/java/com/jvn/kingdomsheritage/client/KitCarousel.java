package com.jvn.kingdomsheritage.client;

import com.jvn.kingdomsheritage.data.DefinitionJson;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.util.Mth;

final class KitCarousel {
    private final CarouselMotion motion = new CarouselMotion();
    private final Map<Integer, Frame> frames = new HashMap<>();
    private int hovered = -1;

    void select(int index, long now) {
        motion.select(index, now);
    }

    int scroll(double delta, int count) {
        return Mth.clamp(motion.selected() - motion.scrollSteps(delta), 0, count - 1);
    }

    boolean moving(long now) {
        return motion.moving(now);
    }

    int first(long now, int count) {
        return Mth.clamp(Mth.floor(motion.position(now)) - 2, 0, count - 1);
    }

    int last(long now, int count) {
        return Mth.clamp(Mth.ceil(motion.position(now)) + 2, 0, count - 1);
    }

    void close() {
        frames.values().forEach(frame -> frame.preview.close());
        frames.clear();
        hovered = -1;
    }

    void render(GuiGraphics graphics, Rect2i bounds, int width, KitSelection model, int mouseX, int mouseY,
                long now, float visibility, boolean includeSelected, PreviewRenderer drawInventory) {
        if (visibility <= 0) {
            hovered = -1;
            return;
        }
        float position = motion.position(now);
        int first = Math.max(0, Mth.floor(position) - 1);
        int last = Math.min(model.choices().size() - 1, Mth.ceil(position) + 1);
        frames.entrySet().removeIf(entry -> {
            if (entry.getKey() >= first && entry.getKey() <= last) return false;
            entry.getValue().preview.close();
            return true;
        });
        int nextHovered = visibility == 1 ? hit(bounds, width, model.choices().size(), mouseX, mouseY, now) : -1;
        if (nextHovered != hovered && nextHovered >= 0 && !SelectionTransition.active()) SelectionSounds.HOVER.play();
        hovered = nextHovered;
        var order = IntStream.rangeClosed(first, last).boxed()
                .sorted(Comparator.comparingDouble((Integer index) -> Math.abs(index - position)).reversed()).toList();
        for (int index : order) {
            if (!includeSelected && index == motion.selected()) continue;
            Pose pose = pose(index, bounds, width, position);
            if (pose.opacity <= 0) continue;
            var tabs = model.shopTabs(index);
            int tabWidth = tabs.width(bounds.getX());
            if (index == motion.selected() && !moving(now)) {
                renderCard(graphics, bounds, tabs, tabWidth, () -> drawInventory.render(index, 1));
                continue;
            }
            var captureBounds = tabWidth == 0 ? bounds : new Rect2i(bounds.getX() - tabWidth, bounds.getY(),
                    bounds.getWidth() + tabWidth, bounds.getHeight());
            Frame frame = frames.computeIfAbsent(index, ignored -> new Frame());
            boolean looking = pose.look > 0;
            if (index == motion.selected() || looking || frame.looking || now - frame.captured >= 120 || frame.captured == 0) {
                frame.preview.capture(graphics, captureBounds,
                        () -> renderCard(graphics, bounds, tabs, tabWidth, () -> drawInventory.render(index, pose.look)));
                frame.captured = now;
                frame.looking = looking;
            }
            float response = 1 - (float) Math.exp(-Math.min(0.05F, (now - frame.rendered) / 1000F) * 14);
            frame.hover = Mth.lerp(response, frame.hover, index == hovered ? 1 : 0);
            frame.rendered = now;
            float opacity = Math.min(1, pose.opacity + frame.hover * 0.2F) * visibility;
            frame.preview.draw(graphics, captureBounds, pose.x - tabWidth * pose.scale, pose.y, pose.scale, 0, opacity);
            if (index != motion.selected()) {
                var font = Minecraft.getInstance().font;
                var name = DefinitionJson.component(model.choices().get(index), "title");
                int textWidth = Math.max(1, Math.round(bounds.getWidth() * pose.scale) - 8);
                var lines = font.split(name, textWidth);
                float nameOpacity = opacity * Mth.clamp((Math.abs(index - position) - 0.85F) / 0.15F, 0, 1);
                if (!lines.isEmpty() && nameOpacity * 255 >= 4) {
                    int center = Math.round(pose.x + bounds.getWidth() * pose.scale / 2);
                    int captionY = Math.round(pose.y) - 13;
                    int alpha = Math.round(nameOpacity * 255) << 24;
                    var budget = model.shopBudgetLabel(index);
                    SelectionText.centered(graphics, font, lines.getFirst(), center,
                            budget == null ? captionY : captionY - 12, alpha | 0xffffff);
                    if (budget != null) {
                        var caption = font.split(budget, textWidth);
                        if (!caption.isEmpty()) SelectionText.centered(graphics, font, caption.getFirst(),
                                center, captionY, alpha | 0xf2cd83);
                    }
                }
            }
        }
    }

    private static void renderCard(GuiGraphics graphics, Rect2i bounds, KitShopTabs.Preview tabs,
                                   int tabWidth, Runnable inventory) {
        if (tabWidth > 0) tabs.renderUnselected(graphics, bounds.getX(), bounds.getY());
        inventory.run();
        if (tabWidth > 0) tabs.renderSelected(graphics, bounds.getX(), bounds.getY());
    }

    int hit(Rect2i bounds, int width, int count, double x, double y, long now) {
        float position = motion.position(now);
        int first = Math.max(0, Mth.floor(position) - 1);
        int last = Math.min(count - 1, Mth.ceil(position) + 1);
        var order = IntStream.rangeClosed(first, last).boxed()
                .sorted(Comparator.comparingDouble(index -> Math.abs(index - position))).toList();
        for (int index : order) {
            Pose pose = pose(index, bounds, width, position);
            if (pose.opacity > 0 && x >= pose.x && x < pose.x + bounds.getWidth() * pose.scale
                    && y >= pose.y && y < pose.y + bounds.getHeight() * pose.scale) {
                return index == motion.selected() ? -1 : index;
            }
        }
        return -1;
    }

    private Pose pose(int index, Rect2i bounds, int width, float position) {
        float distance = index - position;
        float depth = Math.min(1, Math.abs(distance));
        float scale = Mth.lerp(depth, 1, 0.68F);
        float step = Math.max(bounds.getWidth() * 0.58F,
                Math.min(bounds.getWidth() * 0.95F, (width - bounds.getWidth() * 0.32F) / 2));
        float x = bounds.getX() + bounds.getWidth() / 2F + distance * step - bounds.getWidth() * scale / 2;
        float y = bounds.getY() + (bounds.getHeight() - bounds.getHeight() * scale) / 2;
        float opacity = Mth.lerp(depth, 1, 0.32F) * Mth.clamp(2 - Math.abs(distance), 0, 1);
        return new Pose(x, y, scale, opacity, 1 - (float) Mth.smoothstep(depth));
    }

    interface PreviewRenderer {
        void render(int index, float look);
    }

    private record Pose(float x, float y, float scale, float opacity, float look) {}

    private static final class Frame {
        final KitConfirmationPreview preview = new KitConfirmationPreview();
        long captured;
        long rendered;
        float hover;
        boolean looking;
    }
}
