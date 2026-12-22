package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.trulybestfriends;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;

import org.jetbrains.annotations.Nullable;
import java.lang.reflect.Field;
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
 * 统一的玩家背包与扩展容器（原版物品栏、副手、盔甲、潜影盒、Trinkets 饰品、精妙背包、旅行者背包）
 * 扫描与物品消耗工具类（Fabric 1.20.1 版）。全部可选模组联动均通过反射延迟初始化，无硬依赖。
 */
public final class PlayerInventoryScanner {

    private static final int CONTAINER_SCAN_DEPTH = 2;
    private static final int FLAT_SCAN_DEPTH = 0;

    private static volatile boolean initialized;

    private static Class<?> sbBackpackItemClass;
    private static Object sbNoopInstance;
    private static Method sbFromStackMethod, sbGetInventoryHandlerMethod;

    private static Class<?> tbBackpackItemClass;
    private static Method tbPlayerWrapperMethod, tbWearingBackpackMethod, tbFromStackMethod,
            tbGetStorageMethod, tbGetBackpackStackMethod;

    private static Method trinketsGetComponentMethod, trinketsGetInventoryMethod;

    private static final Set<Item> NON_CONTAINER_ITEMS = ConcurrentHashMap.newKeySet();

    private PlayerInventoryScanner() {}

    private interface SlotAdapter {
        int size();
        ItemStack get(int slot);
        int simulateExtract(int slot, int max);
        ItemStack extract(int slot, int max);
    }

    @FunctionalInterface
    private interface AdapterSlotAction {
        boolean visit(SlotAdapter adapter, int slot, ItemStack stack);
    }

    private static void init() {
        if (initialized) return;
        synchronized (PlayerInventoryScanner.class) {
            if (initialized) return;
            initSophisticatedBackpacks();
            initTravelersBackpack();
            initTrinkets();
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
            Class<?> wrapperCls = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper");
            if (iWrapperCls == null) return;
            sbFromStackMethod = wrapperCls.getMethod("fromStack", ItemStack.class);
            sbGetInventoryHandlerMethod = iWrapperCls.getMethod("getInventoryHandler");
            Class<?> noopCls = CompatReflect.optClass(
                    "net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper$Noop");
            if (noopCls != null) {
                Field inst = CompatReflect.optDeclaredField(noopCls, "INSTANCE");
                if (inst != null) sbNoopInstance = inst.get(null);
            }
            sbBackpackItemClass = itemCls;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("精妙背包兼容初始化失败", e);
        }
    }

    private static void initTravelersBackpack() {
        if (!CompatReflect.isModLoaded("travelersbackpack")) return;
        try {
            Class<?> itemCls = Class.forName("com.tiviacz.travelersbackpack.items.TravelersBackpackItem");
            Class<?> wrapperCls = Class.forName("com.tiviacz.travelersbackpack.inventory.BackpackWrapper");
            tbFromStackMethod = CompatReflect.optMethod(wrapperCls, "fromStack", ItemStack.class);
            tbGetStorageMethod = CompatReflect.optMethodAny(wrapperCls, new Class<?>[0],
                    "getStorage", "getInventory");
            tbGetBackpackStackMethod = CompatReflect.optMethod(wrapperCls, "getBackpackStack");

            for (String utilName : new String[]{
                    "com.tiviacz.travelersbackpack.component.ComponentUtils",
                    "com.tiviacz.travelersbackpack.capability.AttachmentUtils",
                    "com.tiviacz.travelersbackpack.capability.CapabilityUtils"
            }) {
                Class<?> utilCls = CompatReflect.optClass(utilName);
                if (utilCls == null) continue;
                if (tbPlayerWrapperMethod == null) {
                    tbPlayerWrapperMethod = CompatReflect.optMethod(utilCls, "getBackpackWrapper", Player.class);
                }
                if (tbWearingBackpackMethod == null) {
                    tbWearingBackpackMethod = CompatReflect.optMethod(utilCls, "getWearingBackpack", Player.class);
                }
            }
            tbBackpackItemClass = itemCls;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("旅行者背包兼容初始化失败", e);
        }
    }

    private static void initTrinkets() {
        if (!CompatReflect.isModLoaded("trinkets")) return;
        try {
            Class<?> apiCls = Class.forName("dev.emi.trinkets.api.TrinketsApi");
            Class<?> compCls = Class.forName("dev.emi.trinkets.api.TrinketComponent");
            trinketsGetComponentMethod = apiCls.getMethod("getTrinketComponent", LivingEntity.class);
            trinketsGetInventoryMethod = compCls.getMethod("getInventory");
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("Trinkets 兼容初始化失败", e);
        }
    }

