package com.jvn.kingdomsheritage.client;

import com.google.gson.JsonObject;
import com.jvn.kingdomsheritage.data.DefinitionJson;
import com.jvn.kingdomsheritage.data.SelectionSettings;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

public final class SpawnSelectScreen extends Screen {
    private static final int CARD_WIDTH = 128;
    private static final int CARD_HEIGHT = 192;
    private static final int EXPANDED_WIDTH = 374;
    private static final int CARD_GAP = 16;
    private static final int CONFIRMATION_WIDTH = 344;
    private static final int CONFIRMATION_DURATION = 550;
    private static final int CARD_HIDE_DURATION = 140;
    private static final int CARD_LAYOUT_DURATION = 240;
    private static final ResourceLocation CARD = texture("campaign_select_screen_card");
    private static final ResourceLocation EXPANDED = texture("campaign_select_screen_card_expanded");
    private static final ResourceLocation TILE = texture("campaign_select_screen_card_tile");
    private static final ResourceLocation TILE_EXPANDED = texture("campaign_select_screen_card_tile_expanded");
    private static final ResourceLocation FALLBACK = texture("campaign_select_screen_card_fallback");
    private static final ResourceLocation TOOLTIP_FRAME = texture("campaign_select_screen_card_tooltip");
    private static final int TOOLTIP_INSET = 2;
    private static final String DEFAULT_GROUP_IMAGE = "kingdomsheritage:textures/gui/locations/default.png";
    private final JsonObject catalog;
    private final SelectionSettings settings;
    private record Group(JsonObject card, List<String> members) {}
    private final List<Group> groups;
    private final Set<String> assigned;
    private final Group otherLocations;
    private Group group;
    private boolean choosingGroup;
    private boolean tiled;
    private int cardHeight;
    private int pageSize;
    private List<JsonObject> spawns;
    private List<JsonObject> choices;
    private LocationNavigation navigation;
    private JsonObject automaticKit;
    private JsonObject selected;
    private JsonObject expanded;
    private final List<Card> cards = new ArrayList<>();
    private final List<Card> outgoingCards = new ArrayList<>();
    private final List<Button> pageButtons = new ArrayList<>();
    private JsonObject preview;
    private Card hovered;
    private Card highlighted;
    private boolean hoverSoundReady;
    private Button description;
    private Button disconnect;
    private float disconnectFadeFrom;
    private long disconnectFadeStarted;
    private boolean changingPage;
    private boolean browsing;
    private float scale;
    private int columns = 1;
    private Button next;
    private Button back;
    private Button groupsBack;
    private boolean confirming;
    private float confirmationFrom;
    private long confirmationStarted;
    private double descriptionScroll;
    private boolean submitted;
    private long renderedAt;
    private final SpawnSuggestions suggestions = new SpawnSuggestions();
    private final Map<UUID, ClientParty.Peer> suggestionPlayers = new LinkedHashMap<>();
    private List<SpawnSuggestions.Marker> suggestionMarkers = List.of();
    private Component suggestion;
    private UUID suggestionPlayer;
    private JsonObject suggestedSpawn;
    private boolean suggestionHovered;

    int page() { return navigation.page(); }

    private int pageCount() { return (choices.size() - 1) / pageSize + 1; }

    private int descriptionY() { return (cardHeight - 32) / 2; }

    void suggestion(String spawn, String player) {
        ClientParty.suggested(spawn, player);
    }

    private void updateSuggestions(long now) {
        var votes = ClientParty.suggestions();
        suggestions.sync(votes, now);
        for (var vote : votes) {
            var player = ClientParty.player(vote.player());
            if (player != null) suggestionPlayers.put(player.id(), player);
        }
        suggestionMarkers = suggestions.markers(now);
        suggestionPlayers.keySet().removeIf(id -> suggestionMarkers.stream().noneMatch(marker -> marker.player().equals(id)));
        if (!votes.isEmpty()) {
            var vote = votes.getLast();
            var player = suggestionPlayers.get(vote.player());
            var choice = spawns.stream().filter(value -> id(value).equals(vote.spawn())).findFirst().orElse(null);
            if (player != null && choice != null) {
                if (suggestion != null && player.id().equals(suggestionPlayer) && choice == suggestedSpawn) return;
                suggestionPlayer = player.id();
                suggestedSpawn = choice;
                suggestion = Component.translatable("screen.kingdomsheritage.party_suggestion", player.name(), DefinitionJson.component(choice, "title"));
                return;
            }
        }
        if (suggestionMarkers.stream().noneMatch(marker -> marker.player().equals(suggestionPlayer) && marker.opacity() > 0)) {
            suggestion = null;
            suggestedSpawn = null;
            suggestionPlayer = null;
        }
    }

    private float suggestionOpacity() {
        if (suggestedSpawn == null) return 0;
        String id = suggestedSpawn.get("id").getAsString();
        for (var marker : suggestionMarkers) {
            if (marker.player().equals(suggestionPlayer) && marker.spawn().equals(id)) return marker.opacity();
        }
        return 0;
    }

    boolean overSuggestion(double mouseX, double mouseY) {
        return canJumpToSuggestion() && suggestion != null
                && mouseX >= Math.max(4, (width - font.width(suggestion)) / 2 - 4)
                && mouseX < Math.min(width - 4, (width + font.width(suggestion)) / 2 + 4)
                && mouseY >= height - 58 && mouseY < height - 45;
    }

    ClientParty.Peer suggestionAt(int mouseX, int mouseY) {
        if (confirming || submitted) return null;
        for (var card : cards) {
            if (!card.visible || card.layout.opacity < 0.1F) continue;
            String id = card.choice.get("id").getAsString();
            for (var marker : suggestionMarkers) {
                if (!marker.active() || marker.opacity() < 0.1F || !marker.spawn().equals(id)) continue;
                int x = Math.round(card.layout.x + card.layout.width * card.layout.scale / 2 + marker.offset()) - 4;
                int y = card.suggestionY();
                if (mouseX >= x - 1 && mouseX < x + 9 && mouseY >= y - 1 && mouseY < y + 9) return suggestionPlayers.get(marker.player());
            }
        }
        return null;
    }

    private boolean canJumpToSuggestion() {
        return !ClientParty.blocksInput() && suggestedSpawn != null && !confirming && confirmationProgress(net.minecraft.Util.getMillis()) == 0
                && !submitted && !SelectionTransition.active() && ClientParty.suggestions().contains(
                        new SpawnSuggestions.Vote(suggestionPlayer, suggestedSpawn.get("id").getAsString()));
    }

