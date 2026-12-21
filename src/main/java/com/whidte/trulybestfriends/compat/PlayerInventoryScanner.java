package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * 统一的玩家背包与扩展容器（原版物品栏、副手、盔甲、Curios 饰品、精妙背包、旅行者背包及通用 {@link IItemHandler}）
 * 扫描与物品消耗工具类。全部可选模组联动均通过反射延迟初始化，无硬依赖。
 */
public final class PlayerInventoryScanner {

    private static final int CONTAINER_SCAN_DEPTH = 2;
    private static final int FLAT_SCAN_DEPTH = 0;

    private static volatile boolean initialized;

    private static Class<?> sbBackpackItemClass;
    private static Capability<?> sbWrapperCapability;
    private static Method sbFromStackMethod, sbGetInventoryHandlerMethod;

    private static Class<?> tbBackpackItemClass;
    private static Method tbPlayerWrapperMethod, tbFromStackMethod, tbGetStorageMethod, tbGetBackpackStackMethod;

    private static final Set<Item> NON_CONTAINER_ITEMS = ConcurrentHashMap.newKeySet();

    private static Method curiosGetInventoryMethod, curiosGetHelperMethod, curiosGetHandlerMethod, curiosGetEquippedMethod;

    private PlayerInventoryScanner() {}

    @FunctionalInterface
    private interface HandlerSlotAction {
        boolean visit(IItemHandler handler, int slot, ItemStack stack);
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
        NON_CONTAINER_ITEMS.clear();
    }

    private static void initSophisticatedBackpacks() {
        if (!CompatReflect.isModLoaded("sophisticatedbackpacks")) return;
        try {
            Class<?> itemCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem");
            Class<?> iWrapperCls = CompatReflect.firstClass(
                    "net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper",
                    "net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper");
            if (iWrapperCls == null) return;
            Method getHandler = iWrapperCls.getMethod("getInventoryHandler");
            Method fromStack = CompatReflect.optMethod(
                    CompatReflect.optClass("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper"),
                    "fromStack", ItemStack.class);
            Capability<?> wrapperCap = null;
            try {
                Class<?> capCls = CompatReflect.firstClass(
                        "net.p3pp3rf1y.sophisticatedbackpacks.api.CapabilityBackpackWrapper",
                        "net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.CapabilityBackpackWrapper");
                if (capCls != null && capCls.getMethod("getCapabilityInstance").invoke(null) instanceof Capability<?> cap) {
                    wrapperCap = cap;
                }
            } catch (Throwable ignored) {}
            sbGetInventoryHandlerMethod = getHandler;
            sbFromStackMethod = fromStack;
            sbWrapperCapability = wrapperCap;
            sbBackpackItemClass = itemCls;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("精妙背包兼容初始化失败，将退回通用能力检测", e);
        }
    }

    private static void initTravelersBackpack() {
        if (!CompatReflect.isModLoaded("travelersbackpack")) return;
        try {
            Class<?> itemCls = Class.forName("com.tiviacz.travelersbackpack.items.TravelersBackpackItem");
            Method playerWrapper = Class.forName("com.tiviacz.travelersbackpack.capability.CapabilityUtils")
                    .getMethod("getBackpackWrapper", Player.class);
            Class<?> wrapperCls = Class.forName("com.tiviacz.travelersbackpack.inventory.BackpackWrapper");
            Method fromStack = wrapperCls.getMethod("fromStack", ItemStack.class);
            Method getStorage = wrapperCls.getMethod("getStorage");
            Method getStack = null;
            try { getStack = wrapperCls.getMethod("getBackpackStack"); } catch (NoSuchMethodException ignored) {}
            tbPlayerWrapperMethod = playerWrapper;
            tbFromStackMethod = fromStack;
            tbGetStorageMethod = getStorage;
            tbGetBackpackStackMethod = getStack;
            tbBackpackItemClass = itemCls;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("旅行者背包兼容初始化失败，将退回通用能力检测", e);
        }
    }