    /** 遍历玩家所有物品（主物品栏、副手、盔甲、Trinkets 及嵌套容器），对匹配项调用 {@code visitor}。 */
    public static void forEachMatchingItem(
            @Nullable Player player, Predicate<ItemStack> matcher, Consumer<ItemStack> visitor) {
        if (player == null) return;
        init();
        Predicate<ItemStack> visit = stack -> {
            if (matcher.test(stack)) visitor.accept(stack);
            return false;
        };
        walkPlayer(player, visit, (adapter, slot, stack) -> visit.test(stack));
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
        walkPlayer(player, count, (adapter, slot, stack) -> count.test(stack));
        return total[0];
    }

    /** 判断玩家身上（含所有装备饰品与嵌套背包）是否至少拥有 {@code requiredCount} 个满足 {@code matcher} 的物品。 */
    public static boolean hasMatchingItems(@Nullable Player player, Predicate<ItemStack> matcher, int requiredCount) {
        if (requiredCount <= 0) return true;
        return player != null && countMatchingItems(player, matcher, requiredCount) >= requiredCount;
    }

    /** 先校验总数足够再依次从直接槽位、穿戴式背包、Trinkets 与嵌套容器中消耗 {@code requiredCount} 个匹配物品。 */
    public static boolean consumeMatchingItems(
            @Nullable ServerPlayer player, Predicate<ItemStack> matcher, int requiredCount) {
        if (requiredCount <= 0) return true;
        if (player == null) return false;
        init();

        int[] extractable = {0};
        forEachDirectSlot(player, stack -> {
            if (!stack.isEmpty() && matcher.test(stack)) extractable[0] += stack.getCount();
            return extractable[0] >= requiredCount;
        });

        List<PlannedExtract> planned = null;
        if (extractable[0] < requiredCount) {
            List<PlannedExtract> collected = new ArrayList<>();
            walkPlayer(player, null, (adapter, slot, stack) -> {
                if (matcher.test(stack)) {
                    int take = Math.min(requiredCount - extractable[0], stack.getCount());
                    int sim = adapter.simulateExtract(slot, take);
                    if (sim > 0) {
                        collected.add(new PlannedExtract(adapter, slot, sim));
                        extractable[0] += sim;
                        if (extractable[0] >= requiredCount) return true;
                    }
                }
                return false;
            });
            planned = collected;
        }
        if (extractable[0] < requiredCount) return false;

        int[] remaining = {requiredCount};
        boolean[] directDirty = {false};
        forEachDirectSlot(player, stack -> {
            directDirty[0] |= shrinkDirectSlot(stack, matcher, remaining);
            return remaining[0] <= 0;
        });
        if (directDirty[0]) player.getInventory().setChanged();
        if (remaining[0] <= 0) return true;

        if (planned != null) {
            for (PlannedExtract extract : planned) {
                if (remaining[0] <= 0) break;
                ItemStack extracted = extract.adapter().extract(
                        extract.slot(), Math.min(remaining[0], extract.count()));
                if (!extracted.isEmpty()) {
                    remaining[0] -= extracted.getCount();
                }
            }
        }
        return remaining[0] <= 0;
    }

