package com.whidte.trulybestfriends;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.whidte.trulybestfriends.network.PetIOUtil;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * JSON-based configuration ({@code config/trulybestfriends.json}) for Fabric.
 * Values are loaded at startup and kept in static fields. Missing default keys
 * are topped up on load without overwriting user edits, and runtime list
 * additions via {@code /tbf} persist back to disk.
 */
public class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("trulybestfriends.json");
    }
    private static boolean configFileParsed;

    public static final boolean PERFORMANCE_MODE_DEFAULT = false;
    public static final int PERFORMANCE_MODE_SYNC_INTERVAL_TICKS_DEFAULT = 5;
    public static final int BOSS_FIGHT_PET_LIMIT_DEFAULT = -1;
    public static final List<String> OWNER_NBT_FIELDS_DEFAULT = List.of("Owner", "OwnerUUID");
    public static final int SYNC_INTERVAL_TICKS_DEFAULT = 103;
    public static final int LOCAL_SYNC_INTERVAL_TICKS_DEFAULT = 5;
    public static final int SAVE_PET_DATA_COOLDOWN_TICKS_DEFAULT = 100;
    public static final double RECALL_RANGE_DEFAULT = 16.0;
    public static final int RECALL_COOLDOWN_MS_DEFAULT = 3000;
    public static final int MAX_PETS_DEFAULT = 64;
    public static final boolean ENHANCED_PET_AI_DEFAULT = false;
    public static final boolean DELETE_STORED_PETS_DIRECTLY_DEFAULT = false;
    public static final boolean NATURAL_DEATH_DEFAULT = false;
    public static final int AREA_RECALL_DEFAULT_RANGE_DEFAULT = 8;
    public static final int MAX_PENDING_SUMMONS_DEFAULT = 6;
    public static final int SUMMON_BOTTLE_RIGHT_OFFSET_DEFAULT = 8;
    public static final int SUMMON_BOTTLE_VERTICAL_OFFSET_DEFAULT = 0;
    public static final String REVIVE_ITEM_DEFAULT = "minecraft:totem_of_undying";
    public static final String MANUAL_REGISTER_ITEM_DEFAULT = "minecraft:feather";
    public static final boolean CONSUME_MANUAL_REGISTER_ITEM_DEFAULT = false;
    public static final int MANUAL_REGISTER_ITEM_CONSUME_COUNT_DEFAULT = 1;
    public static final int REVIVE_ITEM_COUNT_DEFAULT = 1;
    public static final int REVIVE_COOLDOWN_SECONDS_DEFAULT = 120;
    public static final boolean SCALE_REVIVE_ITEM_BY_HEALTH_DEFAULT = false;
    public static final double REVIVE_ITEM_HEALTH_STEP_DEFAULT = 20.0;
    public static final int HEAL_HUNGER_COST_DEFAULT = 3;
    public static final int ADVANCED_HEAL_HUNGER_COST_DEFAULT = 9;
    public static final int HEAL_PULSE_INTERVAL_TICKS_DEFAULT = 50;
    public static final int ADVANCED_HEAL_PULSE_INTERVAL_TICKS_DEFAULT = 25;
    public static final int HEAL_DURATION_PER_CLICK_TICKS_DEFAULT = 300;
    public static final int HEAL_MAX_DURATION_TICKS_DEFAULT = 1200;
    public static final double HEAL_FLAT_AMOUNT_DEFAULT = 1.0;
    public static final double HEAL_MAX_HEALTH_FRACTION_DEFAULT = 0.01;
    public static final boolean ENABLE_LOGIN_LOAD_DIAGNOSTICS_DEFAULT = false;
    public static final List<String> ENTITY_REVIVE_ITEMS_DEFAULT = List.of();

    public static final List<String> AUTO_REGISTER_BLACKLIST_DEFAULT = List.of(
            "hundred_years_war:*",
            "irons_spellbooks:spectral_steed",
            "irons_spellbooks:summoned_vex",
            "irons_spellbooks:summoned_zombie",
            "irons_spellbooks:summoned_skeleton",
            "irons_spellbooks:summoned_polar_bear",
            "irons_spellbooks:summoned_sword",
            "irons_spellbooks:summoned_claymore",
            "irons_spellbooks:summoned_rapier",
            "irons_spellbooks:spectral_hammer",
            "irons_spellbooks:wisp",
            "irons_spellbooks:root",
            "touhou_little_maid:broom",
            "touhou_little_maid:chair"
    );

    public static final List<String> NO_REVIVE_WHITELIST_DEFAULT = List.of();

    public static final List<String> CLEAR_ON_DEATH_WHITELIST_DEFAULT = List.of(
            "touhou_little_maid:maid",
            "goety:vex_servant",
            "goety:wither_skeleton_servant",
            "goety:border_wraith_servant",
            "goety:haunted_armor_servant",
            "goety:blackguard_servant",
            "goety:vanguard_servant",
            "goety:doppelganger",
            "goety:guardian_servant",
            "goety:stone_ministrosity",
            "goety:redstone_ministrosity",
            "goety:ice_golem",
            "goety:blaze_servant",
            "goety:inferno",
            "goety:mini_ghast",
            "goety:ghast_servant",
            "goety:malghast",
            "goety:blastling_servant",
            "goety:snareling_servant",
            "goety:watchling_servant",
            "goety:haunted_skull",
            "goety:phantom_servant",
            "goety:reaper_servant",
            "goety:wraith_servant",
            "goety:muck_wraith_servant",
            "goety:zombie_servant",
            "goety:zombie_villager_servant",
            "goety:husk_servant",
            "goety:drowned_servant",
            "goety:frozen_zombie_servant",
            "goety:jungle_zombie_servant",
            "goety:frayed_servant",
            "goety:zpiglin_servant",
            "goety:zpiglin_brute_servant",
            "goety:zombie_vindicator",
            "goety:skeleton_servant",
            "goety:stray_servant",
            "goety:mossy_skeleton_servant",
            "goety:sunken_skeleton_servant",
            "goety:rattled_servant",
            "goety:skeleton_pillager",
            "goety:carrion_fly",
            "goety:carrion_maggot",
            "goety:black_wolf",
            "goety:skeleton_wolf",
            "goety:winter_wolf",
            "goety:stormhound",
            "goety:hellhound",
            "goety:twilight_goat",
            "goety:snapper",
            "goety:bear_servant",
            "goety:polar_bear_servant",
            "goety:hoglin_servant",
            "goety:gnasher",
            "goety:leapleaf",
            "goety:slime_servant",
            "goety:magma_cube_servant",
            "goety:crypt_slime_servant",
            "goety:tropical_slime_servant",
            "goety:whisperer",
            "goety:wavewhisperer"
    );

    public static final List<String> PRESENCE_PROBE_WHITELIST_DEFAULT = List.of();
    public static final List<String> CLAIMABLE_PET_WHITELIST_DEFAULT = List.of(
            "minecraft:camel",
            "minecraft:allay"
    );

    public static volatile List<String> ownerNbtFields = OWNER_NBT_FIELDS_DEFAULT;
    static volatile List<String[]> ownerNbtPaths = OwnerNbtResolver.parsePaths(ownerNbtFields);
    public static volatile boolean performanceMode = PERFORMANCE_MODE_DEFAULT;
    public static volatile int performanceModeSyncIntervalTicks = PERFORMANCE_MODE_SYNC_INTERVAL_TICKS_DEFAULT;
    public static volatile int bossFightPetLimit = BOSS_FIGHT_PET_LIMIT_DEFAULT;
    public static volatile int syncIntervalTicks = SYNC_INTERVAL_TICKS_DEFAULT;
    public static volatile int localSyncIntervalTicks = LOCAL_SYNC_INTERVAL_TICKS_DEFAULT;
    public static volatile int savePetDataCooldownTicks = SAVE_PET_DATA_COOLDOWN_TICKS_DEFAULT;
    public static volatile double recallRange = RECALL_RANGE_DEFAULT;
    public static volatile int recallCooldownMs = RECALL_COOLDOWN_MS_DEFAULT;
    public static volatile int maxPets = MAX_PETS_DEFAULT;
    public static volatile boolean enhancedPetAi = ENHANCED_PET_AI_DEFAULT;
    public static volatile boolean deleteStoredPetsDirectly = DELETE_STORED_PETS_DIRECTLY_DEFAULT;
    public static volatile boolean naturalDeath = NATURAL_DEATH_DEFAULT;
    public static volatile int areaRecallDefaultRange = AREA_RECALL_DEFAULT_RANGE_DEFAULT;
    public static volatile int maxPendingSummons = MAX_PENDING_SUMMONS_DEFAULT;
    public static volatile int summonBottleRightOffset = SUMMON_BOTTLE_RIGHT_OFFSET_DEFAULT;
    public static volatile int summonBottleVerticalOffset = SUMMON_BOTTLE_VERTICAL_OFFSET_DEFAULT;
    public static volatile String reviveItem = REVIVE_ITEM_DEFAULT;
    public static volatile String manualRegisterItem = MANUAL_REGISTER_ITEM_DEFAULT;
    public static volatile boolean consumeManualRegisterItem = CONSUME_MANUAL_REGISTER_ITEM_DEFAULT;
    public static volatile int manualRegisterItemConsumeCount = MANUAL_REGISTER_ITEM_CONSUME_COUNT_DEFAULT;
    public static volatile int reviveItemCount = REVIVE_ITEM_COUNT_DEFAULT;
    public static volatile int reviveCooldownSeconds = REVIVE_COOLDOWN_SECONDS_DEFAULT;
    public static volatile boolean scaleReviveItemByHealth = SCALE_REVIVE_ITEM_BY_HEALTH_DEFAULT;
    public static volatile double reviveItemHealthStep = REVIVE_ITEM_HEALTH_STEP_DEFAULT;
    public static volatile int healHungerCost = HEAL_HUNGER_COST_DEFAULT;
    public static volatile int advancedHealHungerCost = ADVANCED_HEAL_HUNGER_COST_DEFAULT;
    public static volatile int healPulseIntervalTicks = HEAL_PULSE_INTERVAL_TICKS_DEFAULT;
    public static volatile int advancedHealPulseIntervalTicks = ADVANCED_HEAL_PULSE_INTERVAL_TICKS_DEFAULT;
    public static volatile int healDurationPerClickTicks = HEAL_DURATION_PER_CLICK_TICKS_DEFAULT;
    public static volatile int healMaxDurationTicks = HEAL_MAX_DURATION_TICKS_DEFAULT;
    public static volatile double healFlatAmount = HEAL_FLAT_AMOUNT_DEFAULT;
    public static volatile double healMaxHealthFraction = HEAL_MAX_HEALTH_FRACTION_DEFAULT;
    public static volatile boolean enableLoginLoadDiagnostics = ENABLE_LOGIN_LOAD_DIAGNOSTICS_DEFAULT;
    public static volatile List<String> entityReviveItems = List.of();
    static volatile ReviveCostResolver.ParsedRules entityReviveItemRules = ReviveCostResolver.ParsedRules.EMPTY;
    public static volatile Set<String> autoRegisterBlacklist = Set.of();
    private static volatile EntityTypeListMatcher.CompiledList compiledAutoRegisterBlacklist = EntityTypeListMatcher.CompiledList.EMPTY;
    public static volatile Set<String> noReviveWhitelist = Set.of();
    private static volatile EntityTypeListMatcher.CompiledList compiledNoReviveWhitelist = EntityTypeListMatcher.CompiledList.EMPTY;
    public static volatile Set<String> clearOnDeathWhitelist = Set.of();
    private static volatile EntityTypeListMatcher.CompiledList compiledClearOnDeathWhitelist = EntityTypeListMatcher.CompiledList.EMPTY;
    public static volatile Set<String> presenceProbeWhitelist = Set.of();
    private static volatile EntityTypeListMatcher.CompiledList compiledPresenceProbeWhitelist = EntityTypeListMatcher.CompiledList.EMPTY;
    public static volatile Set<String> claimablePetWhitelist = Set.of();
    private static volatile EntityTypeListMatcher.CompiledList compiledClaimablePetWhitelist = EntityTypeListMatcher.CompiledList.EMPTY;

    /** 解析目标宠物当前生效的复活材料与数量（考虑 entityReviveItems 与血量阶段）。 */
    public static ReviveCostResolver.ReviveCost resolveReviveCost(@Nullable CompoundTag nbt) {
        String entityType = nbt != null ? nbt.getString("EntityType") : null;
        float maxHealth = PetIOUtil.maxHealthFrom(nbt);
        return ReviveCostResolver.resolve(entityType, maxHealth, entityReviveItemRules,
                reviveItem, reviveItemCount, scaleReviveItemByHealth, reviveItemHealthStep);
    }

    public enum EntityTypeList {
        AUTO_REGISTER_BLACKLIST("autoRegisterBlacklist", "auto_register_blacklist",
                (values, compiled) -> { autoRegisterBlacklist = values; compiledAutoRegisterBlacklist = compiled; }),
        NO_REVIVE_WHITELIST("noReviveWhitelist", "no_revive_whitelist",
                (values, compiled) -> { noReviveWhitelist = values; compiledNoReviveWhitelist = compiled; }),
        CLEAR_ON_DEATH_WHITELIST("clearOnDeathWhitelist", "clear_on_death_whitelist",
                (values, compiled) -> { clearOnDeathWhitelist = values; compiledClearOnDeathWhitelist = compiled; }),
        CLAIMABLE_PET_WHITELIST("claimablePetWhitelist", "claimable_pet_whitelist",
                (values, compiled) -> { claimablePetWhitelist = values; compiledClaimablePetWhitelist = compiled; });

        final String commandLiteral;
        final String translationSuffix;
        private final BiConsumer<Set<String>, EntityTypeListMatcher.CompiledList> applier;

        EntityTypeList(String commandLiteral, String translationSuffix,
                       BiConsumer<Set<String>, EntityTypeListMatcher.CompiledList> applier) {
            this.commandLiteral = commandLiteral;
            this.translationSuffix = translationSuffix;
            this.applier = applier;
        }

        public String commandLiteral() { return commandLiteral; }
        public String translationSuffix() { return translationSuffix; }

        void apply(List<String> values) {
            Set<String> set = Set.copyOf(values);
            applier.accept(set, EntityTypeListMatcher.CompiledList.compile(set));
        }
    }

    private Config() {}

    /** Loads the JSON config file (or defaults) into the static fields. Idempotent. */
    public static synchronized void load() {
        boolean fileExistedBeforeLoad = Files.exists(configFile());
        JsonObject root = readFile();

        List<String> loadedOwnerFields = stringList(root, "ownerNbtFields", OWNER_NBT_FIELDS_DEFAULT);
        loadedOwnerFields.removeIf(path -> !OwnerNbtResolver.isValidPath(path));
        ownerNbtFields = List.copyOf(loadedOwnerFields);
        ownerNbtPaths = OwnerNbtResolver.parsePaths(ownerNbtFields);

        performanceMode = bool(root, "performanceMode", PERFORMANCE_MODE_DEFAULT);
        performanceModeSyncIntervalTicks = clampedInt(root, "performanceModeSyncIntervalTicks",
                PERFORMANCE_MODE_SYNC_INTERVAL_TICKS_DEFAULT, 1, 1200);
        bossFightPetLimit = clampedInt(root, "bossFightPetLimit", BOSS_FIGHT_PET_LIMIT_DEFAULT, -1, 512);
        syncIntervalTicks = clampedInt(root, "syncIntervalTicks", SYNC_INTERVAL_TICKS_DEFAULT, 0, 1200);
        localSyncIntervalTicks = clampedInt(root, "localSyncIntervalTicks", LOCAL_SYNC_INTERVAL_TICKS_DEFAULT, 1, 100);
        savePetDataCooldownTicks = clampedInt(root, "savePetDataCooldownTicks",
                SAVE_PET_DATA_COOLDOWN_TICKS_DEFAULT, 1, 1200);
        recallRange = clampedDouble(root, "recallRange", RECALL_RANGE_DEFAULT, -1.0, 64.0);
        recallCooldownMs = clampedInt(root, "recallCooldownMs", RECALL_COOLDOWN_MS_DEFAULT, 250, 30000);
        maxPets = clampedInt(root, "maxPets", MAX_PETS_DEFAULT, 1, 512);
        enhancedPetAi = bool(root, "enhancedPetAi", ENHANCED_PET_AI_DEFAULT);
        deleteStoredPetsDirectly = bool(root, "deleteStoredPetsDirectly", DELETE_STORED_PETS_DIRECTLY_DEFAULT);
        naturalDeath = bool(root, "naturalDeath", NATURAL_DEATH_DEFAULT);
        areaRecallDefaultRange = clampedInt(root, "areaRecallDefaultRange", AREA_RECALL_DEFAULT_RANGE_DEFAULT, 1, 16);
        maxPendingSummons = clampedInt(root, "maxPendingSummons", MAX_PENDING_SUMMONS_DEFAULT, 1, 8);
        summonBottleRightOffset = clampedInt(root, "summonBottleRightOffset",
                SUMMON_BOTTLE_RIGHT_OFFSET_DEFAULT, 0, 4096);
        summonBottleVerticalOffset = clampedInt(root, "summonBottleVerticalOffset",
                SUMMON_BOTTLE_VERTICAL_OFFSET_DEFAULT, -4096, 4096);
        reviveItem = string(root, "reviveItem", REVIVE_ITEM_DEFAULT);
        manualRegisterItem = validItemId(root, "manualRegisterItem", MANUAL_REGISTER_ITEM_DEFAULT);
        consumeManualRegisterItem = bool(root, "consumeManualRegisterItem", CONSUME_MANUAL_REGISTER_ITEM_DEFAULT);
        manualRegisterItemConsumeCount = clampedInt(root, "manualRegisterItemConsumeCount",
                MANUAL_REGISTER_ITEM_CONSUME_COUNT_DEFAULT, 1, 64);
        reviveItemCount = clampedInt(root, "reviveItemCount", REVIVE_ITEM_COUNT_DEFAULT, 1, 64);
        reviveCooldownSeconds = clampedInt(root, "reviveCooldownSeconds", REVIVE_COOLDOWN_SECONDS_DEFAULT, 0, 86400);
        scaleReviveItemByHealth = bool(root, "scaleReviveItemByHealth", SCALE_REVIVE_ITEM_BY_HEALTH_DEFAULT);
        reviveItemHealthStep = clampedDouble(root, "reviveItemHealthStep",
                REVIVE_ITEM_HEALTH_STEP_DEFAULT, 1.0, 100000.0);
        healHungerCost = clampedInt(root, "healHungerCost", HEAL_HUNGER_COST_DEFAULT, 0, 20);
        advancedHealHungerCost = clampedInt(root, "advancedHealHungerCost", ADVANCED_HEAL_HUNGER_COST_DEFAULT, 0, 20);
        healPulseIntervalTicks = clampedInt(root, "healPulseIntervalTicks", HEAL_PULSE_INTERVAL_TICKS_DEFAULT, 1, 1200);
        advancedHealPulseIntervalTicks = clampedInt(root, "advancedHealPulseIntervalTicks",
                ADVANCED_HEAL_PULSE_INTERVAL_TICKS_DEFAULT, 1, 1200);
        healDurationPerClickTicks = clampedInt(root, "healDurationPerClickTicks",
                HEAL_DURATION_PER_CLICK_TICKS_DEFAULT, 1, 72000);
        healMaxDurationTicks = clampedInt(root, "healMaxDurationTicks", HEAL_MAX_DURATION_TICKS_DEFAULT, 1, 72000);
        healFlatAmount = clampedDouble(root, "healFlatAmount", HEAL_FLAT_AMOUNT_DEFAULT, 0.0, 1000000.0);
        healMaxHealthFraction = clampedDouble(root, "healMaxHealthFraction",
                HEAL_MAX_HEALTH_FRACTION_DEFAULT, 0.0, 1.0);
        enableLoginLoadDiagnostics = bool(root, "enableLoginLoadDiagnostics", ENABLE_LOGIN_LOAD_DIAGNOSTICS_DEFAULT);

        List<String> loadedReviveItems = stringList(root, "entityReviveItems", ENTITY_REVIVE_ITEMS_DEFAULT);
        loadedReviveItems.removeIf(rule -> !ReviveCostResolver.isValidRule(rule));
        entityReviveItems = List.copyOf(loadedReviveItems);
        entityReviveItemRules = ReviveCostResolver.parseRules(entityReviveItems);

        EntityTypeList.AUTO_REGISTER_BLACKLIST.apply(
                stringList(root, "autoRegisterBlacklist", AUTO_REGISTER_BLACKLIST_DEFAULT));
        EntityTypeList.NO_REVIVE_WHITELIST.apply(
                stringList(root, "noReviveWhitelist", NO_REVIVE_WHITELIST_DEFAULT));
        EntityTypeList.CLEAR_ON_DEATH_WHITELIST.apply(
                stringList(root, "clearOnDeathWhitelist", CLEAR_ON_DEATH_WHITELIST_DEFAULT));
        EntityTypeList.CLAIMABLE_PET_WHITELIST.apply(
                stringList(root, "claimablePetWhitelist", CLAIMABLE_PET_WHITELIST_DEFAULT));

        presenceProbeWhitelist = Set.copyOf(
                stringList(root, "presenceProbeWhitelist", PRESENCE_PROBE_WHITELIST_DEFAULT));
        compiledPresenceProbeWhitelist = EntityTypeListMatcher.CompiledList.compile(presenceProbeWhitelist);

        persistDefaultsIfNeeded(fileExistedBeforeLoad, root);
    }

    private static void persistDefaultsIfNeeded(boolean fileExistedBeforeLoad, JsonObject loadedRoot) {
        if (!fileExistedBeforeLoad) {
            writeFileQuietly(buildDefaultConfig());
            return;
        }
        if (!configFileParsed) return;
        JsonObject completed = mergeWithDefaults(loadedRoot);
        if (!completed.equals(loadedRoot)) {
            writeFileQuietly(completed);
        }
    }

    /** Adds an entity type to the selected runtime list and persists the JSON config. */
    public static synchronized boolean addEntityType(EntityTypeList list, String entityTypeId) {
        String key = list.commandLiteral();
        JsonObject root = readFile();
        JsonArray updated = root.has(key) && root.get(key).isJsonArray()
                ? root.get(key).getAsJsonArray()
                : new JsonArray();
        List<String> values = new ArrayList<>();
        for (JsonElement element : updated) {
            if (element.isJsonPrimitive()) {
                String value = element.getAsString();
                if (value.equals(entityTypeId)) return false;
                values.add(value);
            }
        }
        values.add(entityTypeId);
        updated.add(entityTypeId);
        root.add(key, updated);
        writeFile(mergeWithDefaults(root));
        list.apply(values);
        return true;
    }

    private static JsonObject readFile() {
        configFileParsed = false;
        Path file = configFile();
        try {
            if (Files.exists(file)) {
                JsonElement element = JsonParser.parseString(Files.readString(file));
                if (element.isJsonObject()) {
                    configFileParsed = true;
                    return element.getAsJsonObject();
                }
            }
        } catch (IOException | RuntimeException e) {
            trulybestfriends.LOGGER.error("Failed to read config file {}: {}", file, e.getMessage());
        }
        return new JsonObject();
    }

    private static void writeFile(JsonObject root) {
        Path file = configFile();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root));
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to write config file {}: {}", file, e.getMessage());
            throw new RuntimeException(e);
        }
    }

    private static JsonObject buildDefaultConfig() {
        JsonObject root = new JsonObject();
        addList(root, "ownerNbtFields", OWNER_NBT_FIELDS_DEFAULT);
        root.addProperty("performanceMode", PERFORMANCE_MODE_DEFAULT);
        root.addProperty("performanceModeSyncIntervalTicks", PERFORMANCE_MODE_SYNC_INTERVAL_TICKS_DEFAULT);
        root.addProperty("bossFightPetLimit", BOSS_FIGHT_PET_LIMIT_DEFAULT);
        root.addProperty("syncIntervalTicks", SYNC_INTERVAL_TICKS_DEFAULT);
        root.addProperty("localSyncIntervalTicks", LOCAL_SYNC_INTERVAL_TICKS_DEFAULT);
        root.addProperty("savePetDataCooldownTicks", SAVE_PET_DATA_COOLDOWN_TICKS_DEFAULT);
        root.addProperty("recallRange", RECALL_RANGE_DEFAULT);
        root.addProperty("recallCooldownMs", RECALL_COOLDOWN_MS_DEFAULT);
        root.addProperty("maxPets", MAX_PETS_DEFAULT);
        root.addProperty("enhancedPetAi", ENHANCED_PET_AI_DEFAULT);
        root.addProperty("deleteStoredPetsDirectly", DELETE_STORED_PETS_DIRECTLY_DEFAULT);
        root.addProperty("naturalDeath", NATURAL_DEATH_DEFAULT);
        root.addProperty("areaRecallDefaultRange", AREA_RECALL_DEFAULT_RANGE_DEFAULT);
        root.addProperty("maxPendingSummons", MAX_PENDING_SUMMONS_DEFAULT);
        root.addProperty("summonBottleRightOffset", SUMMON_BOTTLE_RIGHT_OFFSET_DEFAULT);
        root.addProperty("summonBottleVerticalOffset", SUMMON_BOTTLE_VERTICAL_OFFSET_DEFAULT);
        root.addProperty("reviveItem", REVIVE_ITEM_DEFAULT);
        root.addProperty("manualRegisterItem", MANUAL_REGISTER_ITEM_DEFAULT);
        root.addProperty("consumeManualRegisterItem", CONSUME_MANUAL_REGISTER_ITEM_DEFAULT);
        root.addProperty("manualRegisterItemConsumeCount", MANUAL_REGISTER_ITEM_CONSUME_COUNT_DEFAULT);
        root.addProperty("reviveItemCount", REVIVE_ITEM_COUNT_DEFAULT);
        root.addProperty("reviveCooldownSeconds", REVIVE_COOLDOWN_SECONDS_DEFAULT);
        root.addProperty("scaleReviveItemByHealth", SCALE_REVIVE_ITEM_BY_HEALTH_DEFAULT);
        root.addProperty("reviveItemHealthStep", REVIVE_ITEM_HEALTH_STEP_DEFAULT);
        root.addProperty("healHungerCost", HEAL_HUNGER_COST_DEFAULT);
        root.addProperty("advancedHealHungerCost", ADVANCED_HEAL_HUNGER_COST_DEFAULT);
        root.addProperty("healPulseIntervalTicks", HEAL_PULSE_INTERVAL_TICKS_DEFAULT);
        root.addProperty("advancedHealPulseIntervalTicks", ADVANCED_HEAL_PULSE_INTERVAL_TICKS_DEFAULT);
        root.addProperty("healDurationPerClickTicks", HEAL_DURATION_PER_CLICK_TICKS_DEFAULT);
        root.addProperty("healMaxDurationTicks", HEAL_MAX_DURATION_TICKS_DEFAULT);
        root.addProperty("healFlatAmount", HEAL_FLAT_AMOUNT_DEFAULT);
        root.addProperty("healMaxHealthFraction", HEAL_MAX_HEALTH_FRACTION_DEFAULT);
        root.addProperty("enableLoginLoadDiagnostics", ENABLE_LOGIN_LOAD_DIAGNOSTICS_DEFAULT);
        addList(root, "entityReviveItems", ENTITY_REVIVE_ITEMS_DEFAULT);
        addList(root, "autoRegisterBlacklist", AUTO_REGISTER_BLACKLIST_DEFAULT);
        addList(root, "noReviveWhitelist", NO_REVIVE_WHITELIST_DEFAULT);
        addList(root, "clearOnDeathWhitelist", CLEAR_ON_DEATH_WHITELIST_DEFAULT);
        addList(root, "presenceProbeWhitelist", PRESENCE_PROBE_WHITELIST_DEFAULT);
        addList(root, "claimablePetWhitelist", CLAIMABLE_PET_WHITELIST_DEFAULT);
        return root;
    }

    private static JsonObject mergeWithDefaults(JsonObject existing) {
        JsonObject merged = buildDefaultConfig();
        for (java.util.Map.Entry<String, JsonElement> entry : existing.entrySet()) {
            merged.add(entry.getKey(), entry.getValue());
        }
        return merged;
    }

    private static void addList(JsonObject root, String key, List<String> values) {
        JsonArray array = new JsonArray();
        for (String value : values) array.add(value);
        root.add(key, array);
    }

    private static void writeFileQuietly(JsonObject root) {
        try {
            writeFile(root);
        } catch (RuntimeException ignored) {
        }
    }

    private static boolean bool(JsonObject root, String key, boolean fallback) {
        if (root.has(key) && root.get(key).isJsonPrimitive()) {
            try {
                return root.get(key).getAsBoolean();
            } catch (RuntimeException ignored) {}
        }
        return fallback;
    }

    private static int clampedInt(JsonObject root, String key, int fallback, int min, int max) {
        int value = fallback;
        if (root.has(key) && root.get(key).isJsonPrimitive()) {
            try {
                value = root.get(key).getAsInt();
            } catch (RuntimeException ignored) {}
        }
        return Math.max(min, Math.min(max, value));
    }

    private static double clampedDouble(JsonObject root, String key, double fallback, double min, double max) {
        double value = fallback;
        if (root.has(key) && root.get(key).isJsonPrimitive()) {
            try {
                value = root.get(key).getAsDouble();
            } catch (RuntimeException ignored) {}
        }
        return Math.max(min, Math.min(max, value));
    }

    private static String string(JsonObject root, String key, String fallback) {
        if (root.has(key) && root.get(key).isJsonPrimitive()) {
            return root.get(key).getAsString();
        }
        return fallback;
    }

    private static String validItemId(JsonObject root, String key, String fallback) {
        String value = string(root, key, fallback);
        return ResourceLocation.tryParse(value) != null ? value : fallback;
    }

    private static List<String> stringList(JsonObject root, String key, List<String> fallback) {
        if (!root.has(key) || !root.get(key).isJsonArray()) return new ArrayList<>(fallback);
        List<String> result = new ArrayList<>();
        for (JsonElement element : root.get(key).getAsJsonArray()) {
            if (element.isJsonPrimitive()) result.add(element.getAsString());
        }
        return result;
    }

    @Environment(EnvType.CLIENT)
    public static String getDimensionDisplayName(String dimKey) {
        String translationKey = getDimensionTranslationKey(dimKey);
        if (translationKey != null && I18n.exists(translationKey)) {
            return I18n.get(translationKey);
        }
        return formatDimensionId(dimKey);
    }

    private static String formatDimensionId(String dimKey) {
        if (dimKey == null || dimKey.isEmpty()) return null;

        String normalizedDimKey = dimKey.toLowerCase(Locale.ROOT);
        ResourceLocation id = ResourceLocation.tryParse(normalizedDimKey);
        String path = id != null ? id.getPath() : normalizedDimKey;
        String[] words = path.replace('/', '_').split("_");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.isEmpty() ? dimKey : result.toString();
    }

    static String getDimensionTranslationKey(String dimKey) {
        if (dimKey == null || dimKey.isEmpty()) return null;
        ResourceLocation id = ResourceLocation.tryParse(dimKey.toLowerCase(Locale.ROOT));
        return id != null ? "dimension." + id.getNamespace() + "." + id.getPath().replace('/', '.') : null;
    }

    public static boolean isAutoRegisterBlacklisted(String entityTypeKey) {
        return compiledAutoRegisterBlacklist.matches(entityTypeKey);
    }

    public static boolean isNoReviveEntity(String entityTypeKey) {
        return naturalDeath
                || compiledNoReviveWhitelist.matches(entityTypeKey)
                || compiledClearOnDeathWhitelist.matches(entityTypeKey);
    }

    public static boolean isClearOnDeathEntity(String entityTypeKey) {
        return compiledClearOnDeathWhitelist.matches(entityTypeKey);
    }

    public static boolean isPresenceProbeEntity(String entityTypeKey) {
        return compiledPresenceProbeWhitelist.matches(entityTypeKey);
    }

    public static boolean isClaimablePetWhitelisted(String entityTypeKey) {
        return compiledClaimablePetWhitelist.matches(entityTypeKey);
    }
}