    private static void initCurios() {
        if (!CompatReflect.isModLoaded("curios")) return;
        try {
            Class<?> curiosApiCls = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Method getInv = null, getHelper = null, getHandler = null;
            try {
                getInv = curiosApiCls.getMethod("getCuriosInventory", LivingEntity.class);
            } catch (NoSuchMethodException e) {
                getHelper = curiosApiCls.getMethod("getCuriosHelper");
                getHandler = Class.forName("top.theillusivec4.curios.api.type.util.ICuriosHelper")
                        .getMethod("getCuriosHandler", LivingEntity.class);
            }
            Method getEquipped = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler")
                    .getMethod("getEquippedCurios");
            curiosGetInventoryMethod = getInv;
            curiosGetHelperMethod = getHelper;
            curiosGetHandlerMethod = getHandler;
            curiosGetEquippedMethod = getEquipped;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("Curios 兼容初始化失败，跳过饰品栏扫描", e);
        }
    }

    /** 遍历玩家所有物品（主物品栏、副手、盔甲、Curios 及嵌套容器），对匹配项调用 {@code visitor}。 */
    public static void forEachMatchingItem(
            @Nullable Player player, Predicate<ItemStack> matcher, Consumer<ItemStack> visitor) {
        if (player == null) return;
        init();
        Predicate<ItemStack> visit = stack -> {
            if (matcher.test(stack)) visitor.accept(stack);
            return false;
        };
        walkPlayer(player, visit, (handler, slot, stack) -> visit.test(stack));
    }

    /** 统计满足 {@code matcher} 的物品总数；若 {@code maxNeeded > 0}，达到该数量后立即提前终止扫描。 */
    public static int countMatchingItems(@Nullable Player player, Predicate<ItemStack> matcher, int maxNeeded) {
        if (player == null) return 0;
        init();
        int[] total = {0};
        Predicate<ItemStack> count = stack -> {
            if (matcher.test(stack)) {
                total[0] += stack.getCount();
                return maxNeeded > 0 && total[0] >= maxNeeded;
            }
            return false;
        };
        walkPlayer(player, count, (handler, slot, stack) -> count.test(stack));
        return total[0];
    }

    /** 判断玩家身上（含所有装备饰品与嵌套背包）是否至少拥有 {@code requiredCount} 个满足 {@code matcher} 的物品。 */
    public static boolean hasMatchingItems(@Nullable Player player, Predicate<ItemStack> matcher, int requiredCount) {
        if (requiredCount <= 0) return true;
        return player != null && countMatchingItems(player, matcher, requiredCount) >= requiredCount;
    }

    /** 先校验总数足够再依次从直接槽位、穿戴式背包、Curios 与嵌套容器中消耗 {@code requiredCount} 个匹配物品。 */
    public static boolean consumeMatchingItems(
            @Nullable ServerPlayer player, Predicate<ItemStack> matcher, int requiredCount) {
        if (requiredCount <= 0) return true;
        if (player == null) return false;
        init();

        int[] extractable = {0};
        for (int i = 0; i < 36 && extractable[0] < requiredCount; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && matcher.test(stack)) {
                extractable[0] += stack.getCount();
            }
        }
        if (extractable[0] < requiredCount) {
            ItemStack offhand = player.getOffhandItem();
            if (!offhand.isEmpty() && matcher.test(offhand)) {
                extractable[0] += offhand.getCount();
            }
        }
        for (ItemStack armor : player.getArmorSlots()) {
            if (extractable[0] >= requiredCount) break;
            if (!armor.isEmpty() && matcher.test(armor)) {
                extractable[0] += armor.getCount();
            }
        }
        List<PlannedExtract> planned = null;
        if (extractable[0] < requiredCount) {
            List<PlannedExtract> collected = new ArrayList<>();
            walkPlayer(player, null, (handler, slot, stack) -> {
                if (matcher.test(stack)) {
                    int take = Math.min(requiredCount - extractable[0], stack.getCount());
                    ItemStack sim = handler.extractItem(slot, take, true);
                    if (!sim.isEmpty()) {
                        collected.add(new PlannedExtract(handler, slot, sim.getCount()));
                        extractable[0] += sim.getCount();
                        if (extractable[0] >= requiredCount) return true;
                    }
                }
                return false;
            });
            planned = collected;
        }
        if (extractable[0] < requiredCount) return false;