    private boolean jumpToSuggestion() {
        if (!canJumpToSuggestion()) return false;
        if (expanded != null) {
            expanded = null;
            descriptionScroll = 0;
            description.setMessage(Component.translatable("screen.kingdomsheritage.expand"));
            layoutCards(true);
        }
        if (!choices.contains(suggestedSpawn)) {
            group = groupFor(suggestedSpawn);
            refreshChoices(suggestedSpawn);
        }
        int previousPage = page();
        navigation.focus(choices.indexOf(suggestedSpawn));
        showNavigatedChoice(previousPage);
        SelectionSounds.CLICK.play();
        return true;
    }

    public SpawnSelectScreen(JsonObject catalog) {
        super(Component.translatable("screen.kingdomsheritage.location"));
        this.catalog = catalog;
        settings = SelectionSettings.parse(catalog);
        var cards = new ArrayList<Group>();
        if (settings.spawnGroupsEnabled()) {
            for (var definition : settings.spawnGroups()) {
                var card = definition.json();
                card.remove("locations");
                if (!card.has("image")) card.addProperty("image", DEFAULT_GROUP_IMAGE);
                card.addProperty("id", "@group:" + cards.size());
                cards.add(new Group(card, definition.locations()));
            }
        }
        groups = List.copyOf(cards);
        assigned = groups.stream().flatMap(entry -> entry.members().stream()).collect(java.util.stream.Collectors.toUnmodifiableSet());
        var other = new JsonObject();
        other.addProperty("id", "@group:other");
        other.addProperty("title_key", "screen.kingdomsheritage.other_locations");
        other.addProperty("image", DEFAULT_GROUP_IMAGE);
        otherLocations = new Group(other, List.of());
        spawns = catalog.getAsJsonArray("spawns").asList().stream().map(value -> value.getAsJsonObject()).toList();
        refreshChoices(null);
    }

    private static String id(JsonObject card) { return card.get("id").getAsString(); }

    private List<JsonObject> locations(Group entry) {
        if (entry == otherLocations) return spawns.stream().filter(spawn -> !assigned.contains(id(spawn))).toList();
        var byId = new LinkedHashMap<String, JsonObject>();
        for (var spawn : spawns) byId.put(id(spawn), spawn);
        return entry.members().stream().filter(byId::containsKey).map(byId::get).toList();
    }

    private Group groupFor(JsonObject spawn) {
        for (var entry : groups) if (entry.members().contains(id(spawn))) return entry;
        return groups.stream().anyMatch(entry -> !locations(entry).isEmpty()) ? otherLocations : null;
    }

    private void refreshChoices(JsonObject focus) {
        if (group != null && locations(group).isEmpty()) group = null;
        var root = new ArrayList<JsonObject>();
        if (group == null) {
            for (var entry : groups) if (!locations(entry).isEmpty()) root.add(entry.card());
            if (!root.isEmpty() && !locations(otherLocations).isEmpty()) root.add(otherLocations.card());
        }
        boolean showGroups = !root.isEmpty();
        var shown = showGroups ? root : group != null ? locations(group) : spawns;
        var layout = showGroups ? settings.groupCardLayout() : settings.cardLayout();
        boolean changed = choosingGroup != showGroups || !shown.equals(choices) || focus != preview;
        choosingGroup = showGroups;
        choices = shown;
        tiled = layout == SelectionSettings.CardLayout.TILES;
        cardHeight = tiled ? CARD_WIDTH : CARD_HEIGHT;
        pageSize = showGroups ? SelectionSettings.defaultCardsPerPage(layout) : settings.cardsPerPage();
        if (!changed) return;
        if (!choices.contains(expanded)) {
            expanded = null;
            descriptionScroll = 0;
        }
        navigation = new LocationNavigation(choices.size(), pageSize);
        navigation.focus(choices.indexOf(focus));
        preview = choices.isEmpty() ? null : choices.get(navigation.index());
        if (minecraft != null && minecraft.screen == this) rebuildWidgets();
    }

    private void openGroup(Group entry) {
        if (selected != null) ClientSelection.choicesChanged(null, null);
        selected = expanded = null;
        JsonObject focus = entry == null && group != null ? group.card() : null;
        group = entry;
        refreshChoices(focus);
        browsing = true;
        setFocused(cards.get(navigation.index() % pageSize));
    }

    void retry() {
        submitted = false;
        if (next != null) updateNext();
    }

    String selectedId() { return selected == null ? null : selected.get("id").getAsString(); }

    static boolean locked(JsonObject choice) {
        return choice.has("party_size_locked") || choice.has("requires_slots");
    }

    boolean canSelect(String id) {
        return spawns.stream().anyMatch(choice -> id(choice).equals(id) && !locked(choice));
    }

    void updateCards(com.google.gson.JsonArray updates) {
        var byId = new LinkedHashMap<String, JsonObject>();
        for (var choice : spawns) byId.put(id(choice), choice);
        var visible = new ArrayList<JsonObject>();
        for (var element : updates) {
            var update = element.getAsJsonObject();
            var choice = byId.getOrDefault(update.get("id").getAsString(), update);
            for (String key : List.of("remaining", "requires_slots", "party_size", "party_size_locked")) {
                if (update.has(key)) choice.add(key, update.get(key));
                else choice.remove(key);
            }
            visible.add(choice);
        }
        var payload = new com.google.gson.JsonArray();
        visible.forEach(payload::add);
        catalog.add("spawns", payload);
        spawns = visible;
        refreshChoices(preview);
        for (var card : cards) card.updateTooltip();
        if (next != null) updateNext();
    }

    void restoreSelection(String id) {
        selected = spawns.stream().filter(choice -> !locked(choice) && id(choice).equals(id)).findFirst().orElse(null);
        if (selected != null) {
            group = groupFor(selected);
            expanded = null;
            confirming = true;
            confirmationFrom = 1;
            refreshChoices(selected);
        }
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("kingdomsheritage", "textures/gui/campaign_select_screen/" + name + ".png");
    }

