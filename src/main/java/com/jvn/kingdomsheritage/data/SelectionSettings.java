package com.jvn.kingdomsheritage.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.HashSet;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

public record SelectionSettings(int guiScale, KitPreview kitPreview, boolean cardBorders, ResourceLocation introScene,
                                CardLayout cardLayout, int cardsPerPage, boolean spawnGroupsEnabled,
                                CardLayout groupCardLayout, List<SpawnGroup> spawnGroups, CardBorderStyle cardBorderStyle) {
    public enum KitPreview { INVENTORY, MODEL }
    public enum CardLayout { ROW, TILES }
    public enum CardBorderStyle { CLASSIC, TOOLTIP }

    public static final int MAX_GUI_SCALE = 4;
    public static final int DEFAULT_CARDS_PER_PAGE = 10;
    private static final int DEFAULT_TILE_CARDS_PER_PAGE = 8;
    private static final int LEGACY_MAX_GUI_SCALE = 16;
    public static final SelectionSettings DEFAULT = new SelectionSettings(0, KitPreview.INVENTORY);

    public SelectionSettings(int guiScale, KitPreview kitPreview) {
        this(guiScale, kitPreview, true);
    }

    public SelectionSettings(int guiScale, KitPreview kitPreview, boolean cardBorders) {
        this(guiScale, kitPreview, cardBorders, null);
    }

    public SelectionSettings(int guiScale, KitPreview kitPreview, boolean cardBorders, ResourceLocation introScene) {
        this(guiScale, kitPreview, cardBorders, introScene, CardLayout.ROW, DEFAULT_CARDS_PER_PAGE);
    }

    public SelectionSettings(int guiScale, KitPreview kitPreview, boolean cardBorders, ResourceLocation introScene,
                             CardLayout cardLayout, int cardsPerPage) {
        this(guiScale, kitPreview, cardBorders, introScene, cardLayout, cardsPerPage, false, CardLayout.ROW, List.of());
    }

    public SelectionSettings(int guiScale, KitPreview kitPreview, boolean cardBorders, ResourceLocation introScene,
                             CardLayout cardLayout, int cardsPerPage, boolean spawnGroupsEnabled,
                             CardLayout groupCardLayout, List<SpawnGroup> spawnGroups) {
        this(guiScale, kitPreview, cardBorders, introScene, cardLayout, cardsPerPage, spawnGroupsEnabled,
                groupCardLayout, spawnGroups, CardBorderStyle.CLASSIC);
    }

    public SelectionSettings {
        spawnGroups = List.copyOf(spawnGroups);
        if (spawnGroups.size() > 50) throw new IllegalArgumentException("Heritage supports up to 50 spawn groups");
        var assigned = new HashSet<String>();
        for (var group : spawnGroups) {
            for (String id : group.locations()) {
                if (!assigned.add(id)) throw new IllegalArgumentException("Location appears in more than one spawn group: " + id);
            }
        }
        if (cardsPerPage < 1) throw new IllegalArgumentException("cards_per_page must be a positive whole number");
        if (guiScale < 0 || guiScale > MAX_GUI_SCALE) throw new IllegalArgumentException("gui_scale must be a whole number from 0 to 4");
    }

    public static SelectionSettings parse(JsonObject json) {
        CardLayout layout = parseCardLayout(json, "card_layout");
        var groups = GsonHelper.getAsJsonArray(json, "spawn_groups", new JsonArray());
        if (groups.size() > 50) throw new IllegalArgumentException("Heritage supports up to 50 spawn groups");
        return new SelectionSettings(parseGuiScale(json), parseKitPreview(json), DefinitionJson.flag(json, "card_borders", true),
                DefinitionJson.optionalId(json, "intro_scene"), layout,
                DefinitionJson.integer(json, "cards_per_page", defaultCardsPerPage(layout)),
                DefinitionJson.flag(json, "spawn_groups_enabled", false), parseCardLayout(json, "group_card_layout"),
                groups.asList().stream().map(value -> SpawnGroup.parse(GsonHelper.convertToJsonObject(value, "spawn group"))).toList(),
                parseCardBorderStyle(json));
    }

    public static int defaultCardsPerPage(CardLayout layout) {
        return layout == CardLayout.TILES ? DEFAULT_TILE_CARDS_PER_PAGE : DEFAULT_CARDS_PER_PAGE;
    }

    private static CardLayout parseCardLayout(JsonObject json, String field) {
        if (!json.has(field)) return CardLayout.ROW;
        var value = json.get(field);
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            if (value.getAsString().equals("row")) return CardLayout.ROW;
            if (value.getAsString().equals("tiles")) return CardLayout.TILES;
        }
        throw new IllegalArgumentException(field + " must be row or tiles");
    }

    private static CardBorderStyle parseCardBorderStyle(JsonObject json) {
        if (!json.has("card_border_style")) return CardBorderStyle.CLASSIC;
        var value = json.get("card_border_style");
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            if (value.getAsString().equals("classic")) return CardBorderStyle.CLASSIC;
            if (value.getAsString().equals("tooltip")) return CardBorderStyle.TOOLTIP;
        }
        throw new IllegalArgumentException("card_border_style must be classic or tooltip");
    }

    public static KitPreview parseKitPreview(JsonObject json) {
        if (!json.has("kit_preview")) return KitPreview.INVENTORY;
        var value = json.get("kit_preview");
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            if (value.getAsString().equals("inventory")) return KitPreview.INVENTORY;
            if (value.getAsString().equals("model")) return KitPreview.MODEL;
        }
        throw new IllegalArgumentException("kit_preview must be inventory or model");
    }

    private static int parseGuiScale(JsonObject json) {
        if (!json.has("gui_scale")) return 0;
        var value = json.get("gui_scale");
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("gui_scale must be a whole number from 0 to 4");
        }
        try {
            int scale = value.getAsBigDecimal().intValueExact();
            return scale <= LEGACY_MAX_GUI_SCALE ? Math.min(scale, MAX_GUI_SCALE) : scale;
        } catch (ArithmeticException error) {
            throw new IllegalArgumentException("gui_scale must be a whole number from 0 to 4", error);
        }
    }
}
