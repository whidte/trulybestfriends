package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 精妙背包（Sophisticated Backpacks）、旅行者背包（Traveler's Backpack）与 Curios
 * 的纯反射可选兼容层（NeoForge 1.21.1）。
 */
public final class BackpackCompat {
    private static final int CONTAINER_SCAN_DEPTH = 1;
    private static final int FLAT_SCAN_DEPTH = 0;

    private static volatile boolean initialized;
    private static int tbCacheTick = Integer.MIN_VALUE;
    private static final Map<ItemStack, IItemHandler> TB_TICK_CACHE = new IdentityHashMap<>();

    private static Class<?> sbBackpackItemClass, tbBackpackItemClass;
    private static Method sbFromStackMethod, sbGetInventoryMethod,
            tbPlayerWrapperMethod, tbFromStackMethod, tbGetStorageMethod,
            curiosGetInventoryMethod, curiosGetEquippedMethod;

    private BackpackCompat() {}

    private static void init() {
        if (initialized) return;
        synchronized (BackpackCompat.class) {
            if (initialized) return;
            initialized = true;
            ModList modList;
            try {
                modList = ModList.get();
            } catch (Throwable ignored) {
                return;
            }
            if (modList == null) return;

            if (modList.isLoaded("sophisticatedbackpacks")) {
                try {
                    Class<?> itemCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem");
                    Class<?> wrapperCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper");
                    Method fromStack = wrapperCls.getMethod("fromStack", ItemStack.class);
                    Method getInv = wrapperCls.getMethod("getInventoryHandler");
                    sbBackpackItemClass = itemCls;
                    sbFromStackMethod = fromStack;
                    sbGetInventoryMethod = getInv;
                    trulybestfriends.LOGGER.info("BackpackCompat: Sophisticated Backpacks detected.");
                } catch (Throwable e) {
                    trulybestfriends.LOGGER.debug("BackpackCompat: Sophisticated Backpacks hook init failed: {}", e.toString());
                }
            }

            if (modList.isLoaded("travelersbackpack")) {
                try {
                    Class<?> itemCls = Class.forName("com.tiviacz.travelersbackpack.items.TravelersBackpackItem");
                    Method playerWrapper = Class.forName("com.tiviacz.travelersbackpack.capability.AttachmentUtils")
                            .getMethod("getBackpackWrapper", Player.class);
                    Class<?> wrapperCls = Class.forName("com.tiviacz.travelersbackpack.inventory.BackpackWrapper");
                    Method fromStack = wrapperCls.getMethod("fromStack", ItemStack.class);
                    Method getStorage = wrapperCls.getMethod("getStorage");
                    tbBackpackItemClass = itemCls;
                    tbPlayerWrapperMethod = playerWrapper;
                    tbFromStackMethod = fromStack;
                    tbGetStorageMethod = getStorage;
                    trulybestfriends.LOGGER.info("BackpackCompat: Traveler's Backpack detected.");
                } catch (Throwable e) {
                    trulybestfriends.LOGGER.debug("BackpackCompat: Traveler's Backpack hook init failed: {}", e.toString());
                }
            }

            if (modList.isLoaded("curios")) {
                try {
                    Method getInv = Class.forName("top.theillusivec4.curios.api.CuriosApi")
                            .getMethod("getCuriosInventory", LivingEntity.class);
                    Method getEquipped = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler")
                            .getMethod("getEquippedCurios");
                    curiosGetInventoryMethod = getInv;
                    curiosGetEquippedMethod = getEquipped;
                    trulybestfriends.LOGGER.info("BackpackCompat: Curios detected.");
                } catch (Throwable e) {
                    trulybestfriends.LOGGER.debug("BackpackCompat: Curios hook init failed: {}", e.toString());
                }
            }
        }
    }

    /** 清理按 tick 缓存的背包处理器，避免跨世界/重载残留引用。 */
    public static void clearCaches() {
        synchronized (TB_TICK_CACHE) {
            TB_TICK_CACHE.clear();
            tbCacheTick = Integer.MIN_VALUE;
        }
    }

