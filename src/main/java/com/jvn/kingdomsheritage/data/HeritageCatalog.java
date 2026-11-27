package com.jvn.kingdomsheritage.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jvn.kingdomsheritage.network.HeritageNetwork;
import java.io.IOException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

public final class HeritageCatalog {
    record Snapshot(Map<ResourceLocation, SpawnDefinition> spawns,
                    Map<ResourceLocation, KitDefinition> kits, Map<ResourceLocation, IntroDefinition> cinematics,
                    SelectionSettings selection, JsonObject payload) {
        IntroDefinition arrivalIntro(SpawnDefinition spawn, KitDefinition kit) {
            var intro = spawn.intro();
            if (intro != null && (!intro.inheritScene() || intro.scene() != null
                    || intro.control() == IntroDefinition.Control.DURING_TITLE)) return intro;
            var sceneId = kit == null ? null : kit.introScene();
            if ((kit == null || kit.inheritIntroScene()) && sceneId == null && intro != null) sceneId = selection.introScene();
            if (sceneId == null) return intro;
            var cinematic = cinematics.get(sceneId);
            return intro == null ? cinematic : intro.withSceneFrom(cinematic);
        }
    }
    private static final ResourceLocation SELECTION = ResourceLocation.fromNamespaceAndPath("kingdomsheritage", "selection");
    private static Snapshot current = new Snapshot(Map.of(), Map.of(), Map.of(), SelectionSettings.DEFAULT, new JsonObject());
    private static long revision;

    private HeritageCatalog() {}

    public static Map<ResourceLocation, SpawnDefinition> spawns() { return current.spawns; }
    public static Map<ResourceLocation, KitDefinition> kits() { return current.kits; }
    public static Map<ResourceLocation, IntroDefinition> cinematics() { return current.cinematics; }
    public static IntroDefinition arrivalIntro(SpawnDefinition spawn, KitDefinition kit) { return current.arrivalIntro(spawn, kit); }
    public static long revision() { return revision; }
    public static int guiScale() { return current.selection.guiScale(); }
    public static SelectionSettings.KitPreview kitPreview() { return current.selection.kitPreview(); }
    public static com.google.gson.JsonArray spawnChoices() { return current.payload.getAsJsonArray("spawns").deepCopy(); }
    public static JsonObject payload() { return current.payload.deepCopy(); }

    public static void register(AddReloadListenerEvent event) {
        event.addListener(new Loader());
    }

    private static ResourceLocation choiceId(ResourceLocation file, String prefix) {
        var id = file.withPath(file.getPath().substring(prefix.length()));
        if (id.toString().length() > CatalogPayload.MAX_CHOICE_ID_LENGTH) {
            throw new IllegalArgumentException("Selection ID exceeds " + CatalogPayload.MAX_CHOICE_ID_LENGTH + " characters: " + id);
        }
        return id;
    }