    private record PlannedExtract(SlotAdapter adapter, int slot, int count) {}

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
            Player player, @Nullable Predicate<ItemStack> directAction, AdapterSlotAction adapterAction) {
        Set<ItemStack> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Map<ItemStack, SlotAdapter> adapterCache = new IdentityHashMap<>();

        if (forEachDirectSlot(player, stack ->
                walkTopSlot(stack, adapterCache, visited, directAction, adapterAction))) return true;

        SlotAdapter tbStorage = resolvePlayerTravelersBackpack(player, visited);
        if (tbStorage != null && walkAdapter(tbStorage, FLAT_SCAN_DEPTH, adapterCache, visited, adapterAction)) return true;

        for (Container trinketInv : resolvePlayerTrinkets(player)) {
            if (walkAdapter(new ContainerAdapter(trinketInv), CONTAINER_SCAN_DEPTH, adapterCache, visited, adapterAction)) {
                return true;
            }
        }
        return false;
    }

    private static boolean walkTopSlot(
            ItemStack stack, Map<ItemStack, SlotAdapter> cache, Set<ItemStack> visited,
            @Nullable Predicate<ItemStack> directAction, AdapterSlotAction action) {
        if (stack.isEmpty()) return false;
        if (directAction != null && directAction.test(stack)) return true;
        return walkContainer(stack, CONTAINER_SCAN_DEPTH, cache, visited, action);
    }

    private static boolean walkContainer(
            ItemStack containerStack, int depth, Map<ItemStack, SlotAdapter> cache,
            Set<ItemStack> visited, AdapterSlotAction action) {
        if (containerStack.isEmpty() || depth <= 0 || !visited.add(containerStack)) return false;
        SlotAdapter adapter = resolveAdapter(containerStack, cache);
        return adapter != null && walkAdapter(adapter, depth - 1, cache, visited, action);
    }

    private static boolean walkAdapter(
            SlotAdapter adapter, int depth, Map<ItemStack, SlotAdapter> cache,
            Set<ItemStack> visited, AdapterSlotAction action) {
        int slots = adapter.size();
        for (int i = 0; i < slots; i++) {
            ItemStack stack = adapter.get(i);
            if (stack.isEmpty()) continue;
            if (action.visit(adapter, i, stack)) return true;
            if (depth > 0 && walkContainer(stack, depth, cache, visited, action)) return true;
        }
        return false;
    }

    @Nullable
    private static SlotAdapter resolveAdapter(ItemStack stack, Map<ItemStack, SlotAdapter> cache) {
        Item item = stack.getItem();
        if (sbBackpackItemClass != null && sbBackpackItemClass.isInstance(item)) {
            SlotAdapter cached = cache.get(stack);
            if (cached != null) return cached;
            SlotAdapter wrapped = resolveSophisticatedAdapter(stack);
            if (wrapped != null) {
                cache.put(stack, wrapped);
                return wrapped;
            }
        }
        if (tbBackpackItemClass != null && tbBackpackItemClass.isInstance(item)) {
            SlotAdapter cached = cache.get(stack);
            if (cached != null) return cached;
            SlotAdapter wrapped = resolveTravelersStackAdapter(stack);
            if (wrapped != null) {
                cache.put(stack, wrapped);
                return wrapped;
            }
        }
        if (item instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
            return new ShulkerBoxNbtAdapter(stack);
        }
        if (stack.getMaxStackSize() > 1) {
            NON_CONTAINER_ITEMS.add(item);
        }
        return null;
    }

    @Nullable
    private static SlotAdapter resolveSophisticatedAdapter(ItemStack stack) {
        if (sbFromStackMethod == null || sbGetInventoryHandlerMethod == null) return null;
        try {
            Object wrapper = sbFromStackMethod.invoke(null, stack);
            if (wrapper == null || wrapper == sbNoopInstance) return null;
            return wrapRawStorage(sbGetInventoryHandlerMethod.invoke(wrapper));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static SlotAdapter resolveTravelersStackAdapter(ItemStack stack) {
        if (tbFromStackMethod == null || tbGetStorageMethod == null) return null;
        try {
            Object wrapper = tbFromStackMethod.invoke(null, stack);
            if (wrapper == null) return null;
            return wrapRawStorage(tbGetStorageMethod.invoke(wrapper));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static SlotAdapter resolvePlayerTravelersBackpack(Player player, Set<ItemStack> visited) {
        if (tbGetStorageMethod == null) return null;
        try {
            Object wrapper = null;
            if (tbPlayerWrapperMethod != null) {
                wrapper = tbPlayerWrapperMethod.invoke(null, player);
            } else if (tbWearingBackpackMethod != null && tbFromStackMethod != null) {
                Object wearing = tbWearingBackpackMethod.invoke(null, player);
                if (wearing instanceof ItemStack wearingStack && !wearingStack.isEmpty()) {
                    visited.add(wearingStack);
                    wrapper = tbFromStackMethod.invoke(null, wearingStack);
                }
            }
            if (wrapper == null) return null;
            if (tbGetBackpackStackMethod != null
                    && tbGetBackpackStackMethod.invoke(wrapper) instanceof ItemStack tbStack
                    && !tbStack.isEmpty()) {
                visited.add(tbStack);
            }
            return wrapRawStorage(tbGetStorageMethod.invoke(wrapper));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static List<Container> resolvePlayerTrinkets(Player player) {
        if (trinketsGetComponentMethod == null || trinketsGetInventoryMethod == null) return List.of();
        try {
            Object optRaw = trinketsGetComponentMethod.invoke(null, player);
            Object component = optRaw instanceof Optional<?> opt ? opt.orElse(null) : optRaw;
            if (component == null) return List.of();
            if (!(trinketsGetInventoryMethod.invoke(component) instanceof Map<?, ?> groups)) return List.of();
            List<Container> containers = new ArrayList<>();
            for (Object slotsRaw : groups.values()) {
                if (slotsRaw instanceof Map<?, ?> slots) {
                    for (Object inv : slots.values()) {
                        if (inv instanceof Container container) containers.add(container);
                    }
                }
            }
            return containers;
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    @SuppressWarnings("unchecked")
    @Nullable
    private static SlotAdapter wrapRawStorage(@Nullable Object storage) {
        if (storage == null) return null;
        if (storage instanceof Container container) {
            return new ContainerAdapter(container);
        }
        if (storage instanceof SlottedStorage<?> slotted) {
            return new TransferStorageAdapter((SlottedStorage<ItemVariant>) slotted);
        }
        Class<?> cls = storage.getClass();
        Method sizeMethod = CompatReflect.optMethodAny(cls, new Class<?>[0], "getSlots", "getSlotCount");
        Method getMethod = CompatReflect.optMethod(cls, "getStackInSlot", int.class);
        if (sizeMethod == null || getMethod == null) return null;
        Method extractMethod = CompatReflect.optMethodAny(
                cls, new Class<?>[]{int.class, int.class, boolean.class}, "extractItem", "extractSlot");
        Method setMethod = CompatReflect.optMethod(cls, "setStackInSlot", int.class, ItemStack.class);
        return new ReflectiveHandlerAdapter(storage, sizeMethod, getMethod, extractMethod, setMethod);
    }

    private static final class ContainerAdapter implements SlotAdapter {
        private final Container container;

        private ContainerAdapter(Container container) {
            this.container = container;
        }

        @Override
        public int size() {
            return container.getContainerSize();
        }

        @Override
        public ItemStack get(int slot) {
            return container.getItem(slot);
        }

        @Override
        public int simulateExtract(int slot, int max) {
            ItemStack stack = container.getItem(slot);
            return stack.isEmpty() ? 0 : Math.min(max, stack.getCount());
        }

        @Override
        public ItemStack extract(int slot, int max) {
            ItemStack removed = container.removeItem(slot, max);
            if (!removed.isEmpty()) container.setChanged();
            return removed;
        }
    }

    private static final class TransferStorageAdapter implements SlotAdapter {
        private final SlottedStorage<ItemVariant> storage;

        private TransferStorageAdapter(SlottedStorage<ItemVariant> storage) {
            this.storage = storage;
        }

        @Override
        public int size() {
            return storage.getSlotCount();
        }

        @Override
        public ItemStack get(int slot) {
            SingleSlotStorage<ItemVariant> slotView = storage.getSlot(slot);
            if (slotView.isResourceBlank() || slotView.getAmount() <= 0) return ItemStack.EMPTY;
            return slotView.getResource().toStack((int) Math.min(Integer.MAX_VALUE, slotView.getAmount()));
        }

        @Override
        public int simulateExtract(int slot, int max) {
            SingleSlotStorage<ItemVariant> slotView = storage.getSlot(slot);
            if (slotView.isResourceBlank() || slotView.getAmount() <= 0) return 0;
            try (Transaction tx = Transaction.openOuter()) {
                return (int) slotView.extract(slotView.getResource(), max, tx);
            }
        }

        @Override
        public ItemStack extract(int slot, int max) {
            SingleSlotStorage<ItemVariant> slotView = storage.getSlot(slot);
            ItemVariant resource = slotView.getResource();
            if (resource.isBlank() || slotView.getAmount() <= 0) return ItemStack.EMPTY;
            try (Transaction tx = Transaction.openOuter()) {
                long extracted = slotView.extract(resource, max, tx);
                if (extracted > 0) {
                    tx.commit();
                    return resource.toStack((int) extracted);
                }
            }
            return ItemStack.EMPTY;
        }
    }

    private static final class ReflectiveHandlerAdapter implements SlotAdapter {
        private final Object handler;
        private final Method sizeMethod, getMethod;
        @Nullable private final Method extractMethod, setMethod;

        private ReflectiveHandlerAdapter(Object handler, Method sizeMethod, Method getMethod,
                                         @Nullable Method extractMethod, @Nullable Method setMethod) {
            this.handler = handler;
            this.sizeMethod = sizeMethod;
            this.getMethod = getMethod;
            this.extractMethod = extractMethod;
            this.setMethod = setMethod;
        }

        @Override
        public int size() {
            try {
                return sizeMethod.invoke(handler) instanceof Integer count ? count : 0;
            } catch (Throwable ignored) {
                return 0;
            }
        }

        @Override
        public ItemStack get(int slot) {
            try {
                return getMethod.invoke(handler, slot) instanceof ItemStack stack ? stack : ItemStack.EMPTY;
            } catch (Throwable ignored) {
                return ItemStack.EMPTY;
            }
        }

        @Override
        public int simulateExtract(int slot, int max) {
            try {
                if (extractMethod != null) {
                    Object res = extractMethod.invoke(handler, slot, max, true);
                    return res instanceof ItemStack stack ? stack.getCount() : 0;
                }
                if (setMethod != null) {
                    ItemStack stack = get(slot);
                    return stack.isEmpty() ? 0 : Math.min(max, stack.getCount());
                }
            } catch (Throwable ignored) {}
            return 0;
        }

        @Override
        public ItemStack extract(int slot, int max) {
            try {
                if (extractMethod != null) {
                    Object res = extractMethod.invoke(handler, slot, max, false);
                    return res instanceof ItemStack stack ? stack : ItemStack.EMPTY;
                }
                if (setMethod != null) {
                    ItemStack stack = get(slot);
                    if (stack.isEmpty()) return ItemStack.EMPTY;
                    ItemStack copy = stack.copy();
                    int take = Math.min(max, copy.getCount());
                    ItemStack taken = copy.split(take);
                    setMethod.invoke(handler, slot, copy);
                    return taken;
                }
            } catch (Throwable ignored) {}
            return ItemStack.EMPTY;
        }
    }

    /** 原版潜影盒 NBT（1.20.1 BlockEntityTag.Items）适配器。 */
    private static final class ShulkerBoxNbtAdapter implements SlotAdapter {
        private final ItemStack shulkerStack;

        private ShulkerBoxNbtAdapter(ItemStack shulkerStack) {
            this.shulkerStack = shulkerStack;
        }

        @Nullable
        private ListTag readItems() {
            CompoundTag blockEntityTag = shulkerStack.getTagElement("BlockEntityTag");
            if (blockEntityTag == null || !blockEntityTag.contains("Items", Tag.TAG_LIST)) return null;
            return blockEntityTag.getList("Items", Tag.TAG_COMPOUND);
        }

        @Override
        public int size() {
            ListTag list = readItems();
            return list != null ? list.size() : 0;
        }

        @Override
        public ItemStack get(int slot) {
            ListTag list = readItems();
            if (list == null || slot < 0 || slot >= list.size()) return ItemStack.EMPTY;
            return ItemStack.of(list.getCompound(slot));
        }

        @Override
        public int simulateExtract(int slot, int max) {
            ItemStack stack = get(slot);
            return stack.isEmpty() ? 0 : Math.min(max, stack.getCount());
        }

        @Override
        public ItemStack extract(int slot, int max) {
            CompoundTag blockEntityTag = shulkerStack.getTagElement("BlockEntityTag");
            if (blockEntityTag == null || !blockEntityTag.contains("Items", Tag.TAG_LIST)) return ItemStack.EMPTY;
            ListTag list = blockEntityTag.getList("Items", Tag.TAG_COMPOUND);
            if (slot < 0 || slot >= list.size()) return ItemStack.EMPTY;
            CompoundTag entry = list.getCompound(slot);
            byte slotIndex = entry.getByte("Slot");
            ItemStack stack = ItemStack.of(entry);
            if (stack.isEmpty()) return ItemStack.EMPTY;
            int take = Math.min(max, stack.getCount());
            ItemStack taken = stack.split(take);
            if (stack.isEmpty()) {
                list.remove(slot);
            } else {
                CompoundTag updated = new CompoundTag();
                updated.putByte("Slot", slotIndex);
                stack.save(updated);
                list.set(slot, updated);
            }
            blockEntityTag.put("Items", list);
            return taken;
        }
    }
}