        int[] remaining = {requiredCount};
        boolean directDirty = false;
        for (int i = 0; i < 36 && remaining[0] > 0; i++) {
            directDirty |= shrinkDirectSlot(player.getInventory().getItem(i), matcher, remaining);
        }
        if (remaining[0] > 0) directDirty |= shrinkDirectSlot(player.getOffhandItem(), matcher, remaining);
        for (ItemStack armor : player.getArmorSlots()) {
            if (remaining[0] <= 0) break;
            directDirty |= shrinkDirectSlot(armor, matcher, remaining);
        }
        if (directDirty) player.getInventory().setChanged();
        if (remaining[0] <= 0) return true;

        if (planned != null) {
            for (PlannedExtract extract : planned) {
                if (remaining[0] <= 0) break;
                ItemStack extracted = extract.handler().extractItem(
                        extract.slot(), Math.min(remaining[0], extract.count()), false);
                if (!extracted.isEmpty()) {
                    remaining[0] -= extracted.getCount();
                }
            }
        }
        return remaining[0] <= 0;
    }

    private record PlannedExtract(IItemHandler handler, int slot, int count) {}

    /** 仅从背包容器、旅行者背包与 Curios 中提取 1 个匹配物品交给 {@code consumer}；失败则尝试放回原槽位。 */
    public static boolean extractSingleMatchingFromBackpacks(
            @Nullable ServerPlayer player, Predicate<ItemStack> matcher, Predicate<ItemStack> consumer) {
        if (player == null) return false;
        init();
        return walkPlayer(player, null, (handler, slot, stack) -> {
            if (matcher.test(stack)) {
                ItemStack extracted = handler.extractItem(slot, 1, false);
                if (!extracted.isEmpty()) {
                    if (consumer.test(extracted)) return true;
                    ItemStack remainder = handler.insertItem(slot, extracted, false);
                    if (!remainder.isEmpty()) {
                        if (!player.getInventory().add(remainder)) {
                            player.spawnAtLocation(remainder);
                        } else {
                            player.inventoryMenu.broadcastChanges();
                        }
                    }
                }
            }
            return false;
        });
    }

    private static boolean shrinkDirectSlot(ItemStack stack, Predicate<ItemStack> matcher, int[] remaining) {
        if (stack.isEmpty() || remaining[0] <= 0 || !matcher.test(stack)) return false;
        int take = Math.min(remaining[0], stack.getCount());
        stack.shrink(take);
        remaining[0] -= take;
        return true;
    }

    static boolean forEachDirectSlot(Player player, Predicate<ItemStack> action) {
        for (int i = 0; i < 36; i++) {
            if (action.test(player.getInventory().getItem(i))) return true;
        }
        if (action.test(player.getOffhandItem())) return true;
        for (ItemStack armor : player.getArmorSlots()) {
            if (action.test(armor)) return true;
        }
        return false;
    }

    private static boolean walkPlayer(
            Player player, @Nullable Predicate<ItemStack> directAction, HandlerSlotAction handlerAction) {
        Set<ItemStack> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<ItemStack, IItemHandler> tbCache = new IdentityHashMap<>();

        if (forEachDirectSlot(player, stack ->
                walkTopSlot(stack, tbCache, visited, directAction, handlerAction))) return true;

        IItemHandler tbStorage = resolvePlayerTravelersBackpack(player, visited);
        if (tbStorage != null && walkHandler(tbStorage, FLAT_SCAN_DEPTH, tbCache, visited, handlerAction)) return true;

        IItemHandler curios = resolvePlayerCurios(player);
        return curios != null && walkHandler(curios, CONTAINER_SCAN_DEPTH, tbCache, visited, handlerAction);
    }

    private static boolean walkTopSlot(
            ItemStack stack, Map<ItemStack, IItemHandler> tbCache, Set<ItemStack> visited,
            @Nullable Predicate<ItemStack> directAction, HandlerSlotAction handlerAction) {
        if (stack.isEmpty()) return false;
        if (directAction != null && directAction.test(stack)) return true;
        return walkContainer(stack, CONTAINER_SCAN_DEPTH, tbCache, visited, handlerAction);
    }

    private static boolean walkContainer(
            ItemStack containerStack, int depth, Map<ItemStack, IItemHandler> tbCache,
            Set<ItemStack> visited, HandlerSlotAction action) {
        if (containerStack.isEmpty() || depth <= 0 || !visited.add(containerStack)) return false;
        IItemHandler handler = resolveItemHandler(containerStack, tbCache);
        return handler != null && walkHandler(handler, depth - 1, tbCache, visited, action);
    }

    private static boolean walkHandler(
            IItemHandler handler, int depth, Map<ItemStack, IItemHandler> tbCache,
            Set<ItemStack> visited, HandlerSlotAction action) {
        int slots = handler.getSlots();
        for (int i = 0; i < slots; i++) {
            ItemStack stack = handler.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            if (action.visit(handler, i, stack)) return true;
            if (depth > 0 && walkContainer(stack, depth, tbCache, visited, action)) return true;
        }
        return false;
    }

    @Nullable
    private static IItemHandler resolveItemHandler(ItemStack containerStack, Map<ItemStack, IItemHandler> tbCache) {
        Item item = containerStack.getItem();
        if (sbBackpackItemClass != null && sbBackpackItemClass.isInstance(item)) {
            IItemHandler cached = tbCache.get(containerStack);
            if (cached != null) return cached;
            try {
                Object wrapper = sbWrapperCapability != null
                        ? containerStack.getCapability(sbWrapperCapability).resolve().orElse(null)
                        : null;
                if (wrapper == null && sbFromStackMethod != null) {
                    wrapper = sbFromStackMethod.invoke(null, containerStack);
                }
                if (wrapper != null && sbGetInventoryHandlerMethod.invoke(wrapper) instanceof IItemHandler handler) {
                    tbCache.put(containerStack, handler);
                    return handler;
                }
            } catch (Throwable ignored) {}
        }
        if (tbBackpackItemClass != null && tbBackpackItemClass.isInstance(item)) {
            IItemHandler tbHandler = getCachedTbHandler(containerStack, tbCache);
            if (tbHandler != null) return tbHandler;
        }
        if (containerStack.getMaxStackSize() > 1 && NON_CONTAINER_ITEMS.contains(item)) {
            return null;
        }
        try {
            IItemHandler handler = containerStack.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null);
            if (handler == null && containerStack.getMaxStackSize() > 1) {
                NON_CONTAINER_ITEMS.add(item);
            }
            return handler;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static IItemHandler resolvePlayerTravelersBackpack(Player player, Set<ItemStack> visited) {
        if (tbPlayerWrapperMethod == null || tbGetStorageMethod == null) return null;
        try {
            Object wrapper = tbPlayerWrapperMethod.invoke(null, player);
            if (wrapper == null) return null;
            // 若旅行者背包穿戴在 Curios 槽位，标记其 ItemStack 已访问，避免 Curios 重复展开内部
            if (tbGetBackpackStackMethod != null
                    && tbGetBackpackStackMethod.invoke(wrapper) instanceof ItemStack tbStack
                    && !tbStack.isEmpty()) {
                visited.add(tbStack);
            }
            return tbGetStorageMethod.invoke(wrapper) instanceof IItemHandler storage ? storage : null;
        } catch (Throwable ignored) {
            return null;
        }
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
                if (helper != null) result = curiosGetHandlerMethod.invoke(helper, player);
            }
            Object curiosHandler = result instanceof LazyOptional<?> lazyOpt ? lazyOpt.resolve().orElse(null)
                    : (result instanceof Optional<?> opt ? opt.orElse(null) : result);
            if (curiosHandler != null && curiosGetEquippedMethod.invoke(curiosHandler) instanceof IItemHandler equipped) {
                return equipped;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    @Nullable
    private static IItemHandler getCachedTbHandler(ItemStack stack, Map<ItemStack, IItemHandler> tbCache) {
        IItemHandler cached = tbCache.get(stack);
        if (cached != null) return cached;
        if (tbFromStackMethod == null || tbGetStorageMethod == null) return null;
        try {
            Object wrapper = tbFromStackMethod.invoke(null, stack);
            if (wrapper != null && tbGetStorageMethod.invoke(wrapper) instanceof IItemHandler handler) {
                tbCache.put(stack, handler);
                return handler;
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
