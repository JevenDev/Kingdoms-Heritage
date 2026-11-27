package com.jvn.kingdomsheritage.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

public record SpawnGroup(String title, String titleKey, ResourceLocation image, List<String> locations) {
    public SpawnGroup {
        locations = List.copyOf(locations);
    }

    static SpawnGroup parse(JsonObject json) {
        var locations = DefinitionJson.ids(json, "locations", false);
        if (json.has("locations") && locations.size() != GsonHelper.getAsJsonArray(json, "locations").size()) {
            throw new IllegalArgumentException("Spawn group locations must be unique");
        }
        return new SpawnGroup(DefinitionJson.text(json, "title", 120, false),
                DefinitionJson.text(json, "title_key", 256, true), DefinitionJson.optionalId(json, "image"), locations);
    }

    public JsonObject json() {
        var json = new JsonObject();
        json.addProperty("title", title);
        if (!titleKey.isEmpty()) json.addProperty("title_key", titleKey);
        if (image != null) json.addProperty("image", image.toString());
        var members = new JsonArray();
        locations.forEach(members::add);
        json.add("locations", members);
        return json;
    }
}
