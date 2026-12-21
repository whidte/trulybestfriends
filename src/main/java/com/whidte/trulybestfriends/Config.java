package com.whidte.trulybestfriends;

import com.whidte.trulybestfriends.network.PetIOUtil;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid = trulybestfriends.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class Config {
        private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
        private static final Predicate<Object> ENTITY_LIST_VALIDATOR =
                        s -> s instanceof String str && str.contains(":");

        private static ForgeConfigSpec.ConfigValue<List<? extends String>> defineEntityList(
                        String key, List<String> defaults, String... comment) {
                return BUILDER.comment(comment).defineListAllowEmpty(key, defaults, ENTITY_LIST_VALIDATOR);
        }

        public static final ForgeConfigSpec.BooleanValue PERFORMANCE_MODE = BUILDER
                        .comment("若为 true，则禁用来自驯服事件、实体加入、附近扫描和全量扫描的宠物自动注册。",
                                        "宠物必须通过 /tbf load 或手动注册物品来注册。")
                        .define("performanceMode", false);

        public static final ForgeConfigSpec.IntValue PERFORMANCE_MODE_SYNC_INTERVAL_TICKS = BUILDER
                        .comment("性能模式下，按已追踪的 UUID 更新已加载宠物的间隔（单位：tick）。")
                        .defineInRange("performanceModeSyncIntervalTicks", 5, 1, 1200);

        public static final ForgeConfigSpec.IntValue BOSS_FIGHT_PET_LIMIT = BUILDER
                        .comment("防围殴：当玩家能看到 Boss 血条时，每 20 tick 随机收回",
                                        "该玩家在 LOCAL_SYNC_CHUNK_RADIUS 区块内的有主宠物，直到剩余数量降到该值。",
                                        "玩家当前队伍中的宠物、正被骑乘的宠物以及未被追踪的宠物不在此列。",
                                        "-1 表示完全禁用该检查。高于 (maxPets - 当前队伍规模) 的值会被钳制",
                                        "到该上限（0-512，默认 -1）。")
                        .defineInRange("bossFightPetLimit", -1, -1, 512);

        public static final ForgeConfigSpec.ConfigValue<List<? extends String>> OWNER_NBT_FIELDS = BUILDER
                        .comment("用于在未实现 OwnableEntity 的生物实体上查找主人 UUID 的 NBT 路径。",
                                        "使用点号遍历嵌套复合标签，例如 ForgeData.Owner。路径按顺序依次检查。",
                                        "最后一个字段可以包含 UUID 标签或 UUID 字符串。路径段区分大小写。")
                        .defineListAllowEmpty("ownerNbtFields", java.util.Arrays.asList(
                                        "Owner",
                                        "OwnerUUID",
                                        "ForgeCaps.mob_controller:mob_control.ControllerUUID"),
                                        s -> s instanceof String path && OwnerNbtResolver.isValidPath(path));

        public static final ForgeConfigSpec.IntValue SYNC_INTERVAL_TICKS = BUILDER
                        .comment("对所有已加载的有主实体进行全量兜底扫描并缓存其最新宠物数据的间隔（单位：tick）。",
                                        "设为 0 则禁用全量扫描。")
                        .defineInRange("syncIntervalTicks", 103, 0, 1200);

        public static final ForgeConfigSpec.IntValue LOCAL_SYNC_INTERVAL_TICKS = BUILDER
                        .comment("对已完成 Truly Best Friends 进度的玩家周围附近实体进行扫描的间隔（单位：tick）")
                        .defineInRange("localSyncIntervalTicks", 5, 1, 100);

        public static final ForgeConfigSpec.IntValue SAVE_PET_DATA_COOLDOWN_TICKS = BUILDER
                        .comment("将缓存的宠物数据落盘到磁盘的间隔（单位：tick）。玩家退出登录和服务器停止时总是立即落盘。")
                        .defineInRange("savePetDataCooldownTicks", 100, 1, 1200);

        public static final ForgeConfigSpec.DoubleValue RECALL_RANGE = BUILDER
                        .comment("把宠物收回存储的最大距离（方块）。设为 -1 表示距离不限")
                        .defineInRange("recallRange", 16.0, -1.0, 64.0);

        public static final ForgeConfigSpec.IntValue RECALL_COOLDOWN_MS = BUILDER
                        .comment("收回/召唤操作之间的冷却，单位为毫秒（最小 250 毫秒 = 5 tick，以确保实体清理完成）")
                        .defineInRange("recallCooldownMs", 3000, 250, 30000);

        public static final ForgeConfigSpec.IntValue MAX_PETS = BUILDER
                        .comment("玩家一次可追踪的宠物数量上限（1-512，默认 64）")
                        .defineInRange("maxPets", 64, 1, 512);

        public static final ForgeConfigSpec.BooleanValue ENHANCED_PET_AI = BUILDER
                        .comment("加强 AI（默认关闭）：每 20 tick 将玩家 16 格内非坐下且未被玩家骑乘控向的宠物仇恨目标",
                                        "切换为 16 格内最近 5 秒对主人玩家造成伤害的目标；若不存在，则切换为当前仇恨对象",
                                        "为主人玩家的目标（多个时优先选择距主人最近的目标）；若都不存在则保留原仇恨。")
                        .define("enhancedPetAi", false);

        public static final ForgeConfigSpec.BooleanValue DELETE_STORED_PETS_DIRECTLY = BUILDER
                        .comment("若为 true，从追踪中删除已收回或已死亡的宠物会永久移除其存储数据，",
                                        "而不把实体释放到世界中。默认 false 保留现有的释放行为。")
                        .define("deleteStoredPetsDirectly", false);

        public static final ForgeConfigSpec.BooleanValue NATURAL_DEATH = BUILDER
                        .comment("自然死亡（默认关闭）：开启后所有宠物都等同命中 noReviveWhitelist，死亡时不拦截、",
                                        "保留原版掉落且无法通过本模组复活（clearOnDeathWhitelist 仍照旧清除数据；",
                                        "ModularGolems 回收升级的离线空间回收不受影响）。适合复活功能异常时临时开启。")
                        .define("naturalDeath", false);

        public static final ForgeConfigSpec.IntValue AREA_RECALL_DEFAULT_RANGE = BUILDER
                        .comment("按住 Shift 进行区域收回时的默认范围（方块）。可用滚轮调节（1-16）。")
                        .defineInRange("areaRecallDefaultRange", 8, 1, 16);

        public static final ForgeConfigSpec.IntValue MAX_PENDING_SUMMONS = BUILDER
                        .comment("每名玩家针对未加载区块中宠物的同时待处理召唤数量上限。",
                                        "同时也定义八个编队队伍中每队编号成员槽位的数量。",
                                        "队伍槽位编号从 1 到该值（1-8，默认 6）。实际待处理上限 = 该值 + 2 缓冲。")
                        .defineInRange("maxPendingSummons", 6, 1, 8);

        public static final ForgeConfigSpec.IntValue SUMMON_BOTTLE_RIGHT_OFFSET = BUILDER
                        .comment("召唤键瓶子动画与屏幕右边缘之间的间距（GUI 像素）。")
                        .defineInRange("summonBottleRightOffset", 8, 0, 4096);

        public static final ForgeConfigSpec.IntValue SUMMON_BOTTLE_VERTICAL_OFFSET = BUILDER
                        .comment("召唤键瓶子动画相对屏幕中心的垂直偏移（GUI 像素）。")
                        .defineInRange("summonBottleVerticalOffset", 0, -4096, 4096);

        public static final ForgeConfigSpec.ConfigValue<String> REVIVE_ITEM = BUILDER
                        .comment("复活死亡宠物所需的物品 ID（例如 \"minecraft:totem_of_undying\"）。",
                                        "将其设为空字符串（reviveItem = \"\"）表示不需要物品。",
                                        "为空时，物品提示会被隐藏，冷却结束后即可立即复活。")
                        .define("reviveItem", "minecraft:totem_of_undying");

        public static final ForgeConfigSpec.ConfigValue<String> MANUAL_REGISTER_ITEM = BUILDER
                        .comment("用于通过右键点击实体来手动注册宠物的物品。",
                                        "该注册使用与 /tbf load 相同的检查和行为。")
                        .define("manualRegisterItem", "minecraft:feather",
                                        value -> value instanceof String
                                                        && ResourceLocation.tryParse((String) value) != null);

        public static final ForgeConfigSpec.BooleanValue CONSUME_MANUAL_REGISTER_ITEM = BUILDER
                        .comment("若为 true，手动注册宠物成功时会消耗配置数量的物品。",
                                        "注册失败或玩家处于创造模式时不消耗物品。")
                        .define("consumeManualRegisterItem", false);

        public static final ForgeConfigSpec.IntValue MANUAL_REGISTER_ITEM_CONSUME_COUNT = BUILDER
                        .comment("成功注册后消耗的持有手动注册物品数量。")
                        .defineInRange("manualRegisterItemConsumeCount", 1, 1, 64);

        public static final ForgeConfigSpec.IntValue REVIVE_ITEM_COUNT = BUILDER
                        .comment("复活死亡宠物所需的复活物品数量。",
                                        "当 reviveItem 为空时忽略。")
                        .defineInRange("reviveItemCount", 1, 1, 64);

        public static final ForgeConfigSpec.IntValue REVIVE_COOLDOWN_SECONDS = BUILDER
                        .comment("复活宠物后、再次复活可用之前的冷却（单位：秒）。")
                        .defineInRange("reviveCooldownSeconds", 120, 0, 86400);

        public static final ForgeConfigSpec.BooleanValue SCALE_REVIVE_ITEM_BY_HEALTH = BUILDER
                        .comment("是否根据宠物最大生命值增加复活材料数量（默认关闭）。",
                                        "公式：reviveItemCount + max(0, ceil(maxHealth / reviveItemHealthStep) - 1)。",
                                        "免费复活（材料为空）时不叠加血量阶段。")
                        .define("scaleReviveItemByHealth", false);

        public static final ForgeConfigSpec.DoubleValue REVIVE_ITEM_HEALTH_STEP = BUILDER
                        .comment("按血量增加复活材料数量时，每多少最大生命值为一个阶段（例如 20 表示 1~20 血基础数量，21~40 血 +1）。")
                        .defineInRange("reviveItemHealthStep", 20.0, 1.0, 100000.0);

        public static final ForgeConfigSpec.IntValue HEAL_HUNGER_COST = BUILDER
                        .comment("开始或延长宠物治疗时消耗的饱食度点数。创造模式玩家无需消耗。")
                        .defineInRange("healHungerCost", 3, 0, 20);

        public static final ForgeConfigSpec.IntValue ADVANCED_HEAL_HUNGER_COST = BUILDER
                        .comment("Shift-点击高级宠物治疗消耗的饱食度点数。创造模式玩家无需消耗。")
                        .defineInRange("advancedHealHungerCost", 9, 0, 20);

        public static final ForgeConfigSpec.IntValue HEAL_PULSE_INTERVAL_TICKS = BUILDER
                        .comment("宠物治疗脉冲之间的间隔（单位：tick）。")
                        .defineInRange("healPulseIntervalTicks", 50, 1, 1200);

        public static final ForgeConfigSpec.IntValue ADVANCED_HEAL_PULSE_INTERVAL_TICKS = BUILDER
                        .comment("高级宠物治疗脉冲之间的间隔（单位：tick）。")
                        .defineInRange("advancedHealPulseIntervalTicks", 25, 1, 1200);

        public static final ForgeConfigSpec.IntValue HEAL_DURATION_PER_CLICK_TICKS = BUILDER
                        .comment("一次点击增加的治疗时长。")
                        .defineInRange("healDurationPerClickTicks", 300, 1, 72000);

        public static final ForgeConfigSpec.IntValue HEAL_MAX_DURATION_TICKS = BUILDER
                        .comment("最大剩余治疗时长。会使结果超过该值的一次点击将被拒绝。")
                        .defineInRange("healMaxDurationTicks", 1200, 1, 72000);

        public static final ForgeConfigSpec.DoubleValue HEAL_FLAT_AMOUNT = BUILDER
                        .comment("每次脉冲恢复的固定生命值。")
                        .defineInRange("healFlatAmount", 1.0, 0.0, 1000000.0);

        public static final ForgeConfigSpec.DoubleValue HEAL_MAX_HEALTH_FRACTION = BUILDER
                        .comment("每次脉冲恢复的宠物当前最大生命值的比例（0.01 = 1%）。")
                        .defineInRange("healMaxHealthFraction", 0.01, 0.0, 1.0);

        public static final ForgeConfigSpec.BooleanValue ENABLE_LOGIN_LOAD_DIAGNOSTICS = BUILDER
                        .comment("若为 true，则在登录时校验宠物 .nbt 文件并在聊天中报告实体 NBT 序列化失败。仅用于调试。")
                        .define("enableLoginLoadDiagnostics", false);

        public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ENTITY_REVIVE_ITEMS = BUILDER
                        .comment("为特定生物实体指定专属复活材料，格式：\"生物实体ID,材料\"。",
                                        "支持精确实体 ID 与命名空间通配（如 \"some_mod:*\"），精确实体 ID 优先于通配。",
                                        "逗号后留空表示该生物无需材料即可复活（且不叠加血量阶段）。",
                                        "示例（取消注释后放入下方列表启用）：",
                                        "  \"minecraft:wolf,minecraft:golden_apple\"",
                                        "  \"some_mod:*,minecraft:emerald\"",
                                        "  \"minecraft:cat,\"")
                        .defineListAllowEmpty("entityReviveItems", java.util.Arrays.asList(
                                        // "minecraft:wolf,minecraft:golden_apple",
                                        // "some_mod:*,minecraft:emerald",
                                        // "minecraft:cat,"
                                        ),
                                        s -> s instanceof String str && ReviveCostResolver.isValidRule(str));

        public static final ForgeConfigSpec.ConfigValue<List<? extends String>> AUTO_REGISTER_BLACKLIST = defineEntityList(
                        "autoRegisterBlacklist", List.of(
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
                                        "touhou_little_maid:chair"),
                        "即使属于 OwnableEntity 也不应被自动注册为宠物的实体类型。",
                        "格式：实体 id，例如 \"minecraft:wolf\"，或命名空间通配符，例如 \"some_mod:*\"。",
                        "这只会阻止未来的自动注册，不会移除已追踪的宠物。");

        public static final ForgeConfigSpec.ConfigValue<List<? extends String>> NO_REVIVE_WHITELIST = defineEntityList(
                        "noReviveWhitelist", List.of("modulargolems:*"),
                        "会保留死亡掉落且无法通过本模组复活的实体类型。",
                        "格式：实体 id，例如 \"minecraft:villager\"，或命名空间通配符，例如 \"some_mod:*\"。",
                        "这些类型的宠物仍会被追踪，但死亡时会正常掉落战利品，且它们的复活按钮会被禁用。");

        public static final ForgeConfigSpec.ConfigValue<List<? extends String>> CLEAR_ON_DEATH_WHITELIST = defineEntityList(
                        "clearOnDeathWhitelist", List.of(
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
                                        "goety:wavewhisperer"),
                        "死亡时表现得像 noReviveWhitelist 实体，并且额外",
                        "将其存储的 NBT 数据和内存缓存完全清除的实体类型。",
                        "用于一次性或仅可召唤的实体，这些实体在死亡后不应留下任何痕迹。",
                        "格式：实体 id，例如 \"minecraft:horse\"，或命名空间通配符，例如 \"some_mod:*\"。");

        public static final ForgeConfigSpec.ConfigValue<List<? extends String>> PRESENCE_PROBE_WHITELIST = defineEntityList(
                        "presenceProbeWhitelist", List.of(),
                        "需要做「存在性精确探测」的实体类型。",
                        "玩家每次打开宠物标签页时，这些类型的宠物（未收回、未死亡、不在肩上）会被逐个查实",
                        "到底在不在世界上：确认已不在世界上的，会从宠物列表、磁盘 NBT 文件与内存缓存中一并删除。",
                        "格式：实体 id，例如 \"minecraft:wolf\"，或命名空间通配符，例如 \"some_mod:*\"。",
                        "留空（默认）表示完全关闭该探测。");

        public static final ForgeConfigSpec.ConfigValue<List<? extends String>> CLAIMABLE_PET_WHITELIST = defineEntityList(
                        "claimablePetWhitelist", List.of("minecraft:camel", "minecraft:allay"),
                        "可以在没有主人的情况下被认领的生物类型。",
                        "名单内的生物当前归属为空时，玩家用配置的手动注册物品右击它、或直接骑上它，",
                        "就会把它登记到自己名下；已经有主人的生物不会被抢走。",
                        "认领只写本模组自己的快照数据，不改写生物自身的 NBT。",
                        "performanceMode 下取消「骑乘认领」，右击认领仍然可用。",
                        "格式：实体 id，例如 \"minecraft:allay\"，或命名空间通配符，例如 \"some_mod:*\"。",
                        "留空表示关闭该行为。");

        static final ForgeConfigSpec SPEC = BUILDER.build();

        public static volatile java.util.List<String> ownerNbtFields = List.of("Owner", "OwnerUUID");
        static volatile java.util.List<String[]> ownerNbtPaths = OwnerNbtResolver.parsePaths(ownerNbtFields);
        public static volatile boolean performanceMode;
        public static volatile int performanceModeSyncIntervalTicks;
        public static volatile int bossFightPetLimit;
        public static volatile int syncIntervalTicks;
        public static volatile int localSyncIntervalTicks;
        public static volatile int savePetDataCooldownTicks;
        public static volatile double recallRange;
        public static volatile int recallCooldownMs;
        public static volatile int maxPets;
        public static volatile boolean enhancedPetAi;
        public static volatile boolean deleteStoredPetsDirectly;
        public static volatile boolean naturalDeath;
        public static volatile int areaRecallDefaultRange;
        public static volatile int maxPendingSummons;
        public static volatile int summonBottleRightOffset;
        public static volatile int summonBottleVerticalOffset;
        public static volatile String reviveItem;
        public static volatile String manualRegisterItem;
        public static volatile boolean consumeManualRegisterItem;
        public static volatile int manualRegisterItemConsumeCount;
        public static volatile int reviveItemCount;
        public static volatile int reviveCooldownSeconds;
        public static volatile boolean scaleReviveItemByHealth;
        public static volatile double reviveItemHealthStep;
        public static volatile int healHungerCost;
        public static volatile int advancedHealHungerCost;
        public static volatile int healPulseIntervalTicks;
        public static volatile int advancedHealPulseIntervalTicks;
        public static volatile int healDurationPerClickTicks;
        public static volatile int healMaxDurationTicks;
        public static volatile double healFlatAmount;
        public static volatile double healMaxHealthFraction;
        public static volatile boolean enableLoginLoadDiagnostics;
        public static volatile java.util.List<String> entityReviveItems = List.of();
        static volatile ReviveCostResolver.ParsedRules entityReviveItemRules = ReviveCostResolver.ParsedRules.EMPTY;
        public static volatile java.util.Set<String> autoRegisterBlacklist = java.util.Set.of();
        private static volatile EntityTypeListMatcher.CompiledList compiledAutoRegisterBlacklist = EntityTypeListMatcher.CompiledList.EMPTY;
        /** 保留死亡掉落且无法复活的实体类型 id。 */
        public static volatile java.util.Set<String> noReviveWhitelist = java.util.Set.of();
        private static volatile EntityTypeListMatcher.CompiledList compiledNoReviveWhitelist = EntityTypeListMatcher.CompiledList.EMPTY;
        /** 死亡时额外清除 NBT 数据和内存缓存的实体类型 id。同时按不可复活处理。 */
        public static volatile java.util.Set<String> clearOnDeathWhitelist = java.util.Set.of();
        private static volatile EntityTypeListMatcher.CompiledList compiledClearOnDeathWhitelist = EntityTypeListMatcher.CompiledList.EMPTY;
        /** 需要在打开标签页时做存在性精确探测的实体类型 id；确证不在世界上的会被清理。 */
        public static volatile java.util.Set<String> presenceProbeWhitelist = java.util.Set.of();
        private static volatile EntityTypeListMatcher.CompiledList compiledPresenceProbeWhitelist = EntityTypeListMatcher.CompiledList.EMPTY;
        /** 无主时可被认领（右击 / 骑乘）的生物类型 id。 */
        public static volatile java.util.Set<String> claimablePetWhitelist = java.util.Set.of();
        private static volatile EntityTypeListMatcher.CompiledList compiledClaimablePetWhitelist = EntityTypeListMatcher.CompiledList.EMPTY;

        /** 解析目标宠物当前生效的复活材料与数量（考虑 entityReviveItems 与血量阶段）。 */
        public static ReviveCostResolver.ReviveCost resolveReviveCost(@Nullable CompoundTag nbt) {
                String entityType = nbt != null ? nbt.getString("EntityType") : null;
                float maxHealth = PetIOUtil.maxHealthFrom(nbt);
                return ReviveCostResolver.resolve(entityType, maxHealth, entityReviveItemRules,
                                reviveItem, reviveItemCount, scaleReviveItemByHealth, reviveItemHealthStep);
        }

        public enum EntityTypeList {
                AUTO_REGISTER_BLACKLIST(Config.AUTO_REGISTER_BLACKLIST, "autoRegisterBlacklist", "auto_register_blacklist",
                                (values, compiled) -> { autoRegisterBlacklist = values; compiledAutoRegisterBlacklist = compiled; }),
                NO_REVIVE_WHITELIST(Config.NO_REVIVE_WHITELIST, "noReviveWhitelist", "no_revive_whitelist",
                                (values, compiled) -> { noReviveWhitelist = values; compiledNoReviveWhitelist = compiled; }),
                CLEAR_ON_DEATH_WHITELIST(Config.CLEAR_ON_DEATH_WHITELIST, "clearOnDeathWhitelist", "clear_on_death_whitelist",
                                (values, compiled) -> { clearOnDeathWhitelist = values; compiledClearOnDeathWhitelist = compiled; }),
                CLAIMABLE_PET_WHITELIST(Config.CLAIMABLE_PET_WHITELIST, "claimablePetWhitelist", "claimable_pet_whitelist",
                                (values, compiled) -> { claimablePetWhitelist = values; compiledClaimablePetWhitelist = compiled; });

                final ForgeConfigSpec.ConfigValue<List<? extends String>> configValue;
                final String commandLiteral;
                final String translationSuffix;
                private final BiConsumer<Set<String>, EntityTypeListMatcher.CompiledList> applier;

                EntityTypeList(ForgeConfigSpec.ConfigValue<List<? extends String>> configValue,
                                String commandLiteral, String translationSuffix,
                                BiConsumer<Set<String>, EntityTypeListMatcher.CompiledList> applier) {
                        this.configValue = configValue;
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

                void reload() {
                        apply(List.copyOf(configValue.get()));
                }
        }

        /** 将实体类型加入所选的运行时列表并持久化公共配置。 */
        public static synchronized boolean addEntityType(EntityTypeList list, String entityTypeId) {
                List<String> updated = new ArrayList<>(list.configValue.get());
                if (updated.contains(entityTypeId))
                        return false;
                updated.add(entityTypeId);
                list.configValue.set(updated);
                list.configValue.save();
                list.apply(updated);
                return true;
        }

        @SubscribeEvent
        static synchronized void onLoad(final ModConfigEvent event) {
                List<String> loadedOwnerFields = List.copyOf(OWNER_NBT_FIELDS.get());
                ownerNbtFields = loadedOwnerFields;
                ownerNbtPaths = OwnerNbtResolver.parsePaths(loadedOwnerFields);

                performanceMode = PERFORMANCE_MODE.get();
                performanceModeSyncIntervalTicks = PERFORMANCE_MODE_SYNC_INTERVAL_TICKS.get();
                bossFightPetLimit = BOSS_FIGHT_PET_LIMIT.get();
                syncIntervalTicks = SYNC_INTERVAL_TICKS.get();
                localSyncIntervalTicks = LOCAL_SYNC_INTERVAL_TICKS.get();
                savePetDataCooldownTicks = SAVE_PET_DATA_COOLDOWN_TICKS.get();
                recallRange = RECALL_RANGE.get();
                recallCooldownMs = RECALL_COOLDOWN_MS.get();
                maxPets = MAX_PETS.get();
                enhancedPetAi = ENHANCED_PET_AI.get();
                deleteStoredPetsDirectly = DELETE_STORED_PETS_DIRECTLY.get();
                naturalDeath = NATURAL_DEATH.get();
                areaRecallDefaultRange = AREA_RECALL_DEFAULT_RANGE.get();
                maxPendingSummons = MAX_PENDING_SUMMONS.get();
                summonBottleRightOffset = SUMMON_BOTTLE_RIGHT_OFFSET.get();
                summonBottleVerticalOffset = SUMMON_BOTTLE_VERTICAL_OFFSET.get();
                reviveItem = REVIVE_ITEM.get();
                manualRegisterItem = MANUAL_REGISTER_ITEM.get();
                consumeManualRegisterItem = CONSUME_MANUAL_REGISTER_ITEM.get();
                manualRegisterItemConsumeCount = MANUAL_REGISTER_ITEM_CONSUME_COUNT.get();
                reviveItemCount = REVIVE_ITEM_COUNT.get();
                reviveCooldownSeconds = REVIVE_COOLDOWN_SECONDS.get();
                scaleReviveItemByHealth = SCALE_REVIVE_ITEM_BY_HEALTH.get();
                reviveItemHealthStep = REVIVE_ITEM_HEALTH_STEP.get();
                healHungerCost = HEAL_HUNGER_COST.get();
                advancedHealHungerCost = ADVANCED_HEAL_HUNGER_COST.get();
                healPulseIntervalTicks = HEAL_PULSE_INTERVAL_TICKS.get();
                advancedHealPulseIntervalTicks = ADVANCED_HEAL_PULSE_INTERVAL_TICKS.get();
                healDurationPerClickTicks = HEAL_DURATION_PER_CLICK_TICKS.get();
                healMaxDurationTicks = HEAL_MAX_DURATION_TICKS.get();
                healFlatAmount = HEAL_FLAT_AMOUNT.get();
                healMaxHealthFraction = HEAL_MAX_HEALTH_FRACTION.get();
                enableLoginLoadDiagnostics = ENABLE_LOGIN_LOAD_DIAGNOSTICS.get();

                List<String> loadedReviveItems = List.copyOf(ENTITY_REVIVE_ITEMS.get());
                entityReviveItems = loadedReviveItems;
                entityReviveItemRules = ReviveCostResolver.parseRules(loadedReviveItems);

                for (EntityTypeList list : EntityTypeList.values()) list.reload();
                presenceProbeWhitelist = Set.copyOf(PRESENCE_PROBE_WHITELIST.get());
                compiledPresenceProbeWhitelist = EntityTypeListMatcher.CompiledList.compile(presenceProbeWhitelist);

        }

        /**
         * 获取维度在当前所选语言下的显示名称。
         * 当不存在语言条目时，兜底使用原始维度 id。
         */
        @OnlyIn(Dist.CLIENT)
        public static String getDimensionDisplayName(String dimKey) {
                String translationKey = getDimensionTranslationKey(dimKey);
                if (translationKey != null && I18n.exists(translationKey)) {
                        return I18n.get(translationKey);
                }
                return formatDimensionId(dimKey);
        }

        private static String formatDimensionId(String dimKey) {
                if (dimKey == null || dimKey.isEmpty())
                        return null;

                String normalizedDimKey = dimKey.toLowerCase(Locale.ROOT);
                ResourceLocation id = ResourceLocation.tryParse(normalizedDimKey);
                String path = id != null ? id.getPath() : normalizedDimKey;
                String[] words = path.replace('/', '_').split("_");
                StringBuilder result = new StringBuilder();
                for (String word : words) {
                        if (word.isEmpty())
                                continue;
                        if (!result.isEmpty())
                                result.append(' ');
                        result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
                }
                return result.isEmpty() ? dimKey : result.toString();
        }

        static String getDimensionTranslationKey(String dimKey) {
                if (dimKey == null || dimKey.isEmpty())
                        return null;
                ResourceLocation id = ResourceLocation.tryParse(dimKey.toLowerCase(Locale.ROOT));
                return id != null ? "dimension." + id.getNamespace() + "." + id.getPath().replace('/', '.') : null;
        }

        /**
         * 检查某个实体类型 id 是否在自动注册黑名单中。
         *
         * <p>
         * 名单条目支持命名空间通配符，例如 {@code some_mod:*}。
         * </p>
         */
        public static boolean isAutoRegisterBlacklisted(String entityTypeKey) {
                return compiledAutoRegisterBlacklist.matches(entityTypeKey);
        }

        /**
         * 检查某个实体类型 id 是否在不可复活白名单中。
         * 此类实体保留死亡掉落且无法通过本模组复活。
         * clearOnDeathWhitelist 中的实体也按不可复活处理。
         *
         * <p>
         * 两个名单的条目都支持命名空间通配符，例如 {@code some_mod:*}。
         * </p>
         */
        public static boolean isNoReviveEntity(String entityTypeKey) {
                return naturalDeath
                                || compiledNoReviveWhitelist.matches(entityTypeKey)
                                || compiledClearOnDeathWhitelist.matches(entityTypeKey);
        }

        /**
         * 检查某个实体类型 id 是否在死亡清除白名单中。
         * 此类实体表现得像不可复活实体，并且死亡时会清除其 NBT 数据和缓存。
         *
         * <p>
         * 名单条目支持命名空间通配符，例如 {@code some_mod:*}。
         * </p>
         */
        public static boolean isClearOnDeathEntity(String entityTypeKey) {
                return compiledClearOnDeathWhitelist.matches(entityTypeKey);
        }

        /**
         * 检查某个实体类型 id 是否需要在打开标签页时做存在性精确探测。
         * 命中者若被确证不在世界上，会被从列表、磁盘与内存缓存中删除。
         *
         * <p>
         * 名单条目支持命名空间通配符，例如 {@code some_mod:*}。
         * </p>
         */
        public static boolean isPresenceProbeEntity(String entityTypeKey) {
                return compiledPresenceProbeWhitelist.matches(entityTypeKey);
        }

        /**
         * 检查某个实体类型 id 是否可以在无主时被认领（手动注册物品右击 / 骑乘）。
         *
         * <p>
         * 名单条目支持命名空间通配符，例如 {@code some_mod:*}。
         * </p>
         */
        public static boolean isClaimablePetWhitelisted(String entityTypeKey) {
                return compiledClaimablePetWhitelist.matches(entityTypeKey);
        }
}
