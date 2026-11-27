package com.jvn.kingdomsheritage.data;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

public record SelectionSettings(int guiScale, KitPreview kitPreview, boolean cardBorders, ResourceLocation introScene,
                                CardLayout cardLayout, int cardsPerPage) {
    public enum KitPreview { INVENTORY, MODEL }
    public enum CardLayout { ROW, TILES }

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

    public SelectionSettings {
        if (cardsPerPage < 1) throw new IllegalArgumentException("cards_per_page must be a positive whole number");
        if (guiScale < 0 || guiScale > MAX_GUI_SCALE) throw new IllegalArgumentException("gui_scale must be a whole number from 0 to 4");
    }

    public static SelectionSettings parse(JsonObject json) {
        CardLayout layout = parseCardLayout(json);
        int defaultCardsPerPage = layout == CardLayout.TILES ? DEFAULT_TILE_CARDS_PER_PAGE : DEFAULT_CARDS_PER_PAGE;
        return new SelectionSettings(parseGuiScale(json), parseKitPreview(json), DefinitionJson.flag(json, "card_borders", true),
                DefinitionJson.optionalId(json, "intro_scene"), layout,
                DefinitionJson.integer(json, "cards_per_page", defaultCardsPerPage));
    }

    private static CardLayout parseCardLayout(JsonObject json) {
        if (!json.has("card_layout")) return CardLayout.ROW;
        var value = json.get("card_layout");
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            if (value.getAsString().equals("row")) return CardLayout.ROW;
            if (value.getAsString().equals("tiles")) return CardLayout.TILES;
        }
        throw new IllegalArgumentException("card_layout must be row or tiles");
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