    /**
     * 在玩家穿戴的旅行者背包、盔甲槽、Curios 饰品栏以及副手/背包 {@code 0..35} 中的背包物品内搜索符合条件的物品，
     * 事务性提取后交由 {@code consumer} 处理；消费失败时回滚插回。
     */
    public static boolean extractMatchingFromPlayerBackpacks(
            ServerPlayer player, Predicate<ItemStack> matcher, Predicate<ItemStack> consumer) {
        if (player == null || matcher == null || consumer == null) return false;
        init();

        int currentTick = player.server != null ? player.server.getTickCount() : Integer.MIN_VALUE;
        resetTbCacheIfNewTick(currentTick);

        ScanContext ctx = new ScanContext(
                player, matcher, consumer, Collections.newSetFromMap(new IdentityHashMap<>()), currentTick);

        if (tbGetStorageMethod != null) {
            try {
                Object wrapper = tbPlayerWrapperMethod.invoke(null, player);
                if (wrapper != null && tbGetStorageMethod.invoke(wrapper) instanceof IItemHandler storage
                        && ctx.searchHandler(storage, FLAT_SCAN_DEPTH)) {
                    return true;
                }
            } catch (Throwable e) {
                trulybestfriends.LOGGER.debug("BackpackCompat: worn Traveler's Backpack scan failed: {}", e.toString());
            }
        }

        for (ItemStack armor : player.getArmorSlots()) {
            if (ctx.searchContainer(armor, CONTAINER_SCAN_DEPTH)) return true;
        }

        if (curiosGetEquippedMethod != null) {
            try {
                if (curiosGetInventoryMethod.invoke(null, player) instanceof Optional<?> opt && opt.isPresent()
                        && curiosGetEquippedMethod.invoke(opt.get()) instanceof IItemHandler equipped
                        && ctx.searchHandler(equipped, CONTAINER_SCAN_DEPTH)) {
                    return true;
                }
            } catch (Throwable e) {
                trulybestfriends.LOGGER.debug("BackpackCompat: Curios scan failed: {}", e.toString());
            }
        }

        if (ctx.searchContainer(player.getOffhandItem(), CONTAINER_SCAN_DEPTH)) return true;
        for (int i = 0; i < 36; i++) {
            if (ctx.searchContainer(player.getInventory().getItem(i), CONTAINER_SCAN_DEPTH)) return true;
        }
        return false;
    }

    private static void resetTbCacheIfNewTick(int currentTick) {
        if (currentTick == Integer.MIN_VALUE) return;
        synchronized (TB_TICK_CACHE) {
            if (currentTick != tbCacheTick) {
                TB_TICK_CACHE.clear();
                tbCacheTick = currentTick;
            }
        }
    }

    @Nullable
    private static IItemHandler resolveTbStackHandler(ItemStack stack, int currentTick) {
        if (tbGetStorageMethod == null || !tbBackpackItemClass.isInstance(stack.getItem())) return null;
        if (currentTick != Integer.MIN_VALUE) {
            synchronized (TB_TICK_CACHE) {
                if (currentTick == tbCacheTick) {
                    IItemHandler cached = TB_TICK_CACHE.get(stack);
                    if (cached != null) return cached;
                }
            }
        }
        try {
            Object wrapper = tbFromStackMethod.invoke(null, stack);
            if (wrapper != null && tbGetStorageMethod.invoke(wrapper) instanceof IItemHandler storage) {
                if (currentTick != Integer.MIN_VALUE) {
                    synchronized (TB_TICK_CACHE) {
                        if (currentTick == tbCacheTick) TB_TICK_CACHE.put(stack, storage);
                    }
                }
                return storage;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Nullable
    private static IItemHandler resolveItemHandler(ItemStack stack, int currentTick) {
        IItemHandler cap = stack.getCapability(Capabilities.ItemHandler.ITEM);
        if (cap != null) return cap;

        IItemHandler tbStorage = resolveTbStackHandler(stack, currentTick);
        if (tbStorage != null) return tbStorage;

        if (sbGetInventoryMethod != null && sbBackpackItemClass.isInstance(stack.getItem())) {
            try {
                Object wrapper = sbFromStackMethod.invoke(null, stack);
                if (wrapper != null && sbGetInventoryMethod.invoke(wrapper) instanceof IItemHandler inv) return inv;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private record ScanContext(ServerPlayer player, Predicate<ItemStack> matcher,
                               Predicate<ItemStack> consumer, Set<ItemStack> visited, int currentTick) {
        boolean searchContainer(ItemStack containerStack, int depth) {
            if (depth <= 0 || containerStack == null || containerStack.isEmpty()) return false;
            if (containerStack.getCount() > 1 || containerStack.getMaxStackSize() > 1) return false;
            if (!visited.add(containerStack)) return false;
            IItemHandler handler = resolveItemHandler(containerStack, currentTick);
            return handler != null && searchHandler(handler, depth - 1);
        }

        boolean searchHandler(IItemHandler handler, int remainingDepth) {
            int slots = handler.getSlots();
            for (int slot = 0; slot < slots; slot++) {
                ItemStack inSlot = handler.getStackInSlot(slot);
                if (inSlot.isEmpty()) continue;

                if (matcher.test(inSlot)) {
                    ItemStack simulated = handler.extractItem(slot, 1, true);
                    if (simulated.isEmpty() || !matcher.test(simulated)) continue;
                    ItemStack extracted = handler.extractItem(slot, 1, false);
                    if (extracted.isEmpty()) continue;
                    if (consumer.test(extracted)) return true;
                    if (!extracted.isEmpty()) {
                        ItemStack remainder = handler.insertItem(slot, extracted, false);
                        if (!remainder.isEmpty()) player.addItem(remainder);
                    }
                    return false;
                }
                if (remainingDepth > 0 && searchContainer(inSlot, remainingDepth)) return true;
            }
            return false;
        }
    }
}
