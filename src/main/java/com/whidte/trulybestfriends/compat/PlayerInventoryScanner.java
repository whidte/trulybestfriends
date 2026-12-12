package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * 统一的玩家背包与扩展容器（原版物品栏、副手、盔甲、Curios 饰品、精妙背包、旅行者背包及通用 {@link IItemHandler}）
 * 扫描与物品消耗工具类。全部可选模组联动均通过反射延迟初始化，无硬依赖。
 */
public final class PlayerInventoryScanner {

    private static final int CONTAINER_SCAN_DEPTH = 2;
    private static final int FLAT_SCAN_DEPTH = 0;

    private static volatile boolean initialized = false;

    // 精妙背包 (Sophisticated Backpacks)
    private static Class<?> sbBackpackItemClass;
    private static Capability<?> sbWrapperCapability;
    private static Method sbFromStackMethod;
    private static Method sbGetInventoryHandlerMethod;

    // 旅行者背包 (Traveler's Backpack)
    private static Class<?> tbBackpackItemClass;
    private static Method tbPlayerWrapperMethod;
    private static Method tbFromStackMethod;
    private static Method tbGetStorageMethod;
    private static Method tbGetBackpackStackMethod;

    // 同 tick 内旅行者背包实例缓存，避免对同一个 backpack stack 重复反序列化 NBT
    private static final IdentityHashMap<ItemStack, IItemHandler> TB_TICK_CACHE = new IdentityHashMap<>();
    private static int tbCacheTick = Integer.MIN_VALUE;

    // Curios 饰品栏
    private static Method curiosGetInventoryMethod;
    private static Method curiosGetHelperMethod;
    private static Method curiosGetHandlerMethod;
    private static Method curiosGetEquippedMethod;

    private PlayerInventoryScanner() {
    }

    private static void init() {
        if (initialized) return;
        synchronized (PlayerInventoryScanner.class) {
            if (initialized) return;
            initSophisticatedBackpacks();
            initTravelersBackpack();
            initCurios();
            initialized = true;
        }
    }

    public static void clearCaches() {
        synchronized (TB_TICK_CACHE) {
            TB_TICK_CACHE.clear();
            tbCacheTick = Integer.MIN_VALUE;
        }
    }