    @Override
    protected void init() {
        if (!changingPage) outgoingCards.clear();
        cards.clear();
        pageButtons.clear();
        hovered = null;
        highlighted = null;
        hoverSoundReady = false;
        renderedAt = net.minecraft.Util.getMillis();
        int start = page() * pageSize;
        int count = Math.min(pageSize, choices.size() - start);
        List<JsonObject> visible = choices.subList(start, start + count);
        for (JsonObject choice : visible) cards.add(addWidget(new Card(choice)));
        layoutCards(false);
        preview = visible.isEmpty() ? null : expanded != null ? expanded : visible.contains(preview) ? preview
                : visible.contains(selected) ? selected : visible.getFirst();
        description = addWidget(new SelectionControls.SoundButton(0, 0, Math.max(12, Math.round(19 * scale)), Math.max(18, Math.round(32 * scale)),
                Component.translatable(expanded == null ? "screen.kingdomsheritage.expand" : "screen.kingdomsheritage.collapse"),
                button -> {
                    selected = preview;
                    expanded = expanded == null ? preview : null;
                    descriptionScroll = 0;
                    layoutCards(true);
                    description.setMessage(Component.translatable(expanded == null
                            ? "screen.kingdomsheritage.expand" : "screen.kingdomsheritage.collapse"));
                    updateDescription();
                    updateNext();
                    setFocused(cards.stream().filter(card -> card.choice == selected).findFirst().orElse(null));
                }, message -> message.get()) {
            @Override
            protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                Card card = cards.stream().filter(candidate -> candidate.choice == preview).findFirst().orElse(null);
                if (card == null) return;
                graphics.pose().pushPose();
                card.applyPose(graphics);
                graphics.pose().translate((getX() - card.layout.x) / card.layout.scale, descriptionY(), 0);
                SelectionControls.drawArrow(graphics, expanded == null, active && isHoveredOrFocused(), 1, 4);
                graphics.pose().popPose();
            }
        });
        updateDescription();
        int buttonWidth = Math.min(130, (width - 100) / 2);
        disconnect = addRenderableWidget(SelectionControls.disconnect(height));
        disconnect.active = disconnect.visible = expanded == null;
        disconnectFadeFrom = disconnect.active ? 1 : 0;
        if (!disconnect.active) disconnect.setTooltip(null);
        next = addRenderableWidget(new SelectionControls.SoundButton((width - buttonWidth) / 2, height - 28,
                buttonWidth, 20, Component.empty(), button -> confirm()));
        back = addRenderableWidget(new SelectionControls.SoundButton(0, 0, buttonWidth, 20,
                Component.translatable("screen.kingdomsheritage.choose_another"), button -> cancelChoice()));
        groupsBack = addRenderableWidget(new SelectionControls.SoundButton((width - buttonWidth) / 2, height - 80,
                buttonWidth, 20, Component.translatable("screen.kingdomsheritage.back_to_groups"), button -> openGroup(null)));
        updateNext();
        if (pageCount() > 1) {
            var previous = addRenderableWidget(SelectionControls.arrow((width - buttonWidth) / 2 - 40, height - 34, false,
                    Component.translatable("spectatorMenu.previous_page"), button -> browse(-1, true)));
            previous.active = page() > 0;
            previous.visible = expanded == null && !confirming;
            pageButtons.add(previous);
            var forward = addRenderableWidget(SelectionControls.arrow((width + buttonWidth) / 2 + 8, height - 34, true,
                    Component.translatable("spectatorMenu.next_page"), button -> browse(1, true)));
            forward.active = page() + 1 < pageCount();
            forward.visible = expanded == null && !confirming;
            pageButtons.add(forward);
        }
    }

    private boolean canBrowse() {
        return !choices.isEmpty() && expanded == null && !confirming && confirmationProgress(net.minecraft.Util.getMillis()) == 0
                && !submitted && !SelectionTransition.active();
    }

    private void browse(int direction, boolean byPage) {
        if (!canBrowse()) return;
        navigation.focus(choices.indexOf(preview));
        int previousPage = page();
        if (byPage ? navigation.changePage(direction) : navigation.move(direction)) showNavigatedChoice(previousPage);
    }

    private void showNavigatedChoice(int previousPage) {
        preview = choices.get(navigation.index());
        if (page() != previousPage) {
            long now = net.minecraft.Util.getMillis();
            int direction = Integer.signum(page() - previousPage);
            outgoingCards.clear();
            for (Card card : cards) {
                card.sample(now);
                var layout = card.layout;
                card.moveTo(new Layout(layout.x - direction * 24 * layout.scale, layout.y, layout.scale,
                        layout.width, 0, 0), now, true, 0);
                card.duration = 180;
                card.active = card.visible = false;
                outgoingCards.add(card);
            }
            changingPage = true;
            try {
                rebuildWidgets();
            } finally {
                changingPage = false;
            }
            for (int index = 0; index < cards.size(); index++) {
                Card card = cards.get(index);
                var target = card.layout;
                card.layout = new Layout(target.x + direction * 24 * target.scale, target.y, target.scale,
                        target.width, 0, 0);
                card.moveTo(target, now, true, Math.min(index, 9) * 10);
            }
        }
        browsing = true;
        hoverSoundReady = true;
        setFocused(cards.get(navigation.index() % pageSize));
        updateDescription();
    }

    private void layoutCards(boolean animate) {
        int count = cards.size();
        if (count == 0) return;
        int cardWidth = confirming ? CONFIRMATION_WIDTH : expanded != null ? EXPANDED_WIDTH : CARD_WIDTH;
        boolean grid = tiled && !confirming && expanded == null;
        int fullPage = Math.min(pageSize, choices.size());
        columns = grid ? tileColumns(fullPage) : count;
        int rows = (count - 1) / columns + 1;
        int groupHeight = grid ? tileSpan(rows) : cardHeight;
        scale = grid ? Math.min(1, fitCards(tileSpan(columns), tileSpan((fullPage - 1) / columns + 1)))
                : Math.max(0.1F, Math.min(1, fitCards(cardWidth, cardHeight)));
        float step = grid ? (CARD_WIDTH + CARD_GAP) * scale : count <= 1 ? 0
                : Math.min((CARD_WIDTH + CARD_GAP) * scale, (width - 32F - CARD_WIDTH * scale) / (count - 1));
        int top = confirming ? Math.round((height - cardHeight * scale) / 2)
                : Math.round(40 + (cardAreaHeight() - groupHeight * scale) / 2);
        long now = net.minecraft.Util.getMillis();
        for (int index = 0; index < count; index++) {
            Card card = cards.get(index);
            boolean open = card.choice == expanded;
            boolean visible = expanded == null || open;
            int row = index / columns;
            int rowCount = Math.min(columns, count - row * columns);
            float groupWidth = confirming || expanded != null ? cardWidth * scale : CARD_WIDTH * scale + (rowCount - 1) * step;
            int left = Math.round((width - groupWidth) / 2);
            int x = left + Math.round((index % columns) * step);
            int y = top + Math.round(row * step);
            Layout target = new Layout(open ? left : x, y, scale,
                    open ? EXPANDED_WIDTH : CARD_WIDTH, visible ? 1 : 0, open ? 1 : 0);
            if (confirming) {
                target = card.choice == selected ? new Layout(left, top, scale, CARD_WIDTH, 1, 0)
                        : card.layout;
                if (target == null) target = new Layout(x, y, scale, CARD_WIDTH, 1, 0);
            }
            if (!confirming && !visible && card.layout != null) {
                target = new Layout(card.layout.x, card.layout.y + 4, card.layout.scale, CARD_WIDTH, 0, 0);
            }
            int delay = expanded == null && card.layout != null && card.layout.opacity < 1 ? Math.min(index, 9) * 25 : 0;
            card.moveTo(target, now, animate, delay);
            card.visible = visible;
        }
        for (Button button : pageButtons) button.visible = expanded == null && !confirming;
        if (animate && disconnect.active != (expanded == null)) {
            disconnectFadeFrom = disconnectOpacity(now);
            disconnectFadeStarted = now;
            disconnect.active = expanded == null;
            disconnect.setTooltip(disconnect.active ? Tooltip.create(disconnect.getMessage()) : null);
        }
    }

    private int cardAreaHeight() {
        return Math.max(1, height - (group != null && !confirming && expanded == null ? 128 : 116));
    }

    private float fitCards(int groupWidth, int groupHeight) {
        return Math.min(Math.max(1, width - 32F) / groupWidth, (float) cardAreaHeight() / groupHeight);
    }

    private static int tileSpan(int count) {
        return count * (CARD_WIDTH + CARD_GAP) - CARD_GAP;
    }

    private int tileColumns(int count) {
        int columns = 1;
        float bestFit = 0;
        for (int candidate = 1; candidate <= count; candidate++) {
            int rows = (count - 1) / candidate + 1;
            float fit = fitCards(tileSpan(candidate), tileSpan(rows));
            if (fit > bestFit) {
                columns = candidate;
                bestFit = fit;
            }
        }
        return columns;
    }

    private float disconnectOpacity(long now) {
        int duration = disconnect.active ? CARD_LAYOUT_DURATION : CARD_HIDE_DURATION;
        return Mth.lerp(easeOut((now - disconnectFadeStarted) / (float) duration), disconnectFadeFrom, disconnect.active ? 1 : 0);
    }

    private void updateDescription() {
        description.visible = preview != null && !confirming && confirmationProgress(net.minecraft.Util.getMillis()) == 0
                && (expanded != null || !DefinitionJson.component(preview, "description").getString().isBlank());
        description.setTooltip(Tooltip.create(description.getMessage()));
        positionDescription();
    }

    private void positionDescription() {
        for (int index = 0; index < cards.size(); index++) {
            Card card = cards.get(index);
            if (card.choice != preview) continue;
            int right = !tiled && expanded == null && card.layout.width == CARD_WIDTH && index + 1 < cards.size()
                    ? Math.min(card.getRight(), cards.get(index + 1).getX()) : card.getRight();
            description.setWidth(Math.max(12, Math.round(19 * card.layout.scale)));
            description.setHeight(Math.max(18, Math.round(32 * card.layout.scale)));
            description.setX(card.getX() + Math.min(Math.round(109 * card.layout.scale), Math.max(0, right - card.getX() - description.getWidth())));
            description.setY(card.getY() + Math.round(descriptionY() * card.layout.scale));
            return;
        }
    }

    private Card cardAt(double mouseX, double mouseY) {
        if (confirming || confirmationProgress(net.minecraft.Util.getMillis()) > 0) return null;
        for (Card card : cards) {
            if (card.layout.width > CARD_WIDTH && card.visible && contains(card, mouseX, mouseY, card.getRight())) return card;
        }
        for (int index = cards.size() - 1; index >= 0; index--) {
            Card card = cards.get(index);
            if (!card.visible || card.layout.opacity < 0.05F) continue;
            int right = !tiled && expanded == null && index + 1 < cards.size()
                    ? Math.min(card.getRight(), cards.get(index + 1).getX()) : card.getRight();
            // fixed strips keep the hovered card from swallowing its neighbours
            if (contains(card, mouseX, mouseY, right)) return card;
        }
        return null;
    }

    private boolean contains(Card card, double mouseX, double mouseY, int right) {
        return mouseX >= card.getX() && mouseX < right && mouseY >= card.layout.y - (tiled ? 7 : 12) * card.layout.scale
                && mouseY < card.layout.y + cardHeight * card.layout.scale;
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        hoverSoundReady = true;
        browsing = false;
        super.mouseMoved(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        updateSuggestions(net.minecraft.Util.getMillis());
        if (button == 0 && overSuggestion(mouseX, mouseY) && jumpToSuggestion()) return true;
        if (description.mouseClicked(mouseX, mouseY, button)) return true;
        Card card = cardAt(mouseX, mouseY);
        if (card != null && button == 0) {
            if (!card.active) return true;
            card.playDownSound(minecraft.getSoundManager());
            setFocused(card);
            card.onPress();
            setDragging(true);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        hoverSoundReady = true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && confirming && !submitted && !SelectionTransition.active()) {
            SelectionSounds.CLICK.play();
            cancelChoice();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && group != null && canBrowse()) {
            SelectionSounds.CLICK.play();
            openGroup(null);
            return true;
        }
        if (canBrowse() && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT
                || keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN)) {
            browse(keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1,
                    keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN);
            return true;
        }
        if (tiled && canBrowse() && (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN)) {
            int index = choices.indexOf(preview) % pageSize;
            int row = index / columns;
            if (keyCode == GLFW.GLFW_KEY_UP && row > 0) browse(-columns, false);
            if (keyCode == GLFW.GLFW_KEY_DOWN && (row + 1) * columns < cards.size()) {
                browse(Math.min(columns, cards.size() - 1 - index), false);
            }
            return true;
        }
        if (expanded != null && getFocused() instanceof Card
                && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private float confirmationProgress(long now) {
        float progress = easeOut((now - confirmationStarted) / (float) CONFIRMATION_DURATION);
        return Mth.lerp(progress, confirmationFrom, confirming ? 1 : 0);
    }

    private void choose(JsonObject choice) {
        if (confirming || submitted || locked(choice) || SelectionTransition.active()) return;
        if (choosingGroup) {
            openGroup(choice == otherLocations.card() ? otherLocations : groups.stream().filter(entry -> entry.card() == choice).findFirst().orElseThrow());
            return;
        }
        if (ClientParty.follower()) {
            ClientParty.select(choice.get("id").getAsString());
            return;
        }
        confirmationFrom = confirmationProgress(net.minecraft.Util.getMillis());
        confirmationStarted = net.minecraft.Util.getMillis();
        confirming = true;
        selected = preview = choice;
        ClientSelection.choicesChanged(selectedId(), null);
        expanded = null;
        descriptionScroll = 0;
        layoutCards(true);
        updateDescription();
        updateNext();
        setFocused(next);
        if (cards.stream().anyMatch(card -> card.choice != selected && card.layout.opacity > 0)) SelectionSounds.DISSOLVE.play();
    }

    private void cancelChoice() {
        if (!confirming || submitted || SelectionTransition.active()) return;
        confirmationFrom = confirmationProgress(net.minecraft.Util.getMillis());
        confirmationStarted = net.minecraft.Util.getMillis();
        confirming = false;
        layoutCards(true);
        description.setMessage(Component.translatable("screen.kingdomsheritage.expand"));
        updateDescription();
        updateNext();
        setFocused(cards.stream().filter(card -> card.choice == selected).findFirst().orElse(null));
    }

    private void confirm() {
        if (!confirming || confirmationProgress(net.minecraft.Util.getMillis()) < 1
                || selected == null || submitted || !next.active || SelectionTransition.active()) return;
        if (ClientParty.grouped()) {
            if (selectedId().equals(ClientParty.spawn())) ClientSelection.followPartySpawn(selectedId());
            else ClientParty.select(selectedId());
            return;
        }
        if (ClientSelection.starterKitsEnabled() && automaticKit == null) {
            ClientSelection.openKits(selectedId());
            return;
        }
        submitted = true;
        updateNext();
        ClientSelection.reviewAfterSpawn(selectedId(), automaticKit == null ? null : automaticKit.get("id").getAsString());
    }

    private void updateNext() {
        var kits = ClientSelection.allowedKits(catalog, selectedId());
        automaticKit = kits.size() == 1 && !kits.getFirst().has("shop") ? kits.getFirst() : null;
        boolean kitsEnabled = ClientSelection.starterKitsEnabled();
        boolean valid = automaticKit == null || automaticKit.get("problem").getAsString().isEmpty();
        float progress = confirmationProgress(net.minecraft.Util.getMillis());
        for (Card card : cards) card.active = !submitted && !confirming && progress == 0 && card.visible && !locked(card.choice);
        description.active = preview != null && !submitted && !confirming && progress == 0 && !locked(preview);
        next.active = confirming && progress == 1 && selected != null && !locked(selected)
                && (!kitsEnabled || !kits.isEmpty()) && valid && !submitted;
        next.setTooltip(valid ? null : Tooltip.create(DefinitionJson.message(automaticKit, "problem", minecraft.player.registryAccess())));
        next.visible = confirming || progress > 0;
        back.active = confirming && !submitted && progress > 0.65F;
        back.visible = next.visible;
        groupsBack.visible = group != null && expanded == null && !confirming && progress == 0;
        groupsBack.active = groupsBack.visible && !submitted && !SelectionTransition.active();
        for (int index = 0; index < pageButtons.size(); index++) {
            Button button = pageButtons.get(index);
            button.visible = expanded == null && !confirming && progress == 0;
            button.active = index == 0 ? page() > 0 : page() + 1 < pageCount();
        }
        next.setMessage(submitted ? ClientSelection.progress() : Component.translatable(
                ClientParty.follower() ? "screen.kingdomsheritage.party_suggest"
                        : kitsEnabled && automaticKit == null ? "screen.kingdomsheritage.confirm_kit" : "screen.kingdomsheritage.confirm_begin"));
    }

    @Override
    public void tick() {
        updateNext();
        updateDescription();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = net.minecraft.Util.getMillis();
        updateSuggestions(now);
        int pointerX = mouseX, pointerY = mouseY;
        boolean overSuggestion = overSuggestion(mouseX, mouseY);
        if (overSuggestion && !suggestionHovered) SelectionSounds.HOVER.play();
        suggestionHovered = overSuggestion;
        if (ClientParty.blocksHover(mouseX, mouseY) || ClientParty.hoveredName(this, mouseX, mouseY) != null || overSuggestion) mouseX = mouseY = -10000;
        float confirmation = confirmationProgress(now);
        positionConfirmation(confirmation);
        for (Card card : cards) card.sample(now);
        for (Card card : outgoingCards) card.sample(now);
        outgoingCards.removeIf(card -> card.layout.opacity < 0.02F);
        hovered = cardAt(mouseX, mouseY);
        Card foreground = (browsing || minecraft.getLastInputType().isKeyboard()) && getFocused() instanceof Card focused
                ? focused : hovered;
        Card moving = cards.stream().filter(card -> card.visible && card.layout.width > CARD_WIDTH).findFirst().orElse(null);
        if (moving != null) foreground = moving;
        if (confirming || confirmation > 0) foreground = cards.stream().filter(card -> card.choice == selected).findFirst().orElse(null);
        if (foreground != highlighted) {
            highlighted = foreground;
            if (hoverSoundReady && foreground != null && foreground.active && !submitted && confirmation == 0
                    && !SelectionTransition.active()) SelectionSounds.HOVER.play();
        }
        if (foreground != null && preview != foreground.choice) {
            preview = foreground.choice;
            updateDescription();
        }
        float disconnectOpacity = disconnectOpacity(now);
        disconnect.setAlpha(disconnectOpacity);
        disconnect.visible = disconnectOpacity > 0;
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
        Card active = foreground;
        if (foreground == null) foreground = cards.stream().filter(card -> card.choice == preview).findFirst().orElse(null);
        float delta = Mth.clamp((now - renderedAt) / 1000F, 0, 0.05F);
        renderedAt = now;
        for (var card : cards) card.animate(delta, card == active, mouseX);
        Card front = foreground;
        for (Card card : outgoingCards) card.draw(graphics, mouseX, mouseY, partialTick, -10);
        int cardMouseX = mouseX;
        int cardMouseY = mouseY;
        int topLayer = Math.min(cards.size(), 10) * 10;
        SelectionDissolve.render(graphics, confirmation, () -> {
            int layer = 0;
            for (var card : cards) {
                if (card != front) card.draw(graphics, cardMouseX, cardMouseY, partialTick, layer++ * topLayer / (float) cards.size());
            }
        });
        if (foreground != null) foreground.draw(graphics, mouseX, mouseY, partialTick, topLayer);
        if (confirmation > 0) renderConfirmation(graphics, confirmation);
        positionDescription();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, topLayer + 10);
        description.render(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
        graphics.pose().popPose();
        if (hovered != null && (!description.visible || !description.isHovered())) {
            setTooltipForNextRenderPass(hovered.getTooltip(), DefaultTooltipPositioner.INSTANCE, true);
        }
        if (expanded == null && pageCount() > 1 && confirmation == 0) {
            SelectionText.centered(graphics, font, Component.literal((page() + 1) + " / " + pageCount()),
                    width / 2, height - 22, 0xffffff);
        }
        float suggestionOpacity = suggestionOpacity();
        if (suggestion != null && suggestionOpacity > 0) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, topLayer + 10);
            int alpha = Math.max(4, Math.round(suggestionOpacity * 255)) << 24;
            SelectionText.centered(graphics, font, suggestion, width / 2, height - 56, alpha | (suggestionHovered ? 0xffff55 : 0xf2cd83));

            graphics.flush();
            graphics.pose().popPose();
        }
        if (confirmation < 1 && !submitted) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, topLayer + 10);
            var hoveredSuggestion = suggestionAt(pointerX, pointerY);
            for (var card : cards) {
                if (!card.visible || card.layout.opacity < 0.1F) continue;
                String id = card.choice.get("id").getAsString();
                for (var marker : suggestionMarkers) {
                    var player = suggestionPlayers.get(marker.player());
                    if (player == null || marker.opacity() <= 0 || !marker.spawn().equals(id)) continue;
                    int x = Math.round(card.layout.x + card.layout.width * card.layout.scale / 2 + marker.offset()) - 4;
                    int y = card.suggestionY();
                    float opacity = marker.opacity() * card.layout.opacity * (1 - confirmation);
                    ClientParty.head(graphics, player, x, y, 8, false, opacity);
                    if (hoveredSuggestion != null && hoveredSuggestion.id().equals(marker.player()) && marker.active())
                        graphics.renderOutline(x - 2, y - 2, 12, 12, Math.round(opacity * 255) << 24 | 0xffffff);
                }
            }
            graphics.flush();
            graphics.pose().popPose();
        }
        if (!choosingGroup && ClientParty.follower() && confirmation == 0) SelectionText.centered(graphics, font,
                Component.translatable("screen.kingdomsheritage.party_suggest_hint"), width / 2, height - 28, 0xffcccccc);
        Component heading = group != null ? DefinitionJson.component(group.card(), "title")
                : choosingGroup ? Component.translatable("screen.kingdomsheritage.spawn_groups") : title;
        if (group != null && font.width(heading) > width - 32) {
            heading = Component.literal(font.plainSubstrByWidth(heading.getString(), Math.max(1, width - 32)));
        }
        if (confirmation < 1) SelectionText.centered(graphics, font, heading, width / 2, 12,
                Math.max(4, Math.round((1 - confirmation) * 255)) << 24 | 0xffffff);
        if (choices.isEmpty()) {
            var lines = font.split(Component.translatable("error.kingdomsheritage.no_world_locations"), Math.max(1, width - 32));
            int y = (height - lines.size() * font.lineHeight) / 2;
            for (var line : lines) {
                SelectionText.centered(graphics, font, line, width / 2, y, 0xffaaaa);
                y += font.lineHeight;
            }
        }
        String error = catalog.get("error").getAsString();
        if (!error.isEmpty()) {
            var lines = font.split(DefinitionJson.message(catalog, "error", minecraft.player.registryAccess()), width - 20);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, topLayer + 10);
            int y = height - 31 - lines.size() * font.lineHeight;
            for (var line : lines) {
                SelectionText.centered(graphics, font, line, width / 2, y, 0xffaaaa);
                y += font.lineHeight;
            }
            graphics.flush();
            graphics.pose().popPose();
        } else if (!choices.isEmpty() && !choosingGroup && ClientSelection.starterKitsEnabled() && automaticKit == null && confirmation == 0) SelectionText.centered(graphics, font, Component.translatable("screen.kingdomsheritage.step_location"), width / 2, height - 43, 0xffffff);
    }

    private int confirmationLeft() {
        return Math.round((width - CONFIRMATION_WIDTH * confirmationScale()) / 2 + 152 * confirmationScale());
    }

    private float confirmationScale() {
        return Math.max(0.1F, Math.min(1, fitCards(CONFIRMATION_WIDTH, cardHeight)));
    }

    private int confirmationTextWidth() {
        return Math.max(1, Math.round(192 * confirmationScale()));
    }

    private int confirmationTop() {
        int promptLines = font.split(Component.translatable("screen.kingdomsheritage.confirm_choice"), confirmationTextWidth()).size();
        int nameLines = Math.min(2, font.split(DefinitionJson.component(selected, "title"), confirmationTextWidth()).size());
        return (height - (promptLines + nameLines) * font.lineHeight - 64) / 2;
    }

    private void positionConfirmation(float progress) {
        if (selected == null) return;
        int x = confirmationLeft() + Math.round((1 - progress) * 12);
        int textHeight = (font.split(Component.translatable("screen.kingdomsheritage.confirm_choice"), confirmationTextWidth()).size()
                + Math.min(2, font.split(DefinitionJson.component(selected, "title"), confirmationTextWidth()).size())) * font.lineHeight;
        int y = confirmationTop() + textHeight + 18;
        int buttonWidth = Math.min(150, confirmationTextWidth());
        next.setWidth(buttonWidth);
        back.setWidth(buttonWidth);
        next.setPosition(x, y);
        back.setPosition(x, y + 24);
        float alpha = Mth.clamp((progress - 0.3F) / 0.7F, 0, 1);
        next.setAlpha(alpha);
        back.setAlpha(alpha);
    }

    private void renderConfirmation(GuiGraphics graphics, float progress) {
        float alpha = Mth.clamp((progress - 0.3F) / 0.7F, 0, 1);
        if (alpha <= 0) return;
        int x = confirmationLeft() + Math.round((1 - progress) * 12);
        int y = confirmationTop();
        int opacity = Math.max(4, Math.round(alpha * 255)) << 24;
        for (var line : font.split(Component.translatable("screen.kingdomsheritage.confirm_choice"), confirmationTextWidth())) {
            SelectionText.draw(graphics, font, line, x, y, opacity | 0xffffff);
            y += font.lineHeight;
        }
        y += 6;
        var names = font.split(DefinitionJson.component(selected, "title"), confirmationTextWidth());
        for (var line : names.subList(0, Math.min(2, names.size()))) {
            SelectionText.draw(graphics, font, line, x, y, opacity | 0xf2cd83);
            y += font.lineHeight;
        }
    }

    @Override
    public void removed() {
        SelectionDissolve.close();
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        SelectionBackground.render(graphics, width, height);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (expanded != null) {
            descriptionScroll = Math.max(0, descriptionScroll - vertical * 16);
            return true;
        }
        if (vertical != 0) {
            if (canBrowse()) {
                navigation.focus(choices.indexOf(preview));
                int previousPage = page();
                if (navigation.scroll(vertical)) showNavigatedChoice(previousPage);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }

    private record Layout(float x, float y, float scale, float width, float opacity, float details) {
        Layout interpolate(Layout target, float progress, float descriptionProgress) {
            return new Layout(Mth.lerp(progress, x, target.x), Mth.lerp(progress, y, target.y),
                    Mth.lerp(progress, scale, target.scale), Mth.lerp(progress, width, target.width),
                    Mth.lerp(progress, opacity, target.opacity), Mth.lerp(descriptionProgress, details, target.details));
        }
    }

    private static float easeOut(float progress) {
        float remaining = 1 - Mth.clamp(progress, 0, 1);
        return 1 - remaining * remaining * remaining;
    }

    private final class Card extends SelectionControls.SoundButton {
        private final JsonObject choice;
        private final ResourceLocation cover;
        private float lift;
        private float hover;
        private float selection;
        private float tilt;
        private Layout layout;
        private Layout from;
        private Layout target;
        private long started;
        private int delay;
        private int straightenDelay;
        private int duration;
        private float fromTilt;

        private Card(JsonObject choice) {
            super(0, 0, CARD_WIDTH, cardHeight, DefinitionJson.component(choice, "title"),
                    button -> choose(choice));
            this.choice = choice;
            ResourceLocation requested = choice.has("image") ? ResourceLocation.parse(choice.get("image").getAsString()) : FALLBACK;
            cover = minecraft.getResourceManager().getResource(requested).isPresent() ? requested : FALLBACK;
            updateTooltip();
        }

        private void updateTooltip() {
            Component hint = getMessage();
            if (choice.has("party_size_locked")) {
                int players = choice.get("party_size").getAsInt();
                int minimum = net.minecraft.util.GsonHelper.getAsInt(choice, "min_party_size", 0);
                hint = players < minimum
                        ? Component.translatable("screen.kingdomsheritage.spawn_party_min", minimum)
                        : Component.translatable("screen.kingdomsheritage.spawn_party_max", choice.get("max_party_size").getAsInt());
            }
            if (choice.has("requires_slots")) {
                var capacity = Component.translatable("screen.kingdomsheritage.spawn_too_small",
                        choice.get("remaining").getAsInt(), choice.get("requires_slots").getAsInt());
                hint = choice.has("party_size_locked") ? hint.copy().append("\n").append(capacity) : capacity;
            }
            setTooltip(Tooltip.create(hint));
        }

        private void moveTo(Layout target, long now, boolean animate, int delay) {
            if (animate) sample(now);
            else layout = target;
            from = layout;
            this.target = target;
            started = now;
            this.delay = delay;
            duration = confirming || confirmationFrom > 0 ? CONFIRMATION_DURATION
                    : target.opacity == 0 ? CARD_HIDE_DURATION : CARD_LAYOUT_DURATION;
            fromTilt = tilt;
            straightenDelay = target.details == 1 && Math.abs(tilt) > 0.01F ? 60 : 0;
            sample(now);
        }

        private void sample(long now) {
            if (target == null) return;
            float elapsed = now - started - delay;
            if (target.details == 1) tilt = fromTilt * (1 - easeOut(elapsed / 60F));
            elapsed -= straightenDelay;
            float progress = easeOut(elapsed / duration);
            float descriptionProgress = easeOut((elapsed - (target.details == 1 ? 100 : 0))
                    / (target.details == 1 ? 140F : 90F));
            layout = from.interpolate(target, progress, descriptionProgress);
            setX(Math.round(layout.x));
            setY(Math.round(layout.y - lift * layout.scale));
            setWidth(Math.round(layout.width * layout.scale));
            setHeight(Math.round(cardHeight * layout.scale));
        }

        private int suggestionY() {
            return tiled ? getY() + 4 : Math.round(layout.y + (cardHeight - lift) * layout.scale) + 4;
        }

        @Override
        public boolean isMouseOver(double mouseX, double mouseY) {
            return cardAt(mouseX, mouseY) == this;
        }

        private void animate(float delta, boolean active, int mouseX) {
            float response = 1 - (float) Math.exp(-delta * 12);
            long now = net.minecraft.Util.getMillis();
            float confirmation = choice == selected ? confirmationProgress(now) : 0;
            float phase = (now % 20000L) / 20000F * Mth.TWO_PI;
            boolean flat = confirming || confirmation > 0 || expanded != null || layout.width > CARD_WIDTH;
            float targetLift = (flat ? 0 : active ? (tiled ? 7 : 12) : choice == selected ? 4 : 0)
                    + Mth.sin(phase * 5) * 2.5F * confirmation;
            lift = Mth.lerp(response, lift, targetLift);
            hover = Mth.lerp(response, hover, active ? 1 : 0);
            selection = Mth.lerp(response, selection, choice == selected ? 1 : 0);
            float horizontal = Mth.clamp((mouseX - getX()) / (CARD_WIDTH * layout.scale) * 2 - 1, -1, 1);
            float targetTilt = (!flat && active && this == hovered ? horizontal * 1.25F : 0)
                    + Mth.sin(phase * 4) * 0.35F * confirmation;
            if (target.details == 0) tilt = Mth.lerp(1 - (float) Math.exp(-delta * 10), tilt, targetTilt);
            setY(Math.round(layout.y - lift * layout.scale));
        }

        private void applyPose(GuiGraphics graphics) {
            graphics.pose().translate(layout.x, layout.y - lift * layout.scale, 0);
            graphics.pose().scale(layout.scale, layout.scale, 1);
            graphics.pose().translate(CARD_WIDTH / 2F, cardHeight / 2F, 0);
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(tilt));
            graphics.pose().translate(-CARD_WIDTH / 2F, -cardHeight / 2F, 0);
        }

        private void draw(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, float layer) {
            if (layout.opacity < 0.02F) return;
            isHovered = this == hovered;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, layer);
            renderWidget(graphics, mouseX, mouseY, partialTick);
            graphics.flush();
            graphics.pose().popPose();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            graphics.pose().pushPose();
            applyPose(graphics);
            graphics.setColor(1, 1, 1, layout.opacity);
            boolean borders = settings.cardBorders();
            boolean tooltipBorder = borders && settings.cardBorderStyle() == SelectionSettings.CardBorderStyle.TOOLTIP;
            int inset = tooltipBorder ? TOOLTIP_INSET : borders && !cover.equals(FALLBACK) ? 4 : 0;
            blit(graphics, cover, inset, inset, CARD_WIDTH - 2 * inset, cardHeight - 2 * inset,
                    (CARD_HEIGHT - cardHeight) / 2, CARD_HEIGHT - 2 * inset);
            int frameWidth = Math.round(layout.width);
            if (tooltipBorder) {
                if (frameWidth > CARD_WIDTH) {
                    graphics.fill(CARD_WIDTH - TOOLTIP_INSET, TOOLTIP_INSET, frameWidth - TOOLTIP_INSET,
                            cardHeight - TOOLTIP_INSET, Math.round(230 * layout.opacity) << 24 | 0x101217);
                }
                drawTooltipFrame(graphics, frameWidth, cardHeight);
            } else if (!borders) {
                if (frameWidth > CARD_WIDTH) graphics.fill(CARD_WIDTH, 0, frameWidth, cardHeight, 0x99000000);
            } else if (frameWidth == CARD_WIDTH) blit(graphics, tiled ? TILE : CARD, 0, 0, CARD_WIDTH, cardHeight, 0, cardHeight);
            else {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                ResourceLocation frame = tiled ? TILE_EXPANDED : EXPANDED;
                graphics.blit(frame, 0, 0, 0, 0, frameWidth - 3, cardHeight, EXPANDED_WIDTH, cardHeight);
                graphics.blit(frame, frameWidth - 3, 0, EXPANDED_WIDTH - 3, 0, 3, cardHeight, EXPANDED_WIDTH, cardHeight);
                RenderSystem.disableBlend();
            }
            graphics.setColor(1, 1, 1, 1);
            int textAlpha = Math.round(layout.opacity * 255) << 24;
            int selectionAlpha = Math.round(selection * layout.opacity * 255);
            int hoverAlpha = Math.round(hover * (1 - selection) * layout.opacity * 255);
            if (selectionAlpha > 0) graphics.renderOutline(2, 2, CARD_WIDTH - 4, cardHeight - 4, selectionAlpha << 24 | 0xf2cd83);
            if (hoverAlpha > 0) graphics.renderOutline(2, 2, CARD_WIDTH - 4, cardHeight - 4, hoverAlpha << 24 | 0xeeeeee);
            boolean outline = net.minecraft.util.GsonHelper.getAsBoolean(choice, "outline", true);
            float titleScale = Math.max(1.5F, Math.min(2, 114F / Math.max(1, font.width(getMessage()))));
            var lines = font.split(getMessage(), (int) (114 / titleScale));
            lines = lines.subList(0, Math.min(3, lines.size()));
            int titleHeight = Math.round(((lines.size() - 1) * font.lineHeight + 8) * titleScale);
            graphics.pose().pushPose();
            graphics.pose().translate(7, cardHeight - 18 - titleHeight, 0);
            graphics.pose().scale(titleScale, titleScale, 1);
            for (int index = 0; index < lines.size(); index++) SelectionText.draw(graphics, font, lines.get(index), 0, index * font.lineHeight, textAlpha | 0xffffff, outline);
            graphics.pose().popPose();
            String subtitle = DefinitionJson.component(choice, "subtitle").getString();
            SelectionText.draw(graphics, font, font.plainSubstrByWidth(subtitle, 114), 7, cardHeight - 15, textAlpha | 0xdddddd, outline);
            int descriptionAlpha = Math.round(layout.details * layout.opacity * 255);
            if (descriptionAlpha >= 4 && frameWidth > 140) {
                var description = font.split(DefinitionJson.component(choice, "description"), 230);
                descriptionScroll = Math.min(descriptionScroll, Math.max(0, description.size() * font.lineHeight - (cardHeight - 22)));
                graphics.enableScissor(Math.round(layout.x + 132 * layout.scale), getY() + Math.round(9 * layout.scale),
                        Math.round(layout.x + Math.min(366, frameWidth - 8) * layout.scale), getY() + Math.round((cardHeight - 9) * layout.scale));
                for (int index = 0; index < description.size(); index++) {
                    SelectionText.draw(graphics, font, description.get(index), 134, 10 + index * font.lineHeight - (int) descriptionScroll,
                            descriptionAlpha << 24 | 0xffffff, outline);
                }
                graphics.disableScissor();
            }
            if (locked(choice)) {
                graphics.fill(0, 0, frameWidth, cardHeight, Math.round(150 * layout.opacity) << 24);
            }
            int badgeY = 7;
            if (choice.has("party_size")) {
                int minimum = net.minecraft.util.GsonHelper.getAsInt(choice, "min_party_size", 0);
                int maximum = net.minecraft.util.GsonHelper.getAsInt(choice, "max_party_size", 0);
                var count = minimum > 0 && maximum > 0
                        ? Component.translatable("screen.kingdomsheritage.spawn_party_bounds", minimum, maximum)
                        : minimum > 0 ? Component.translatable("screen.kingdomsheritage.spawn_party_min_count", minimum)
                        : Component.translatable("screen.kingdomsheritage.spawn_party_max_count", maximum);
                int color = choice.has("party_size_locked") ? 0xffaaaa : 0xffffff;
                SelectionText.draw(graphics, font, count, CARD_WIDTH - 7 - font.width(count), badgeY, textAlpha | color);
                badgeY += font.lineHeight + 1;
            }
            if (choice.has("remaining")) {
                var count = Component.translatable("screen.kingdomsheritage.spawn_remaining", choice.get("remaining").getAsInt());
                int x = CARD_WIDTH - 7 - font.width(count);
                SelectionText.draw(graphics, font, count, x, badgeY, textAlpha | 0xffffff);
            }
            graphics.pose().popPose();
        }
    }

    private static void drawTooltipFrame(GuiGraphics graphics, int width, int height) {
        int inset = TOOLTIP_INSET;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        for (int row = 0; row < 3; row++) {
            int y = row == 2 ? height - inset : row * inset;
            int v = row == 2 ? CARD_HEIGHT - inset : row * inset;
            int targetHeight = row == 1 ? height - 2 * inset : inset;
            int sourceHeight = row == 1 ? CARD_HEIGHT - 2 * inset : inset;
            graphics.blit(TOOLTIP_FRAME, 0, y, inset, targetHeight, 0F, v, inset, sourceHeight, CARD_WIDTH, CARD_HEIGHT);
            graphics.blit(TOOLTIP_FRAME, width - inset, y, inset, targetHeight, (float) (CARD_WIDTH - inset), v,
                    inset, sourceHeight, CARD_WIDTH, CARD_HEIGHT);
            if (row != 1) {
                graphics.blit(TOOLTIP_FRAME, inset, y, width - 2 * inset, targetHeight, (float) inset, v,
                        CARD_WIDTH - 2 * inset, sourceHeight, CARD_WIDTH, CARD_HEIGHT);
            }
        }
        RenderSystem.disableBlend();
    }

    private static void blit(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height, int v, int textureHeight) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(texture, x, y, 0, v, width, height, width, textureHeight);
        RenderSystem.disableBlend();
    }
}
