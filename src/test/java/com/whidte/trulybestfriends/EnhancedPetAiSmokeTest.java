package com.whidte.trulybestfriends;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 裸 JVM 冒烟测试：验证 EnhancedPetAi 5 秒伤主窗口清理与两级目标优先级选择逻辑。 */
public final class EnhancedPetAiSmokeTest {
    private EnhancedPetAiSmokeTest() {}

    public static void main(String[] args) {
        // 5 秒伤主记录与过期清理
        UUID owner = UUID.randomUUID();
        UUID oldAttacker = UUID.randomUUID();
        UUID freshAttacker = UUID.randomUUID();
        Map<UUID, Map<UUID, Long>> store = new HashMap<>();
        EnhancedPetAi.recordHurt(store, owner, oldAttacker, 1_000L);
        EnhancedPetAi.recordHurt(store, owner, freshAttacker, 2_000L);
        EnhancedPetAi.pruneExpired(store.get(owner), 6_001L);
        require(!store.get(owner).containsKey(oldAttacker), "attacker older than 5000ms pruned");
        require(store.get(owner).containsKey(freshAttacker), "attacker within 5000ms retained");

        // 优先级 1：5 秒内伤主 > 仇恨为主人（即使后者更近）
        String picked = EnhancedPetAi.selectTarget(List.of(
                new EnhancedPetAi.TargetCandidate<>("targeting_close", false, true, 4.0),
                new EnhancedPetAi.TargetCandidate<>("hurt_far", true, false, 100.0),
                new EnhancedPetAi.TargetCandidate<>("hurt_near", true, false, 25.0)));
        require("hurt_near".equals(picked), "nearest recent attacker wins over closer targeting mob");

        // 优先级 2：无伤主目标时选择距主人最近的仇恨为主人目标
        String fallback = EnhancedPetAi.selectTarget(List.of(
                new EnhancedPetAi.TargetCandidate<>("target_far", false, true, 81.0),
                new EnhancedPetAi.TargetCandidate<>("target_near", false, true, 9.0)));
        require("target_near".equals(fallback), "nearest targeting mob wins when no recent attacker");

        // 无候选目标返回 null（保留宠物原有仇恨）
        require(EnhancedPetAi.selectTarget(List.of()) == null, "empty candidates return null");
        require(EnhancedPetAi.selectTarget(List.of(
                new EnhancedPetAi.TargetCandidate<>("neutral", false, false, 1.0))) == null,
                "non-threat candidate ignored");

        System.out.println("EnhancedPetAiSmokeTest: passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("EnhancedPetAiSmokeTest failed: " + message);
    }
}
