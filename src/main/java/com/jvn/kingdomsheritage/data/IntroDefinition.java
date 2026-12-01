package com.jvn.kingdomsheritage.data;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.Locale;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.util.GsonHelper;

public record IntroDefinition(Component text, Component subtitle, boolean title, Animation animation,
                              Control control, boolean blip, int revealTicks, int holdTicks,
                              int fadeOutTicks, int fadeFromBlackTicks, boolean cinematicBars, BarStyle barStyle,
                              int barTransitionTicks, Position titlePosition, Position subtitlePosition, int blackHoldTicks,
                              boolean outline, boolean hideHudDuringBars,
                              Coordinates titleCoordinates, Coordinates subtitleCoordinates, boolean largeSubtitle, int barHeight, Timeline timeline, DialogueDefinition dialogue, IntroScene scene, boolean inheritScene) {
    public IntroDefinition {
        if (scene != null && control != Control.AFTER_TITLE) {
            throw new IllegalArgumentException("a cinematic scene requires after_title control");
        }
    }

    public IntroDefinition(Component text, Component subtitle, boolean title, Animation animation,
                           Control control, boolean blip, int revealTicks, int holdTicks,
                           int fadeOutTicks, int fadeFromBlackTicks, boolean cinematicBars, BarStyle barStyle,
                           int barTransitionTicks, Position titlePosition, Position subtitlePosition, int blackHoldTicks,
                           boolean outline, boolean hideHudDuringBars, Coordinates titleCoordinates,
                           Coordinates subtitleCoordinates, boolean largeSubtitle, int barHeight, Timeline timeline,
                           DialogueDefinition dialogue, IntroScene scene) {
        this(text, subtitle, title, animation, control, blip, revealTicks, holdTicks, fadeOutTicks, fadeFromBlackTicks,
                cinematicBars, barStyle, barTransitionTicks, titlePosition, subtitlePosition, blackHoldTicks,
                outline, hideHudDuringBars, titleCoordinates, subtitleCoordinates, largeSubtitle, barHeight, timeline,
                dialogue, scene, scene == null);
    }

    public IntroDefinition(Component text, Component subtitle, boolean title, Animation animation,
                           Control control, boolean blip, int revealTicks, int holdTicks,
                           int fadeOutTicks, int fadeFromBlackTicks, boolean cinematicBars, BarStyle barStyle,
                           int barTransitionTicks, Position titlePosition, Position subtitlePosition, int blackHoldTicks,
                           boolean outline, boolean hideHudDuringBars, Coordinates titleCoordinates,
                           Coordinates subtitleCoordinates, boolean largeSubtitle, int barHeight, Timeline timeline, DialogueDefinition dialogue) {
        this(text, subtitle, title, animation, control, blip, revealTicks, holdTicks, fadeOutTicks, fadeFromBlackTicks,
                cinematicBars, barStyle, barTransitionTicks, titlePosition, subtitlePosition, blackHoldTicks,
                outline, hideHudDuringBars, titleCoordinates, subtitleCoordinates, largeSubtitle, barHeight, timeline, dialogue, null);
    }

    public IntroDefinition(Component text, Component subtitle, boolean title, Animation animation,
                           Control control, boolean blip, int revealTicks, int holdTicks,
                           int fadeOutTicks, int fadeFromBlackTicks, boolean cinematicBars, BarStyle barStyle,
                           int barTransitionTicks, Position titlePosition, Position subtitlePosition, int blackHoldTicks,
                           boolean outline, boolean hideHudDuringBars, Coordinates titleCoordinates,
                           Coordinates subtitleCoordinates, boolean largeSubtitle, int barHeight, Timeline timeline) {
        this(text, subtitle, title, animation, control, blip, revealTicks, holdTicks, fadeOutTicks, fadeFromBlackTicks,
                cinematicBars, barStyle, barTransitionTicks, titlePosition, subtitlePosition, blackHoldTicks,
                outline, hideHudDuringBars, titleCoordinates, subtitleCoordinates, largeSubtitle, barHeight, timeline, DialogueDefinition.EMPTY);
    }

    public IntroDefinition(Component text, Component subtitle, boolean title, Animation animation,
                           Control control, boolean blip, int revealTicks, int holdTicks,
                           int fadeOutTicks, int fadeFromBlackTicks, boolean cinematicBars, BarStyle barStyle,
                           int barTransitionTicks, Position titlePosition, Position subtitlePosition, int blackHoldTicks,
                           boolean outline, boolean hideHudDuringBars, Coordinates titleCoordinates,
                           Coordinates subtitleCoordinates, boolean largeSubtitle, int barHeight) {
        this(text, subtitle, title, animation, control, blip, revealTicks, holdTicks, fadeOutTicks, fadeFromBlackTicks,
                cinematicBars, barStyle, barTransitionTicks, titlePosition, subtitlePosition, blackHoldTicks,
                outline, hideHudDuringBars, titleCoordinates, subtitleCoordinates, largeSubtitle, barHeight, null);
    }

    public record Timeline(int textStartTicks, int barStartTicks, int barEnterTicks, int barHoldTicks, int barExitTicks) {
        private static Timeline parse(JsonObject json) {
            return new Timeline(value(json, "text_start_ticks", 0, 1200), value(json, "bar_start_ticks", 0, 1200),
                    value(json, "bar_enter_ticks", 1, 1200), value(json, "bar_hold_ticks", 0, 3600),
                    value(json, "bar_exit_ticks", 1, 1200));
        }

        private static int value(JsonObject json, String key, int minimum, int maximum) {
            if (!json.has(key)) throw new IllegalArgumentException("timeline requires " + key);
            var value = json.get(key);
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException(key + " must be a whole number of ticks");
            }
            double number = value.getAsDouble();
            if (!Double.isFinite(number) || number != Math.rint(number) || number < minimum || number > maximum) {
                throw new IllegalArgumentException(key + " must be between " + minimum + " and " + maximum + " ticks");
            }
            return (int) number;
        }

        private JsonObject json() {
            JsonObject json = new JsonObject();
            json.addProperty("text_start_ticks", textStartTicks);
            json.addProperty("bar_start_ticks", barStartTicks);
            json.addProperty("bar_enter_ticks", barEnterTicks);
            json.addProperty("bar_hold_ticks", barHoldTicks);
            json.addProperty("bar_exit_ticks", barExitTicks);
            return json;
        }
    }

    public enum Animation { FADE_IN, WORD_BY_WORD, LETTER_BY_LETTER, IMMEDIATE }
    public enum Control { AFTER_TITLE, DURING_TITLE }
    public enum BarStyle { RANDOM, STRAIGHT }
    public record Coordinates(double x, double y, double width) {
        public Coordinates {
            percentage(x, "x", 0);
            percentage(y, "y", 0);
            percentage(width, "width", 1);
        }

        private JsonObject json() {
            JsonObject json = new JsonObject();
            json.addProperty("x", x);
            json.addProperty("y", y);
            json.addProperty("width", width);
            return json;
        }
    }

    public enum Position {
        MID_CENTER(1, 1), TOP_CENTER(1, 0), BOTTOM_CENTER(1, 2), LEFT_CENTER(0, 1), RIGHT_CENTER(2, 1),
        TOP_LEFT(0, 0), TOP_RIGHT(2, 0), BOTTOM_LEFT(0, 2), BOTTOM_RIGHT(2, 2);

        private final int column;
        private final int row;

        Position(int column, int row) {
            this.column = column;
            this.row = row;
        }

        public int column() { return column; }
        public int row() { return row; }

        public static Position parse(String value) {
            return switch (value.trim().toUpperCase(Locale.ROOT).replace(' ', '_')) {
                case "CENTER", "MC", "MID_C" -> MID_CENTER;
                case "TC", "TOP_C" -> TOP_CENTER;
                case "BC", "BOTTOM_C" -> BOTTOM_CENTER;
                case "LC", "LEFT_C" -> LEFT_CENTER;
                case "RC", "RIGHT_C" -> RIGHT_CENTER;
                case "TL" -> TOP_LEFT;
                case "TR" -> TOP_RIGHT;
                case "BL" -> BOTTOM_LEFT;
                case "BR" -> BOTTOM_RIGHT;
                default -> valueOf(value.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
            };
        }
    }

    public static IntroDefinition parse(JsonObject json) {
        Component text = component(json, "text", false);
        Component subtitle = component(json, "subtitle", true);
        DialoguePacing.parse(text.getString());
        DialoguePacing.parse(subtitle.getString());
        var dialogue = DialogueDefinition.parse(json);
        dialogue.validatePacing(text, subtitle);
        var dialogueJson = new JsonObject();
        dialogue.write(dialogueJson);
        int size = dialogueJson.toString().length() + ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, text).getOrThrow().toString().length()
                + ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, subtitle).getOrThrow().toString().length();
        if (size > 16384) throw new IllegalArgumentException("intro text and subtitle must contain at most 16384 serialized characters");
        return new IntroDefinition(text, subtitle, GsonHelper.getAsBoolean(json, "title", false),
                Animation.valueOf(GsonHelper.getAsString(json, "animation", "fade_in").toUpperCase(Locale.ROOT)),
                Control.valueOf(GsonHelper.getAsString(json, "control", "after_title").toUpperCase(Locale.ROOT)),
                GsonHelper.getAsBoolean(json, "blip", false), ticks(json, "reveal_ticks", 40),
                ticks(json, "hold_ticks", 60), ticks(json, "fade_out_ticks", 20),
                ticks(json, "fade_from_black_ticks", 60), GsonHelper.getAsBoolean(json, "cinematic_bars", false),
                BarStyle.valueOf(GsonHelper.getAsString(json, "bar_style", "random").toUpperCase(Locale.ROOT)),
                ticks(json, "bar_transition_ticks", 40),
                Position.parse(GsonHelper.getAsString(json, "title_position", "mid_center")),
                Position.parse(GsonHelper.getAsString(json, "subtitle_position", "mid_center")), ticks(json, "black_hold_ticks", 60, 0),
                GsonHelper.getAsBoolean(json, "outline", true), GsonHelper.getAsBoolean(json, "hide_hud_during_bars", false),
                coordinates(json, "title_coordinates"), coordinates(json, "subtitle_coordinates"),
                GsonHelper.getAsBoolean(json, "large_subtitle", false), barHeight(json),
                json.has("timeline") && !json.get("timeline").isJsonNull()
                        ? Timeline.parse(GsonHelper.getAsJsonObject(json, "timeline")) : null, dialogue,
                json.has("scene") && !json.get("scene").isJsonNull()
                        ? IntroScene.parse(GsonHelper.getAsJsonObject(json, "scene")) : null, !json.has("scene"));
    }

    private static int barHeight(JsonObject json) {
        if (!json.has("bar_height")) return 26;
        var value = json.get("bar_height");
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("bar_height must be a whole number of GUI pixels");
        }
        double height = value.getAsDouble();
        if (!Double.isFinite(height) || height != Math.rint(height) || height < 1 || height > 1200) {
            throw new IllegalArgumentException("bar_height must be between 1 and 1200 GUI pixels");
        }
        return (int) height;
    }

    private static Coordinates coordinates(JsonObject json, String key) {
        if (!json.has(key) || json.get(key).isJsonNull()) return null;
        JsonObject value = GsonHelper.getAsJsonObject(json, key);
        return new Coordinates(coordinate(value, "x", null), coordinate(value, "y", null), coordinate(value, "width", 50D));
    }

    private static double coordinate(JsonObject json, String key, Double fallback) {
        if (!json.has(key) && fallback != null) return fallback;
        var value = json.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(key + " must be a percentage");
        }
        return value.getAsDouble();
    }

    private static void percentage(double value, String key, int minimum) {
        if (!Double.isFinite(value) || value < minimum || value > 100) {
            throw new IllegalArgumentException(key + " must be between " + minimum + " and 100 percent");
        }
    }

    private static Component component(JsonObject json, String key, boolean optional) {
        if (optional && !json.has(key)) return Component.empty();
        if (!json.has(key)) throw new IllegalArgumentException("intro requires " + key);
        Component value = ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, json.get(key))
                .getOrThrow(error -> new IllegalArgumentException("Invalid intro " + key + ": " + error));
        if (!optional && value.getString().isBlank()) throw new IllegalArgumentException("intro text must not be blank");
        return value;
    }

    private static int ticks(JsonObject json, String key, int fallback) {
        return ticks(json, key, fallback, 1);
    }

    private static int ticks(JsonObject json, String key, int fallback, int minimum) {
        if (!json.has(key)) return fallback;
        var value = json.get(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(key + " must be a whole number of ticks");
        }
        double number = value.getAsDouble();
        if (!Double.isFinite(number) || number != Math.rint(number) || number < minimum || number > 1200) {
            throw new IllegalArgumentException(key + " must be between " + minimum + " and 1200 ticks");
        }
        return (int) number;
    }

    IntroDefinition withSceneFrom(IntroDefinition cinematic) {
        return new IntroDefinition(text, subtitle, title, animation, control, blip, revealTicks, holdTicks, fadeOutTicks,
                cinematic.fadeFromBlackTicks, cinematicBars, barStyle, barTransitionTicks, titlePosition, subtitlePosition,
                cinematic.blackHoldTicks, outline, hideHudDuringBars, titleCoordinates, subtitleCoordinates, largeSubtitle,
                barHeight, timeline, dialogue, cinematic.scene);
    }

    public int durationTicks() { return durationTicks(revealTicks); }

    public int durationTicks(int reveal) {
        int overlay = overlayDurationTicks(reveal);
        return scene == null ? overlay : Math.max(overlay, scene.playbackTicks());
    }

    public int overlayDurationTicks(int reveal) {
        if (timeline == null) return blackHoldTicks + presentationTicks(reveal);
        int barsEnd = cinematicBars ? timeline.barStartTicks() + timeline.barEnterTicks()
                + timeline.barHoldTicks() + timeline.barExitTicks() : 0;
        return Math.max(blackHoldTicks + fadeFromBlackTicks, Math.max(textStartTicks() + textDurationTicks(reveal), barsEnd));
    }

    public int textStartTicks() { return timeline == null ? blackHoldTicks : timeline.textStartTicks(); }

    public int textDurationTicks() { return textDurationTicks(revealTicks); }

    public int textDurationTicks(int reveal) {
        return timeline == null ? presentationTicks(reveal) : (animation == Animation.IMMEDIATE ? 0 : reveal) + holdTicks + fadeOutTicks;
    }

    public int presentationTicks() { return presentationTicks(revealTicks); }

    public int presentationTicks(int reveal) {
        return Math.max(fadeFromBlackTicks, (animation == Animation.IMMEDIATE ? 0 : reveal) + holdTicks + fadeOutTicks);
    }

    public int maximumDurationTicks() {
        return animation == Animation.LETTER_BY_LETTER || animation == Animation.WORD_BY_WORD
                ? durationTicks(revealTicks * 10 + DialoguePacing.MAX_CUES * 1200) : durationTicks();
    }

    public JsonObject json(HolderLookup.Provider registries) {
        return json(registries, true);
    }

    public JsonObject json(HolderLookup.Provider registries, boolean includePauses) {
        JsonObject json = new JsonObject();
        json.add("text", com.google.gson.JsonParser.parseString(Component.Serializer.toJson(text, registries)));
        json.add("subtitle", com.google.gson.JsonParser.parseString(Component.Serializer.toJson(subtitle, registries)));
        json.addProperty("title", title);
        json.addProperty("large_subtitle", largeSubtitle);
        json.addProperty("outline", outline);
        json.addProperty("animation", animation.name().toLowerCase(Locale.ROOT));
        json.addProperty("control", control.name().toLowerCase(Locale.ROOT));
        json.addProperty("blip", blip);
        json.addProperty("reveal_ticks", revealTicks);
        json.addProperty("hold_ticks", holdTicks);
        json.addProperty("fade_out_ticks", fadeOutTicks);
        json.addProperty("fade_from_black_ticks", fadeFromBlackTicks);
        json.addProperty("black_hold_ticks", blackHoldTicks);
        json.addProperty("cinematic_bars", cinematicBars);
        json.addProperty("hide_hud_during_bars", hideHudDuringBars);
        json.addProperty("bar_style", barStyle.name().toLowerCase(Locale.ROOT));
        json.addProperty("bar_transition_ticks", barTransitionTicks);
        json.addProperty("bar_height", barHeight);
        if (timeline != null) json.add("timeline", timeline.json());
        if (scene != null) json.add("scene", scene.json(includePauses));
        else if (!inheritScene) json.add("scene", JsonNull.INSTANCE);
        dialogue.write(json);
        json.addProperty("title_position", titlePosition.name().toLowerCase(Locale.ROOT));
        json.addProperty("subtitle_position", subtitlePosition.name().toLowerCase(Locale.ROOT));
        if (titleCoordinates != null) json.add("title_coordinates", titleCoordinates.json());
        if (subtitleCoordinates != null) json.add("subtitle_coordinates", subtitleCoordinates.json());
        return json;
    }
}
