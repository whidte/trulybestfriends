package com.whidte.trulybestfriends;

import net.minecraft.resources.ResourceLocation;

import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 宠物复活材料与血量阶段数量计算的纯逻辑解析器（无注册表依赖，可在裸 JVM 冒烟测试中调用）。
 *
 * <p>规则格式：{@code "生物实体ID,材料"}，支持精确实体 ID 与 {@code namespace:*} 命名空间通配；
 * 逗号后留空表示无需材料复活且不叠加血量阶段加成。</p>
 */
public final class ReviveCostResolver {
    private ReviveCostResolver() {}

    public record ReviveCost(@Nullable String itemId, int count) {
        public static final ReviveCost FREE = new ReviveCost(null, 0);

        public boolean isFree() {
            return itemId == null || itemId.isEmpty() || count <= 0;
        }
    }

    public record ParsedRules(Map<String, String> exactRules, Map<String, String> wildcardRules) {
        public static final ParsedRules EMPTY = new ParsedRules(Map.of(), Map.of());
    }

    public static boolean isValidRule(@Nullable String raw) {
        return splitValidRule(raw) != null;
    }

    @Nullable
    private static String[] splitValidRule(@Nullable String raw) {
        if (raw == null) return null;
        int comma = raw.indexOf(',');
        if (comma <= 0 || raw.indexOf(',', comma + 1) >= 0) return null;
        String entityPart = raw.substring(0, comma).trim();
        String itemPart = raw.substring(comma + 1).trim();
        if (!isValidEntityPattern(entityPart)) return null;
        return itemPart.isEmpty() || (itemPart.contains(":") && ResourceLocation.tryParse(itemPart) != null)
                ? new String[]{entityPart, itemPart} : null;
    }

    public static ParsedRules parseRules(@Nullable Collection<? extends String> entries) {
        if (entries == null || entries.isEmpty()) return ParsedRules.EMPTY;
        Map<String, String> exact = new LinkedHashMap<>();
        Map<String, String> wildcard = new LinkedHashMap<>();
        for (String raw : entries) {
            String[] parts = splitValidRule(raw);
            if (parts == null) continue;
            if (parts[0].endsWith(EntityTypeListMatcher.WILDCARD_SUFFIX)) {
                String ns = parts[0].substring(0, parts[0].length() - EntityTypeListMatcher.WILDCARD_SUFFIX.length());
                wildcard.putIfAbsent(ns, parts[1]);
            } else {
                exact.putIfAbsent(parts[0], parts[1]);
            }
        }
        return new ParsedRules(exact, wildcard);
    }

    public static ReviveCost resolve(
            @Nullable String entityTypeKey,
            float maxHealth,
            @Nullable ParsedRules rules,
            @Nullable String globalReviveItem,
            int baseCount,
            boolean scaleByHealth,
            double healthStep) {
        String itemId = resolveItemId(entityTypeKey, rules, globalReviveItem);
        if (itemId == null || itemId.isBlank()) return ReviveCost.FREE;

        int base = Math.max(1, baseCount);
        if (!scaleByHealth || healthStep <= 0.0 || !Double.isFinite(healthStep) || maxHealth <= 0.0f) {
            return new ReviveCost(itemId.trim(), base);
        }
        int extra = Math.max(0, (int) Math.ceil(maxHealth / healthStep) - 1);
        int total = (int) Math.min(Integer.MAX_VALUE, (long) base + extra);
        return new ReviveCost(itemId.trim(), total);
    }

    @Nullable
    private static String resolveItemId(
            @Nullable String entityTypeKey, @Nullable ParsedRules rules, @Nullable String globalReviveItem) {
        if (rules != null && entityTypeKey != null && !entityTypeKey.isEmpty()) {
            String exact = rules.exactRules().get(entityTypeKey);
            if (exact != null) return exact;
            String ns = EntityTypeListMatcher.namespaceOf(entityTypeKey);
            String wild = ns != null ? rules.wildcardRules().get(ns) : null;
            if (wild != null) return wild;
        }
        return globalReviveItem;
    }

    private static boolean isValidEntityPattern(String pattern) {
        if (pattern.endsWith(EntityTypeListMatcher.WILDCARD_SUFFIX)) {
            String ns = pattern.substring(0, pattern.length() - EntityTypeListMatcher.WILDCARD_SUFFIX.length());
            return !ns.isEmpty() && ResourceLocation.tryParse(ns + ":x") != null;
        }
        return pattern.contains(":") && ResourceLocation.tryParse(pattern) != null;
    }
}