    private static boolean isModLoaded(String modId) {
        try {
            return ModList.get().isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void initSophisticatedBackpacks() {
        if (!isModLoaded("sophisticatedbackpacks")) return;
        try {
            sbBackpackItemClass = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem");
            Class<?> iWrapperCls;
            try {
                iWrapperCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper");
            } catch (ClassNotFoundException e) {
                iWrapperCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper");
            }
            sbGetInventoryHandlerMethod = iWrapperCls.getMethod("getInventoryHandler");

            try {
                Class<?> wrapperCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper");
                sbFromStackMethod = wrapperCls.getMethod("fromStack", ItemStack.class);
            } catch (Throwable ignored) {
                sbFromStackMethod = null;
            }

            try {
                Class<?> capCls;
                try {
                    capCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.api.CapabilityBackpackWrapper");
                } catch (ClassNotFoundException e) {
                    capCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.CapabilityBackpackWrapper");
                }
                if (capCls.getMethod("getCapabilityInstance").invoke(null) instanceof Capability<?> cap) {
                    sbWrapperCapability = cap;
                }
            } catch (Throwable ignored) {
                sbWrapperCapability = null;
            }
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("精妙背包兼容初始化失败，将退回通用能力检测", e);
            sbBackpackItemClass = null;
            sbWrapperCapability = null;
            sbFromStackMethod = null;
            sbGetInventoryHandlerMethod = null;
        }
    }

    private static void initTravelersBackpack() {
        if (!isModLoaded("travelersbackpack")) return;
        try {
            tbBackpackItemClass = Class.forName("com.tiviacz.travelersbackpack.items.TravelersBackpackItem");
            Class<?> capabilityUtilsCls = Class.forName("com.tiviacz.travelersbackpack.capability.CapabilityUtils");
            tbPlayerWrapperMethod = capabilityUtilsCls.getMethod("getBackpackWrapper", Player.class);

            Class<?> wrapperCls = Class.forName("com.tiviacz.travelersbackpack.inventory.BackpackWrapper");
            tbFromStackMethod = wrapperCls.getMethod("fromStack", ItemStack.class);
            tbGetStorageMethod = wrapperCls.getMethod("getStorage");
            try {
                tbGetBackpackStackMethod = wrapperCls.getMethod("getBackpackStack");
            } catch (NoSuchMethodException ignored) {
                tbGetBackpackStackMethod = null;
            }
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("旅行者背包兼容初始化失败，将退回通用能力检测", e);
            tbBackpackItemClass = null;
            tbPlayerWrapperMethod = null;
            tbFromStackMethod = null;
            tbGetStorageMethod = null;
            tbGetBackpackStackMethod = null;
        }
    }

    private static void initCurios() {
        if (!isModLoaded("curios")) return;
        try {
            Class<?> curiosApiCls = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            try {
                curiosGetInventoryMethod = curiosApiCls.getMethod("getCuriosInventory", LivingEntity.class);
            } catch (NoSuchMethodException e) {
                curiosGetHelperMethod = curiosApiCls.getMethod("getCuriosHelper");
                Class<?> helperCls = Class.forName("top.theillusivec4.curios.api.type.util.ICuriosHelper");
                curiosGetHandlerMethod = helperCls.getMethod("getCuriosHandler", LivingEntity.class);
            }
            Class<?> curiosItemHandlerCls = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            curiosGetEquippedMethod = curiosItemHandlerCls.getMethod("getEquippedCurios");
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("Curios 兼容初始化失败，跳过饰品栏扫描", e);
            curiosGetInventoryMethod = null;
            curiosGetHelperMethod = null;
            curiosGetHandlerMethod = null;
            curiosGetEquippedMethod = null;
        }
    }

    // ==================== 公共扫描与消耗 API ====================

    /**
     * 遍历玩家所有物品（主物品栏 0..35、副手、盔甲栏、Curios 饰品栏以及嵌套背包内部），
     * 对每个满足 {@code matcher} 的 {@link ItemStack} 调用 {@code visitor}。
     */
    public static void forEachMatchingItem(
            @Nullable Player player,
            Predicate<ItemStack> matcher,
            Consumer<ItemStack> visitor) {
        if (player == null) return;
        init();

        Set<ItemStack> visitedContainers = Collections.newSetFromMap(new IdentityHashMap<>());
        int tick = player.level().isClientSide ? player.tickCount : (int) player.level().getGameTime();

        for (int i = 0; i < 36; i++) {
            scanSlotAndContainers(player.getInventory().getItem(i), tick, visitedContainers, matcher, visitor);
        }
        scanSlotAndContainers(player.getOffhandItem(), tick, visitedContainers, matcher, visitor);
        for (ItemStack armor : player.getArmorSlots()) {
            scanSlotAndContainers(armor, tick, visitedContainers, matcher, visitor);
        }

        scanEquippedTravelersBackpack(player, tick, visitedContainers, matcher, visitor);
        scanEquippedCurios(player, tick, visitedContainers, matcher, visitor);
    }

    /**
     * 统计玩家所有背包与容器内满足 {@code matcher} 的物品总数量；
     * 若 {@code maxNeeded > 0}，则在达到该数量后提前终止扫描。
     */
    public static int countMatchingItems(
            @Nullable Player player,
            Predicate<ItemStack> matcher,
            int maxNeeded) {
        if (player == null) return 0;
        init();

        int[] total = {0};
        Set<ItemStack> visitedContainers = Collections.newSetFromMap(new IdentityHashMap<>());
        int tick = player.level().isClientSide ? player.tickCount : (int) player.level().getGameTime();

        Consumer<ItemStack> counter = stack -> {
            if (maxNeeded > 0 && total[0] >= maxNeeded) return;
            total[0] += stack.getCount();
        };

        for (int i = 0; i < 36; i++) {
            if (maxNeeded > 0 && total[0] >= maxNeeded) return total[0];
            scanSlotAndContainers(player.getInventory().getItem(i), tick, visitedContainers, matcher, counter);
        }
        if (maxNeeded <= 0 || total[0] < maxNeeded) {
            scanSlotAndContainers(player.getOffhandItem(), tick, visitedContainers, matcher, counter);
        }
        for (ItemStack armor : player.getArmorSlots()) {
            if (maxNeeded > 0 && total[0] >= maxNeeded) return total[0];
            scanSlotAndContainers(armor, tick, visitedContainers, matcher, counter);
        }
        if (maxNeeded <= 0 || total[0] < maxNeeded) {
            scanEquippedTravelersBackpack(player, tick, visitedContainers, matcher, counter);
        }
        if (maxNeeded <= 0 || total[0] < maxNeeded) {
            scanEquippedCurios(player, tick, visitedContainers, matcher, counter);
        }
        return total[0];
    }

    /**
     * 判断玩家身上（含所有装备饰品与嵌套背包）是否至少拥有 {@code requiredCount} 个满足 {@code matcher} 的物品。
     */
    public static boolean hasMatchingItems(
            @Nullable Player player,
            Predicate<ItemStack> matcher,
            int requiredCount) {
        if (requiredCount <= 0) return true;
        if (player == null) return false;
        return countMatchingItems(player, matcher, requiredCount) >= requiredCount;
    }

    /**
     * 从玩家身上（优先原版主物品栏/副手/盔甲，其次穿戴式背包与饰品、嵌套容器）消耗 {@code requiredCount} 个满足 {@code matcher} 的物品。
     * 先检查数量是否足够，不足时不消耗任何物品并返回 {@code false}。
     */
    public static boolean consumeMatchingItems(
            @Nullable ServerPlayer player,
            Predicate<ItemStack> matcher,
            int requiredCount) {
        if (requiredCount <= 0) return true;
        if (player == null || !hasMatchingItems(player, matcher, requiredCount)) return false;
        init();

        int[] remaining = {requiredCount};
        boolean directDirty = false;

        for (int i = 0; i < 36 && remaining[0] > 0; i++) {
            directDirty |= shrinkDirectSlot(player.getInventory().getItem(i), matcher, remaining);
        }
        if (remaining[0] > 0) {
            directDirty |= shrinkDirectSlot(player.getOffhandItem(), matcher, remaining);
        }
        for (ItemStack armor : player.getArmorSlots()) {
            if (remaining[0] <= 0) break;
            directDirty |= shrinkDirectSlot(armor, matcher, remaining);
        }
        if (directDirty) {
            player.getInventory().setChanged();
        }
        if (remaining[0] <= 0) return true;

        Set<ItemStack> visitedContainers = Collections.newSetFromMap(new IdentityHashMap<>());
        int tick = (int) player.level().getGameTime();

        for (int i = 0; i < 36 && remaining[0] > 0; i++) {
            consumeFromContainer(player.getInventory().getItem(i), CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, remaining);
        }
        if (remaining[0] > 0) {
            consumeFromContainer(player.getOffhandItem(), CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, remaining);
        }
        for (ItemStack armor : player.getArmorSlots()) {
            if (remaining[0] <= 0) break;
            consumeFromContainer(armor, CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, remaining);
        }
        if (remaining[0] > 0) {
            consumeFromEquippedTravelersBackpack(player, tick, visitedContainers, matcher, remaining);
        }
        if (remaining[0] > 0) {
            consumeFromEquippedCurios(player, tick, visitedContainers, matcher, remaining);
        }
        return remaining[0] <= 0;
    }

    /**
     * 仅从玩家携带的背包容器、旅行者背包及 Curios 饰品栏中提取 1 个满足 {@code matcher} 的物品并交给 {@code consumer} 处理。
     * 不从原版主物品栏/副手/盔甲直接槽位提取；若 {@code consumer} 返回 {@code false}，则尝试放回原槽位。
     */
    public static boolean extractSingleMatchingFromBackpacks(
            @Nullable ServerPlayer player,
            Predicate<ItemStack> matcher,
            Predicate<ItemStack> consumer) {
        if (player == null) return false;
        init();

        Set<ItemStack> visitedContainers = Collections.newSetFromMap(new IdentityHashMap<>());
        int tick = (int) player.level().getGameTime();

        for (int i = 0; i < 36; i++) {
            if (extractFromContainer(player.getInventory().getItem(i), CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, consumer)) {
                return true;
            }
        }
        if (extractFromContainer(player.getOffhandItem(), CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, consumer)) {
            return true;
        }
        for (ItemStack armor : player.getArmorSlots()) {
            if (extractFromContainer(armor, CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, consumer)) {
                return true;
            }
        }
        if (extractFromEquippedTravelersBackpack(player, tick, visitedContainers, matcher, consumer)) {
            return true;
        }
        return extractFromEquippedCurios(player, tick, visitedContainers, matcher, consumer);
    }

    // ==================== 内部扫描实现 ====================

    private static void scanSlotAndContainers(
            ItemStack stack,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Consumer<ItemStack> visitor) {
        if (stack.isEmpty()) return;
        if (matcher.test(stack)) {
            visitor.accept(stack);
        }
        scanContainer(stack, CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, visitor);
    }

    private static void scanContainer(
            ItemStack containerStack,
            int depth,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Consumer<ItemStack> visitor) {
        if (containerStack.isEmpty() || depth <= 0) return;
        if (!visitedContainers.add(containerStack)) return;

        IItemHandler handler = resolveItemHandler(containerStack, tick);
        if (handler != null) {
            scanHandler(handler, depth - 1, tick, visitedContainers, matcher, visitor);
        }
    }

    private static void scanHandler(
            IItemHandler handler,
            int depth,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Consumer<ItemStack> visitor) {
        int slots = handler.getSlots();
        for (int i = 0; i < slots; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (matcher.test(stack)) {
                visitor.accept(stack);
            }
            if (depth > 0) {
                scanContainer(stack, depth, tick, visitedContainers, matcher, visitor);
            }
        }
    }

    private static void scanEquippedTravelersBackpack(
            Player player,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Consumer<ItemStack> visitor) {
        IItemHandler tbStorage = resolvePlayerTravelersBackpack(player, visitedContainers);
        if (tbStorage != null) {
            scanHandler(tbStorage, FLAT_SCAN_DEPTH, tick, visitedContainers, matcher, visitor);
        }
    }

    private static void scanEquippedCurios(
            Player player,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Consumer<ItemStack> visitor) {
        IItemHandler curios = resolvePlayerCurios(player);
        if (curios == null) return;
        scanHandler(curios, CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, visitor);
    }

    // ==================== 内部消耗 / 提取实现 ====================

    private static boolean shrinkDirectSlot(
            ItemStack stack,
            Predicate<ItemStack> matcher,
            int[] remaining) {
        if (stack.isEmpty() || remaining[0] <= 0 || !matcher.test(stack)) return false;
        int take = Math.min(remaining[0], stack.getCount());
        stack.shrink(take);
        remaining[0] -= take;
        return true;
    }

    private static void consumeFromContainer(
            ItemStack containerStack,
            int depth,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            int[] remaining) {
        if (containerStack.isEmpty() || depth <= 0 || remaining[0] <= 0) return;
        if (!visitedContainers.add(containerStack)) return;

        IItemHandler handler = resolveItemHandler(containerStack, tick);
        if (handler != null) {
            consumeFromHandler(handler, depth - 1, tick, visitedContainers, matcher, remaining);
        }
    }

    private static void consumeFromHandler(
            IItemHandler handler,
            int depth,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            int[] remaining) {
        int slots = handler.getSlots();
        for (int i = 0; i < slots && remaining[0] > 0; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (matcher.test(stack)) {
                int want = Math.min(remaining[0], stack.getCount());
                ItemStack extracted = handler.extractItem(i, want, false);
                if (!extracted.isEmpty()) {
                    remaining[0] -= extracted.getCount();
                }
            }
            if (remaining[0] > 0 && depth > 0) {
                consumeFromContainer(stack, depth, tick, visitedContainers, matcher, remaining);
            }
        }
    }

    private static void consumeFromEquippedTravelersBackpack(
            Player player,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            int[] remaining) {
        IItemHandler tbStorage = resolvePlayerTravelersBackpack(player, visitedContainers);
        if (tbStorage != null) {
            consumeFromHandler(tbStorage, FLAT_SCAN_DEPTH, tick, visitedContainers, matcher, remaining);
        }
    }

    private static void consumeFromEquippedCurios(
            Player player,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            int[] remaining) {
        IItemHandler curios = resolvePlayerCurios(player);
        if (curios == null) return;
        consumeFromHandler(curios, CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, remaining);
    }

    private static boolean extractFromContainer(
            ItemStack containerStack,
            int depth,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Predicate<ItemStack> consumer) {
        if (containerStack.isEmpty() || depth <= 0) return false;
        if (!visitedContainers.add(containerStack)) return false;

        IItemHandler handler = resolveItemHandler(containerStack, tick);
        return handler != null && extractFromHandler(handler, depth - 1, tick, visitedContainers, matcher, consumer);
    }

    private static boolean extractFromHandler(
            IItemHandler handler,
            int depth,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Predicate<ItemStack> consumer) {
        int slots = handler.getSlots();
        for (int i = 0; i < slots; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (matcher.test(stack)) {
                ItemStack extracted = handler.extractItem(i, 1, false);
                if (!extracted.isEmpty()) {
                    if (consumer.test(extracted)) {
                        return true;
                    }
                    handler.insertItem(i, extracted, false);
                }
            }
            if (depth > 0 && extractFromContainer(stack, depth, tick, visitedContainers, matcher, consumer)) {
                return true;
            }
        }
        return false;
    }

    private static boolean extractFromEquippedTravelersBackpack(
            Player player,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Predicate<ItemStack> consumer) {
        IItemHandler tbStorage = resolvePlayerTravelersBackpack(player, visitedContainers);
        return tbStorage != null && extractFromHandler(tbStorage, FLAT_SCAN_DEPTH, tick, visitedContainers, matcher, consumer);
    }

    private static boolean extractFromEquippedCurios(
            Player player,
            int tick,
            Set<ItemStack> visitedContainers,
            Predicate<ItemStack> matcher,
            Predicate<ItemStack> consumer) {
        IItemHandler curios = resolvePlayerCurios(player);
        return curios != null && extractFromHandler(curios, CONTAINER_SCAN_DEPTH, tick, visitedContainers, matcher, consumer);
    }

    // ==================== 容器解析 ====================

    @Nullable
    private static IItemHandler resolveItemHandler(ItemStack containerStack, int tick) {
        // 1. 精妙背包（优先 CapabilityBackpackWrapper，其次 BackpackWrapper.fromStack）
        if (sbBackpackItemClass != null && sbBackpackItemClass.isInstance(containerStack.getItem())) {
            try {
                Object wrapper = null;
                if (sbWrapperCapability != null) {
                    wrapper = containerStack.getCapability(sbWrapperCapability).resolve().orElse(null);
                }
                if (wrapper == null && sbFromStackMethod != null) {
                    wrapper = sbFromStackMethod.invoke(null, containerStack);
                }
                if (wrapper != null && sbGetInventoryHandlerMethod.invoke(wrapper) instanceof IItemHandler handler) {
                    return handler;
                }
            } catch (Throwable ignored) {
            }
        }

        // 2. 旅行者背包（带同 tick 缓存）
        if (tbBackpackItemClass != null && tbBackpackItemClass.isInstance(containerStack.getItem())) {
            IItemHandler tbHandler = getCachedTbHandler(containerStack, tick);
            if (tbHandler != null) return tbHandler;
        }

        // 3. 通用 Forge IItemHandler 能力（潜影盒、其余模组背包等）
        try {
            return containerStack.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static IItemHandler resolvePlayerTravelersBackpack(Player player, Set<ItemStack> visitedContainers) {
        if (tbPlayerWrapperMethod == null) return null;
        try {
            Object wrapper = tbPlayerWrapperMethod.invoke(null, player);
            if (wrapper == null) return null;

            // 若旅行者背包穿戴在 Curios 槽位，先将其自身 ItemStack 标记为已访问容器，避免 Curios 重复展开其内部
            if (tbGetBackpackStackMethod != null
                    && tbGetBackpackStackMethod.invoke(wrapper) instanceof ItemStack tbStack
                    && !tbStack.isEmpty()) {
                visitedContainers.add(tbStack);
            }

            if (tbGetStorageMethod.invoke(wrapper) instanceof IItemHandler storage) {
                return storage;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Nullable
    private static IItemHandler resolvePlayerCurios(Player player) {
        if (curiosGetEquippedMethod == null) return null;
        try {
            Object result = null;
            if (curiosGetInventoryMethod != null) {
                result = curiosGetInventoryMethod.invoke(null, player);
            } else if (curiosGetHelperMethod != null && curiosGetHandlerMethod != null) {
                Object helper = curiosGetHelperMethod.invoke(null);
                if (helper != null) {
                    result = curiosGetHandlerMethod.invoke(helper, player);
                }
            }
            Object curiosHandler;
            if (result instanceof LazyOptional<?> lazyOpt) {
                curiosHandler = lazyOpt.resolve().orElse(null);
            } else if (result instanceof Optional<?> opt) {
                curiosHandler = opt.orElse(null);
            } else {
                curiosHandler = result;
            }
            if (curiosHandler != null && curiosGetEquippedMethod.invoke(curiosHandler) instanceof IItemHandler equipped) {
                return equipped;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Nullable
    private static IItemHandler getCachedTbHandler(ItemStack stack, int currentTick) {
        synchronized (TB_TICK_CACHE) {
            if (currentTick != tbCacheTick) {
                TB_TICK_CACHE.clear();
                tbCacheTick = currentTick;
            } else {
                IItemHandler cached = TB_TICK_CACHE.get(stack);
                if (cached != null) return cached;
            }
        }

        if (tbFromStackMethod == null || tbGetStorageMethod == null) return null;
        try {
            Object wrapper = tbFromStackMethod.invoke(null, stack);
            if (wrapper != null && tbGetStorageMethod.invoke(wrapper) instanceof IItemHandler handler) {
                synchronized (TB_TICK_CACHE) {
                    TB_TICK_CACHE.put(stack, handler);
                }
                return handler;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
