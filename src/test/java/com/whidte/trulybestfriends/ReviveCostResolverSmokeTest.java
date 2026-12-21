package com.whidte.trulybestfriends;

import java.util.List;

/** 裸 JVM 冒烟测试：验证 ReviveCostResolver 规则校验、优先级、免费复活与血量阶段加成。 */
public final class ReviveCostResolverSmokeTest {
    private ReviveCostResolverSmokeTest() {}

    public static void main(String[] args) {
        // 规则校验
        require(ReviveCostResolver.isValidRule("minecraft:wolf,minecraft:golden_apple"), "exact rule valid");
        require(ReviveCostResolver.isValidRule("some_mod:*,minecraft:emerald"), "wildcard rule valid");
        require(ReviveCostResolver.isValidRule("minecraft:cat,"), "free rule valid");
        require(ReviveCostResolver.isValidRule("minecraft:cat, "), "free rule with space valid");
        require(!ReviveCostResolver.isValidRule(null), "null rule invalid");
        require(!ReviveCostResolver.isValidRule("minecraft:wolf"), "missing comma invalid");
        require(!ReviveCostResolver.isValidRule(",minecraft:emerald"), "missing entity invalid");
        require(!ReviveCostResolver.isValidRule("minecraft:wolf,a:b,c:d"), "extra comma invalid");
        require(!ReviveCostResolver.isValidRule("minecraft:wolf,not_a_rl"), "item missing namespace invalid");
        require(!ReviveCostResolver.isValidRule("*:*,minecraft:emerald"), "bad wildcard namespace invalid");

        // 优先级：精确 ID > 命名空间通配 > 全局默认；同级先出现优先
        var rules = ReviveCostResolver.parseRules(List.of(
                "some_mod:*,some_mod:wildcard_first",
                "some_mod:*,some_mod:wildcard_second",
                "some_mod:boss,some_mod:exact_first",
                "some_mod:boss,some_mod:exact_second",
                "minecraft:cat,"));

        var exact = ReviveCostResolver.resolve("some_mod:boss", 20f, rules, "minecraft:totem_of_undying", 1, false, 20.0);
        require("some_mod:exact_first".equals(exact.itemId()) && exact.count() == 1, "exact wins over wildcard and first wins");

        var wild = ReviveCostResolver.resolve("some_mod:minion", 20f, rules, "minecraft:totem_of_undying", 1, false, 20.0);
        require("some_mod:wildcard_first".equals(wild.itemId()) && wild.count() == 1, "wildcard wins over global and first wins");

        var fallback = ReviveCostResolver.resolve("minecraft:horse", 20f, rules, "minecraft:totem_of_undying", 2, false, 20.0);
        require("minecraft:totem_of_undying".equals(fallback.itemId()) && fallback.count() == 2, "global fallback works");

        // 免费规则不叠加血量阶段
        var freeExact = ReviveCostResolver.resolve("minecraft:cat", 200f, rules, "minecraft:totem_of_undying", 3, true, 20.0);
        require(freeExact.isFree(), "empty material is free and ignores health scaling");

        var freeGlobal = ReviveCostResolver.resolve("minecraft:horse", 200f, ReviveCostResolver.ParsedRules.EMPTY, "", 3, true, 20.0);
        require(freeGlobal.isFree(), "blank global item is free and ignores health scaling");

        // 血量阶梯边界：base=1, step=20
        requireCount(1, 1f, 1, 20.0, "hp=1 -> 1");
        requireCount(1, 20f, 1, 20.0, "hp=20 -> 1");
        requireCount(2, 20.1f, 1, 20.0, "hp=20.1 -> 2");
        requireCount(2, 40f, 1, 20.0, "hp=40 -> 2");
        requireCount(3, 41f, 1, 20.0, "hp=41 -> 3");

        // 血量阶梯：base=2, step=20
        requireCount(2, 20f, 2, 20.0, "base=2 hp=20 -> 2");
        requireCount(3, 21f, 2, 20.0, "base=2 hp=21 -> 3");

        // 超过 64 不截断
        requireCount(100, 2000f, 1, 20.0, "hp=2000 step=20 base=1 -> 100");

        System.out.println("ReviveCostResolverSmokeTest: passed");
    }

    private static void requireCount(int expected, float maxHp, int base, double step, String label) {
        var cost = ReviveCostResolver.resolve(
                "minecraft:wolf", maxHp, ReviveCostResolver.ParsedRules.EMPTY, "minecraft:totem_of_undying", base, true, step);
        require(cost.count() == expected, label + " (got " + cost.count() + ")");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("ReviveCostResolverSmokeTest failed: " + message);
    }
}
