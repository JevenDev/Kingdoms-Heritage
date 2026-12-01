package com.jvn.kingdomsheritage;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

public final class HeritageConfig {
    public enum InventoryPolicy { REPLACE, PRESERVE }
    public enum SelectionMusicMode implements TranslatableEnum {
        ALTERNATE, ORIGINAL, SOLACE, EXCUSES;

        @Override
        public Component getTranslatedName() {
            return this == EXCUSES ? Component.translatable("music.kingdomsheritage.excuses")
                    : TranslatableEnum.super.getTranslatedName();
        }
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec CLIENT_SPEC;
    public static final ModConfigSpec.BooleanValue REDUCED_MOTION;
    public static final ModConfigSpec.BooleanValue SELECTION_MUSIC;
    public static final ModConfigSpec.EnumValue<SelectionMusicMode> SELECTION_MUSIC_MODE;
    public static final ModConfigSpec.EnumValue<InventoryPolicy> INVENTORY_POLICY;
    public static final ModConfigSpec.BooleanValue STARTER_KITS_ENABLED;
    public static final ModConfigSpec.BooleanValue EXEMPT_EXISTING_PLAYERS;
    public static final ModConfigSpec.BooleanValue WAKE_UP_ON_JOIN;
    public static final ModConfigSpec.BooleanValue WAKE_UP_ON_RESPAWN;
    public static final ModConfigSpec.BooleanValue HOMELAND_RESPAWN;
    public static final ModConfigSpec.BooleanValue RESPAWN_ENABLED;
    public static final ModConfigSpec.BooleanValue RESPAWN_WORLD_SPAWN;
    public static final ModConfigSpec.BooleanValue RESPAWN_ORIGINAL_SPAWN;
    public static final ModConfigSpec.BooleanValue RESPAWN_SAVED_SPAWN;
    public static final ModConfigSpec.IntValue RANDOM_RADIUS;
    public static final ModConfigSpec.IntValue SEARCH_RADIUS;
    public static final ModConfigSpec.IntValue STRUCTURE_SEARCH_RADIUS;
    public static final ModConfigSpec.IntValue STRUCTURE_SEARCH_CANDIDATES;
    public static final ModConfigSpec.IntValue STRUCTURE_SEARCH_TIMEOUT;
    public static final ModConfigSpec.IntValue BIOME_SEARCH_RADIUS;
    public static final ModConfigSpec.IntValue BIOME_SEARCH_TIMEOUT;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SCREEN_ORDER;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_SCREENS;

    static {
        var builder = new ModConfigSpec.Builder();
        RANDOM_RADIUS = builder.defineInRange("randomSpawnRadius", 2000, 16, 30000);
        SEARCH_RADIUS = builder.defineInRange("locationSearchRadius", 6400, 256, 30000);
        STRUCTURE_SEARCH_RADIUS = builder.comment("Maximum radius for expanding structure searches without an explicit search_radius. Location Search Radius controls the initial area.")
                .defineInRange("structureSearchRadius", 100000, 256, 1000000);
        STRUCTURE_SEARCH_CANDIDATES = builder.comment("Maximum candidate placements per structure search. Set to 0 to search the full configured radius.")
                .defineInRange("structureSearchMaxCandidates", 0, 0, 65536);
        STRUCTURE_SEARCH_TIMEOUT = builder.comment("Maximum seconds to find a structure and prepare safe ground, including chunk loading. Set to 0 for no timeout.")
                .defineInRange("structureSearchTimeoutSeconds", 0, 0, 3600);
        BIOME_SEARCH_RADIUS = builder.comment("Maximum radius for biome searches without an explicit search_radius.")
                .defineInRange("biomeSearchRadius", 100000, 256, 1000000);
        BIOME_SEARCH_TIMEOUT = builder.comment("Maximum seconds to locate a biome and verify safe ground, including chunk loading. Set to 0 for no timeout.")
                .defineInRange("biomeSearchTimeoutSeconds", 180, 0, 3600);
        INVENTORY_POLICY = builder.comment("PRESERVE keeps existing gear and drops any kit items that do not fit at arrival. REPLACE clears existing gear before giving the kit.")
                .defineEnum("inventoryPolicy", InventoryPolicy.PRESERVE);
        STARTER_KITS_ENABLED = builder.comment("Whether to let players choose and receive starter kits. When disabled, only the starting location is chosen, including after /heritage reset.")
                .worldRestart()
                .define("starterKitsEnabled", true);
        EXEMPT_EXISTING_PLAYERS = builder.define("exemptExistingPlayers", true);
        WAKE_UP_ON_JOIN = builder.comment("Play the wake-up cinematic when returning to a world or server.")
                .define("wakeUpOnJoin", false);
        WAKE_UP_ON_RESPAWN = builder.comment("Play the wake-up cinematic after respawning from death.")
                .define("wakeUpOnRespawn", false);
        HOMELAND_RESPAWN = builder.define("homelandRespawn", true);
        builder.push("respawn");
        RESPAWN_ENABLED = builder.comment("Enable the Heritage respawn picker. If one destination is enabled, the regular Respawn button uses it directly.")
                .worldRestart().define("enabled", true);
        RESPAWN_WORLD_SPAWN = builder.comment("Allow the world spawn as a Heritage respawn destination.")
                .worldRestart().define("worldSpawn", true);
        RESPAWN_ORIGINAL_SPAWN = builder.comment("Allow the player's original Heritage spawn as a respawn destination.")
                .worldRestart().define("originalSpawn", true);
        RESPAWN_SAVED_SPAWN = builder.comment("Allow the player's saved bed, anchor, or other saved spawn.")
                .worldRestart().define("savedSpawn", true);
        builder.pop();
        builder.push("screenFlow");
        SCREEN_ORDER = builder.comment("Order overrides within each declared placement, for example examplevr:setup=200. Applied on server startup.")
                .defineListAllowEmpty("order", List.<String>of(), value -> value instanceof String);
        DISABLED_SCREENS = builder.comment("Optional screen IDs to disable. Unknown IDs and disabling required steps prevent server startup.")
                .defineListAllowEmpty("disabled", List.<String>of(), value -> value instanceof String);
        builder.pop();
        SPEC = builder.build();
        var client = new ModConfigSpec.Builder();
        REDUCED_MOTION = client.define("reducedMotion", false);
        SELECTION_MUSIC = client.define("selectionMusic", true);
        SELECTION_MUSIC_MODE = client.comment("ALTERNATE rotates through the tracks across character creation sessions. ORIGINAL, SOLACE, and EXCUSES repeat the chosen track.")
                .defineEnum("selectionMusicMode", SelectionMusicMode.ALTERNATE);
        CLIENT_SPEC = client.build();
    }

    private HeritageConfig() {}
}
