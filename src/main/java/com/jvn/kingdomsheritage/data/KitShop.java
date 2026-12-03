package com.jvn.kingdomsheritage.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jvn.kingdomsheritage.HeritageConfig.InventoryPolicy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.function.IntFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public record KitShop(int budget, List<Offer> offers, List<Section> sections, int columns) {
    public static final int MAX_OFFERS = 256;
    public static final int MAX_PICKS = 41;
    public static final int OVERFLOW_SLOT = MAX_PICKS;
    public static final int ROWS = 8;
    public static final int DEFAULT_COLUMNS = 4;
    public static final int MAX_COLUMNS = 9;
    private static final int MAX_POINTS = 1_000_000;

    public record Section(String id, String name, ResourceLocation icon, String nameKey) {
        public Section(String id, String name, ResourceLocation icon) { this(id, name, icon, ""); }

        public Component displayName() {
            return nameKey.isEmpty() ? Component.literal(name) : Component.translatableWithFallback(nameKey, name);
        }
    }
    public record Position(int row, int column) {}
    public record Offer(JsonObject item, int cost, int limit, String section, Position position) {
        public Offer(JsonObject item, int cost, int limit, String section) { this(item, cost, limit, section, null); }
        public Offer(JsonObject item, int cost, int limit) { this(item, cost, limit, ""); }
    }

    public record Layout(int pageSize, List<Integer> slots) {
        public int pages() { return Math.max(1, Math.ceilDiv(slots.size(), pageSize)); }
        public boolean isEmpty() { return slots.isEmpty(); }
        public int offerAt(int page, int cell) {
            int slot = page * pageSize + cell;
            return slot < slots.size() ? slots.get(slot) : -1;
        }
    }

    public KitShop(int budget, List<Offer> offers) { this(budget, offers, List.of()); }
    public KitShop(int budget, List<Offer> offers, List<Section> sections) {
        this(budget, offers, sections, DEFAULT_COLUMNS);
    }
    public record Pick(int offer, int slot) {}

    static KitShop parse(JsonObject json) {
        int budget = integer(json.get("budget"), "budget", 0, MAX_POINTS);
        int columns = json.has("columns") ? integer(json.get("columns"), "columns", 1, MAX_COLUMNS) : DEFAULT_COLUMNS;
        JsonArray stock = GsonHelper.getAsJsonArray(json, "offers");
        if (stock.isEmpty() || stock.size() > MAX_OFFERS) {
            throw new IllegalArgumentException("A kit shop requires between 1 and " + MAX_OFFERS + " offers");
        }
        var sections = new ArrayList<Section>();
        var sectionIds = new HashSet<String>();
        if (json.has("sections")) {
            var values = GsonHelper.getAsJsonArray(json, "sections");
            if (values.size() > MAX_OFFERS) throw new IllegalArgumentException("A kit shop may contain at most 256 sections");
            for (var value : values) {
                var section = GsonHelper.convertToJsonObject(value, "section");
                String id = sectionText(section, "id", 64);
                if (!id.matches("[a-z0-9_-]+") || !sectionIds.add(id)) {
                    throw new IllegalArgumentException("Invalid or duplicate shop section ID: " + id);
                }
                String name = sectionText(section, "name", 120);
                String nameKey = section.has("name_key") ? sectionText(section, "name_key", 256) : "";
                String icon = sectionText(section, "icon", Integer.MAX_VALUE);
                if (!icon.matches("(?:[a-z0-9_.-]+:)?[a-z0-9/._-]+")) {
                    throw new IllegalArgumentException("Invalid shop section item ID: " + icon);
                }
                sections.add(new Section(id, name, ResourceLocation.parse(icon), nameKey));
            }
        }
        var offers = new ArrayList<Offer>();
        var positions = new HashSet<String>();
        for (var value : stock) {
            var offer = GsonHelper.convertToJsonObject(value, "offer");
            String section = offer.has("section") ? sectionText(offer, "section", 64) : "";
            if (!section.isEmpty() && !sectionIds.contains(section)) {
                throw new IllegalArgumentException("Unknown shop section: " + section);
            }
            Position position = null;
            if (offer.has("position")) {
                var coordinates = GsonHelper.getAsJsonObject(offer, "position");
                position = new Position(integer(coordinates.get("row"), "row", 1, ROWS),
                        integer(coordinates.get("column"), "column", 1, MAX_OFFERS));
                if (!positions.add(section + ":" + position.row() + ":" + position.column())) {
                    throw new IllegalArgumentException("Duplicate shop offer position");
                }
            }
            offers.add(new Offer(GsonHelper.getAsJsonObject(offer, "item").deepCopy(),
                    integer(offer.get("cost"), "cost", 0, MAX_POINTS),
                    offer.has("limit") ? integer(offer.get("limit"), "limit", 1, MAX_PICKS) : 1, section, position));
        }
        return new KitShop(budget, List.copyOf(offers), List.copyOf(sections), columns);
    }

    private static String sectionText(JsonObject json, String field, int max) {
        var value = json.get(field);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Shop section " + field + " must be text");
        }
        String text = value.getAsString();
        if (text.isBlank() || text.length() > max) throw new IllegalArgumentException("Invalid shop section " + field);
        return text;
    }

    private static int integer(JsonElement value, String field, int min, int max) {
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            try {
                int number = value.getAsBigDecimal().intValueExact();
                if (number >= min && number <= max) return number;
            } catch (ArithmeticException ignored) {
                throw new IllegalArgumentException(field + " must be an integer from " + min + " to " + max);
            }
        }
        throw new IllegalArgumentException(field + " must be an integer from " + min + " to " + max);
    }

    public JsonObject json() {
        var json = new JsonObject();
        json.addProperty("budget", budget);
        if (columns != DEFAULT_COLUMNS) json.addProperty("columns", columns);
        if (!sections.isEmpty()) {
            var tabs = new JsonArray();
            for (var section : sections) {
                var value = new JsonObject();
                value.addProperty("id", section.id());
                value.addProperty("name", section.name());
                if (!section.nameKey().isEmpty()) value.addProperty("name_key", section.nameKey());
                value.addProperty("icon", section.icon().toString());
                tabs.add(value);
            }
            json.add("sections", tabs);
        }
        var stock = new JsonArray();
        for (var offer : offers) {
            var value = new JsonObject();
            value.addProperty("cost", offer.cost());
            if (offer.limit() != 1) value.addProperty("limit", offer.limit());
            if (!offer.section().isEmpty()) value.addProperty("section", offer.section());
            if (offer.position() != null) {
                var position = new JsonObject();
                position.addProperty("row", offer.position().row());
                position.addProperty("column", offer.position().column());
                value.add("position", position);
            }
            value.add("item", offer.item().deepCopy());
            stock.add(value);
        }
        json.add("offers", stock);
        return json;
    }

    public Layout layout(String section) {
        int pageSize = columns * ROWS;
        var slots = new ArrayList<Integer>();
        var automatic = new ArrayList<Integer>();
        for (int index = 0; index < offers.size(); index++) {
            var offer = offers.get(index);
            boolean sameSection = section.equals(offer.section());
            if (!section.isEmpty() && !sameSection) continue;
            var position = sameSection ? offer.position() : null;
            if (position == null) {
                automatic.add(index);
            } else {
                int column = position.column() - 1;
                int slot = column / columns * pageSize + (position.row() - 1) * columns + column % columns;
                if (slot >= slots.size()) slots.addAll(Collections.nCopies(slot + 1 - slots.size(), -1));
                slots.set(slot, index);
            }
        }
        int slot = 0;
        for (int index : automatic) {
            while (slot < slots.size() && slots.get(slot) != -1) slot++;
            if (slot == slots.size()) slots.add(index);
            else slots.set(slot, index);
            slot++;
        }
        return new Layout(pageSize, List.copyOf(slots));
    }

    public int cost(List<Pick> picks) {
        if (picks.size() > MAX_PICKS) throw new HeritageException("shop_picks", "Too many starter kit offers selected");
        int[] counts = new int[offers.size()];
        int total = 0;
        for (var pick : picks) {
            int index = pick.offer();
            if (index < 0 || index >= offers.size()) {
                throw new HeritageException("shop_offer", "Unknown starter kit offer");
            }
            var offer = offers.get(index);
            if (++counts[index] > offer.limit()) {
                throw new HeritageException("shop_limit", "You have reached the purchase limit for this offer");
            }
            total += offer.cost();
        }
        if (total > budget) throw new HeritageException("shop_budget", "This kit costs %s points but has a budget of %s", total, budget);
        return total;
    }

    public List<KitDefinition.StackEntry> loadout(Player player, InventoryPolicy policy, List<KitDefinition.StackEntry> fixed,
                                                   List<ItemStack> stock, List<Pick> picks) {
        cost(picks);
        if (picks.isEmpty()) return fixed;
        var entries = new ArrayList<KitDefinition.StackEntry>(fixed.size() + picks.size());
        entries.addAll(fixed);
        for (var pick : picks) {
            int slot = pick.slot();
            var stack = stock.get(pick.offer());
            boolean overflow = policy == InventoryPolicy.PRESERVE && slot == OVERFLOW_SLOT;
            if (!overflow && (slot < 0 || slot >= MAX_PICKS || slot >= 36 && slot != equipmentSlot(player, stack))) {
                throw new HeritageException("shop_slot", "This stack does not fit in the selected slot");
            }
            entries.add(new KitDefinition.StackEntry("player", "", slot, false, stack, true));
        }
        return List.copyOf(entries);
    }

    public static int nextSlot(Player player, IntFunction<ItemStack> items, ItemStack stack) {
        return KitLoadout.purchaseSlot(items, player.getInventory().items.size(), equipmentSlot(player, stack), stack);
    }

    public static int nextSlot(Player player, IntFunction<ItemStack> items, ItemStack stack, InventoryPolicy policy) {
        int slot = nextSlot(player, items, stack);
        return slot < 0 && policy == InventoryPolicy.PRESERVE ? OVERFLOW_SLOT : slot;
    }

    private static int equipmentSlot(Player player, ItemStack stack) {
        if (stack.is(Items.SHIELD)) return 40;
        return switch (player.getEquipmentSlotForItem(stack)) {
            case FEET -> 36;
            case LEGS -> 37;
            case CHEST -> 38;
            case HEAD -> 39;
            case OFFHAND -> 40;
            default -> -1;
        };
    }
}
