package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;

import java.lang.reflect.Method;

/**
 * 「万法皆通」(Touhou Little Maid: Spell) 的锚定核心兼容。
 *
 * <p>万法皆通的锚定核心在女仆被序列化 / 移除时会扫描调用栈类名，只信任其内置白名单
 * 里的类；非白名单调用者一律按恶意处理：序列化时把整个 NBT 清空（本模组的快照因此
 * 退化成空壳并覆盖真文件），移除时直接取消（收回后女仆仍留在世界里）。</p>
 *
 * <p>上游自 81089c6 起提供 {@code AnchorCoreWhitelist}，允许第三方按包前缀注册可信
 * 调用者。这里用反射调用它，从而不引入对万法皆通的编译期依赖；未安装时静默跳过，
 * 版本过旧时只在日志里留一条提示，本模组其余功能不受影响。</p>
 */
public final class MaidSpellCompat {
    /** 提供白名单扩展 API 的类（万法皆通 ≥ 该提交）。 */
    private static final String WHITELIST_API =
            "com.github.yimeng261.maidspell.api.AnchorCoreWhitelist";
    /** 万法皆通主类，仅用于区分「未安装」与「版本过旧」，不初始化。 */
    private static final String MOD_MAIN_CLASS =
            "com.github.yimeng261.maidspell.MaidSpellMod";
    /** 注册给锚定核心的包前缀：本模组所有调用点都在它下面。 */
    private static final String OWN_PACKAGE = "com.whidte.trulybestfriends";

    private static volatile boolean registered;

    private MaidSpellCompat() {}

    /**
     * 把本模组的包注册为锚定核心的可信调用者。
     *
     * <p>幂等：重复调用只在第一次真正注册。必须在任何快照 / 收回发生之前调用，
     * 因此由主类构造器触发。</p>
     *
     * @return {@code true} 表示本次注册成功（或此前已注册）；
     *         {@code false} 表示万法皆通未安装 / 版本过旧 / 注册失败
     */
    public static boolean register() {
        if (registered) return true;
        synchronized (MaidSpellCompat.class) {
            if (registered) return true;
            try {
                Class<?> api = Class.forName(WHITELIST_API);
                Method addAllowedPackage = api.getMethod("addAllowedPackage", String.class);
                addAllowedPackage.invoke(null, OWN_PACKAGE);
                registered = true;
                trulybestfriends.LOGGER.info(
                        "MaidSpellCompat: 已将 {} 注册为锚定核心可信调用者。", OWN_PACKAGE);
                return true;
            } catch (ClassNotFoundException e) {
                reportApiMissing();
                return false;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                // 上游改了方法签名、或该类无法链接（jar 损坏 / 依赖缺失）：
                // 不能让它把启动弄崩，只留下明确线索。
                trulybestfriends.LOGGER.warn(
                        "MaidSpellCompat: 锚定核心白名单注册失败，带锚定核心的女仆仍会被拦截: {}",
                        e.toString());
                return false;
            }
        }
    }

    /** 区分「没装万法皆通」与「装了但版本太旧」，只有后者需要提醒玩家。 */
    private static void reportApiMissing() {
        try {
            Class.forName(MOD_MAIN_CLASS, false, MaidSpellCompat.class.getClassLoader());
        } catch (ClassNotFoundException notInstalled) {
            return;
        } catch (LinkageError brokenMod) {
            return;
        }
        trulybestfriends.LOGGER.warn(
                "MaidSpellCompat: 万法皆通版本过旧或该版本分支未提供锚定核心白名单 API；"
                        + "带锚定核心的女仆被收回时快照会被清空，请升级或先取下锚定核心。");
    }
}