    static Snapshot parse(Map<ResourceLocation, JsonElement> resources) {
        SelectionSettings selection = resources.containsKey(SELECTION)
                ? SelectionSettings.parse(GsonHelper.convertToJsonObject(resources.get(SELECTION), "kingdomsheritage:selection"))
                : SelectionSettings.DEFAULT;
        Map<ResourceLocation, SpawnDefinition> spawns = new LinkedHashMap<>();
        Map<ResourceLocation, KitDefinition> kits = new LinkedHashMap<>();
        Map<ResourceLocation, IntroDefinition> cinematics = new LinkedHashMap<>();
        resources.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            if (entry.getKey().equals(SELECTION)) return;
            try {
                String path = entry.getKey().getPath();
                JsonObject json = entry.getValue().getAsJsonObject();
                if (!GsonHelper.getAsBoolean(json, "enabled", true)) return;
                if (path.startsWith("spawns/")) {
                    ResourceLocation id = choiceId(entry.getKey(), "spawns/");
                    spawns.put(id, SpawnDefinition.parse(id, json));
                } else if (path.startsWith("kits/")) {
                    ResourceLocation id = choiceId(entry.getKey(), "kits/");
                    kits.put(id, KitDefinition.parse(id, json));
                } else if (path.startsWith("cinematics/")) {
                    ResourceLocation id = ResourceLocation.fromNamespaceAndPath(entry.getKey().getNamespace(), path.substring(11));
                    cinematics.put(id, IntroDefinition.parse(json));
                }
            } catch (RuntimeException error) {
                throw new IllegalArgumentException("Invalid Heritage definition " + entry.getKey() + ": " + error.getMessage(), error);
            }
        });
        if (spawns.isEmpty() || spawns.size() > 50) {
            throw new IllegalArgumentException("Heritage requires between 1 and 50 enabled spawn locations");
        }
        if (spawns.values().stream().noneMatch(spawn -> spawn.maxUses() == 0)) {
            throw new IllegalArgumentException("All spawn locations have limited uses. Make one location unlimited or add a fallback-only card.");
        }
        for (int players = 1; players <= HeritageNetwork.MAX_PARTY_SIZE; players++) {
            int size = players;
            if (spawns.values().stream().noneMatch(spawn -> spawn.maxUses() == 0 && spawn.allowsPartySize(size))) {
                throw new IllegalArgumentException("No unlimited spawn location accepts a party of " + size + ". Adjust party size rules or add a fallback-only card.");
            }
        }
        if (kits.isEmpty() || kits.size() > 128) {
            throw new IllegalArgumentException("Heritage requires between 1 and 128 enabled kits");
        }
        validateIntroScene(selection.introScene(), SELECTION, cinematics);
        kits.values().forEach(kit -> validateIntroScene(kit.introScene(), kit.id(), cinematics));
        for (var spawn : spawns.values()) {
            for (String selector : spawn.kits()) {
                boolean found = selector.startsWith("#") ? kits.values().stream().anyMatch(kit -> kit.tags().contains(selector.substring(1)))
                        : kits.containsKey(ResourceLocation.parse(selector));
                if (!found) throw new IllegalArgumentException("Unknown or empty kit selector " + selector + " in " + spawn.id());
            }
            if (kits.values().stream().noneMatch(spawn::allows)) throw new IllegalArgumentException("No allowed kits for " + spawn.id());
        }
        Map<ResourceLocation, SpawnDefinition> sortedSpawns = new LinkedHashMap<>();
        spawns.values().stream().sorted(Comparator.comparingInt(SpawnDefinition::order).thenComparing(SpawnDefinition::id))
                .forEach(value -> sortedSpawns.put(value.id(), value));
        Map<ResourceLocation, KitDefinition> sortedKits = new LinkedHashMap<>();
        kits.values().stream().sorted(Comparator.comparingInt(KitDefinition::order).thenComparing(KitDefinition::id))
                .forEach(value -> sortedKits.put(value.id(), value));
        var payload = CatalogPayload.definitions(sortedSpawns, sortedKits, selection);
        CatalogPayload.validate(payload);
        return new Snapshot(java.util.Collections.unmodifiableMap(sortedSpawns), java.util.Collections.unmodifiableMap(sortedKits),
                java.util.Collections.unmodifiableMap(cinematics), selection, payload);
    }

    private static void validateIntroScene(ResourceLocation id, ResourceLocation owner, Map<ResourceLocation, IntroDefinition> cinematics) {
        if (id == null) return;
        var cinematic = cinematics.get(id);
        if (cinematic == null || cinematic.scene() == null) {
            throw new IllegalArgumentException("intro_scene in " + owner + " must reference a cinematic with a scene: " + id);
        }
    }

    private static final class Loader extends SimplePreparableReloadListener<Snapshot> {
        @Override
        protected Snapshot prepare(ResourceManager manager, ProfilerFiller profiler) {
            Map<ResourceLocation, JsonElement> resources = new LinkedHashMap<>();
            manager.listResources("heritage", id -> id.getPath().endsWith(".json")
                    && (id.getPath().startsWith("heritage/spawns/") || id.getPath().startsWith("heritage/kits/")
                    || id.getPath().startsWith("heritage/cinematics/")
                    || id.equals(SELECTION.withPath("heritage/selection.json"))))
                    .forEach((id, resource) -> {
                        try (var reader = resource.openAsReader()) {
                            String path = id.getPath();
                            resources.put(ResourceLocation.fromNamespaceAndPath(id.getNamespace(),
                                    path.substring("heritage/".length(), path.length() - ".json".length())), JsonParser.parseReader(reader));
                        } catch (IOException | com.google.gson.JsonParseException error) {
                            throw new IllegalArgumentException("Cannot read Heritage definition " + id, error);
                        }
                    });
            return parse(resources);
        }

        @Override
        protected void apply(Snapshot snapshot, ResourceManager manager, ProfilerFiller profiler) {
            current = snapshot;
            revision++;
        }
    }
}
