package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.network.AreaRecallPacket;
import com.whidte.trulybestfriends.network.BoundRecallGroup;
import com.whidte.trulybestfriends.network.NbtFileIO;
import com.whidte.trulybestfriends.network.PetDeathState;
import com.whidte.trulybestfriends.network.PetEntitySnapshot;
import com.whidte.trulybestfriends.network.PetIOUtil;
import com.whidte.trulybestfriends.network.PetTeamData;
import com.whidte.trulybestfriends.network.PetWarningPacket;
import com.whidte.trulybestfriends.network.RecallPetPacket;
import com.whidte.trulybestfriends.network.RequestPetDataPacket;
import com.whidte.trulybestfriends.network.TeleportPetToPlayerPacket;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * ModularGolems（傀儡装配）可选兼容层（Forge 1.20.1）。
 * 所有对 ModularGolems 的引用均通过反射完成，纯 NBT 工具方法可在裸 JVM 测试中安全调用。
 */
public final class ModularGolemsCompat {
    private static final String MOD_ID = "modulargolems";
    private static final String MG = "dev.xkmc.modulargolems.";

    /** 标记该傀儡当前已被“空手右键”或其它方式收回为实体物品，不在 TBF 收容空间内。 */
    public static final String ITEM_FORM_TAG = "TBF_ItemForm";
    /** 标记该傀儡因回收升级死亡被存入 TBF 空间，允许绕过 noReviveWhitelist 在宠物标签页复活。 */
    public static final String RECYCLE_REVIVABLE_TAG = "TBF_RecycleRevivable";

    private static volatile boolean initialized;
    private static boolean loaded;

    private static Class<?> abstractGolemClass, dogGolemClass, metalGolemClass,
            golemHolderClass, simpleFlagModifierClass;
    private static Method getGuardPosMethod, canWandModifyMethod,
            untrackMethod, getAsStackMethod, transportAddGolemToPlayerMethod,
            checkRideMethod, hasGolemSaddleMethod,
            holderSetEntityMethod, holderGetHealthMethod, holderSetHealthMethod,
            holderSummonMethod, transportSummonFromPlayerMethod,
            configCardGetFilterMethod, configCardGetStackFilterMethod, modifierGetDescriptionIdMethod;
    private static MethodHandle defaultReturnToInventoryHandle;
    private static Field recordedPositionField, recordedGuardPosField, simpleFlagField;
    private static Object statusRetrieved, statusOtherRetrieved;
    private static String holderKeyEntity = "golem_entity";

    private static final ThreadLocal<Boolean> INTERNAL_SUMMON_GUARD = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Map<UUID, VirtualHolderEntry> VIRTUAL_HOLDERS = new ConcurrentHashMap<>();
    private static final Map<UUID, List<AreaRecallPacket.RecalledPet>> PENDING_RECALL_MESSAGES = new HashMap<>();

    private ModularGolemsCompat() {}

    private static Class<?> cls(String suffix) throws ClassNotFoundException {
        return Class.forName(MG + suffix);
    }

    @Nullable
    private static Class<?> optCls(String suffix) {
        try {
            return cls(suffix);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Method optMethod(@Nullable Class<?> owner, String name, Class<?>... params) {
        if (owner == null) return null;
        try {
            return owner.getMethod(name, params);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Field optDeclaredField(@Nullable Class<?> owner, String name) {
        if (owner == null) return null;
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void init() {
        if (initialized) return;
        synchronized (ModularGolemsCompat.class) {
            if (initialized) return;
            initialized = true;
            try {
                if (ModList.get() == null || !ModList.get().isLoaded(MOD_ID)) return;
            } catch (Throwable ignored) {
                return;
            }
            try {
                abstractGolemClass = cls("content.entity.common.AbstractGolemEntity");
                golemHolderClass = cls("content.item.golem.GolemHolder");
            } catch (Throwable e) {
                loaded = false;
                trulybestfriends.LOGGER.warn("ModularGolemsCompat: failed to initialize core classes: {}", e.toString());
                return;
            }

            dogGolemClass = optCls("content.entity.dog.DogGolemEntity");
            metalGolemClass = optCls("content.entity.metalgolem.MetalGolemEntity");
            simpleFlagModifierClass = optCls("content.modifier.base.SimpleFlagModifier");

            getGuardPosMethod = optMethod(abstractGolemClass, "getGuardPos");
            canWandModifyMethod = optMethod(abstractGolemClass, "canWandModify", Player.class);
            if (canWandModifyMethod == null) {
                canWandModifyMethod = optMethod(abstractGolemClass, "canModify", Player.class);
            }
            checkRideMethod = optMethod(abstractGolemClass, "checkRide", LivingEntity.class);
            hasGolemSaddleMethod = optMethod(metalGolemClass, "hasGolemSaddle");
            if (hasGolemSaddleMethod == null) {
                hasGolemSaddleMethod = optMethod(metalGolemClass, "hasShoulderSaddle");
            }

            try {
                Class<?> statusClass = cls("content.capability.GolemTracker$Status");
                statusRetrieved = Enum.valueOf(statusClass.asSubclass(Enum.class), "RETRIEVED");
                statusOtherRetrieved = Enum.valueOf(statusClass.asSubclass(Enum.class), "OTHER_RETRIEVED");
                untrackMethod = optMethod(abstractGolemClass, "untrack", statusClass, Entity.class);
            } catch (Throwable ignored) {
            }
            getAsStackMethod = optMethod(abstractGolemClass, "getAsStack");
            try {
                Class<?> trackerImplClass = cls("content.entity.impl.GolemTrackerImpl");
                defaultReturnToInventoryHandle = MethodHandles.privateLookupIn(trackerImplClass, MethodHandles.lookup())
                        .findSpecial(trackerImplClass, "returnToInventory", MethodType.methodType(void.class), trackerImplClass);
            } catch (Throwable ignored) {
                defaultReturnToInventoryHandle = null;
            }

            recordedPositionField = optDeclaredField(abstractGolemClass, "recordedPosition");
            recordedGuardPosField = optDeclaredField(abstractGolemClass, "recordedGuardPos");
            simpleFlagField = optDeclaredField(simpleFlagModifierClass, "flag");
            modifierGetDescriptionIdMethod = optMethod(simpleFlagModifierClass, "getDescriptionId");

            holderSetEntityMethod = optMethod(golemHolderClass, "setEntity", abstractGolemClass);
            holderGetHealthMethod = optMethod(golemHolderClass, "getHealth", ItemStack.class);
            holderSetHealthMethod = optMethod(golemHolderClass, "setHealth", ItemStack.class, float.class);
            holderSummonMethod = optMethod(
                    golemHolderClass, "summon", ItemStack.class, Level.class, Vec3.class, Player.class, Consumer.class);
            try {
                if (golemHolderClass.getField("KEY_ENTITY").get(null) instanceof String s && !s.isEmpty()) {
                    holderKeyEntity = s;
                }
            } catch (Throwable ignored) {
            }

            Class<?> configCardClass = optCls("content.item.card.ConfigCard");
            configCardGetFilterMethod = optMethod(configCardClass, "getFilter", Player.class);
            configCardGetStackFilterMethod = optMethod(configCardClass, "getStackFilter", Player.class);

            Class<?> transportClass = optCls("content.item.wand.GolemTransportHandler");
            transportSummonFromPlayerMethod = optMethod(transportClass, "summonGolemFromPlayer", ServerPlayer.class, Predicate.class);
            if (transportClass != null) {
                for (Method m : transportClass.getMethods()) {
                    if ("addGolemToPlayer".equals(m.getName()) && m.getParameterCount() == 3) {
                        transportAddGolemToPlayerMethod = m;
                        break;
                    }
                }
            }

            loaded = true;
            trulybestfriends.LOGGER.info("ModularGolemsCompat: ModularGolems detected, compatibility enabled.");
        }
    }

    public static boolean isLoaded() {
        init();
        return loaded;
    }

    public static boolean isItemForm(@Nullable CompoundTag nbt) {
        return nbt != null && nbt.getBoolean(ITEM_FORM_TAG);
    }

    public static boolean isRecycleRevivable(@Nullable CompoundTag nbt) {
        return nbt != null && nbt.getBoolean(RECYCLE_REVIVABLE_TAG);
    }

    public static boolean isGolemEntity(@Nullable Entity entity) {
        return entity != null && isLoaded() && abstractGolemClass.isInstance(entity);
    }

    public static boolean isGolemTypeKey(@Nullable String entityTypeKey) {
        return entityTypeKey != null && entityTypeKey.startsWith(MOD_ID + ":");
    }

    public static boolean isGolemSnapshot(CompoundTag nbt) {
        return isGolemTypeKey(nbt.getString("EntityType")) || isGolemTypeKey(nbt.getString("id"));
    }

    private static boolean isBoundForCompat(@Nullable ServerLevel level, @Nullable UUID petUuid) {
        if (petUuid == null) return false;
        if (level != null && trulybestfriends.isPetUUIDBlacklisted(level, petUuid)) return false;
        return !Config.performanceMode || trulybestfriends.isTrackedPet(petUuid);
    }

    /** 同步修正快照中的根 Health 与 ModularGolems {@code auto-serial.guardedData} 血量字段。 */
    public static void syncSnapshotHealth(CompoundTag nbt, float health) {
        if (nbt == null) return;
        nbt.putFloat("Health", health);
        if (!nbt.contains("auto-serial", Tag.TAG_COMPOUND)) return;
        CompoundTag autoSerial = nbt.getCompound("auto-serial");
        if (!autoSerial.contains("guardedData", Tag.TAG_COMPOUND)) return;
        CompoundTag guardedData = autoSerial.getCompound("guardedData");
        guardedData.putFloat("amount", health);
        if (guardedData.contains("baseline") && guardedData.getFloat("baseline") > health) {
            guardedData.putFloat("baseline", health);
        }
    }

    /** 在调用 {@code discard()} 前将傀儡在 ModularGolems 追踪器标记为已收回，避免误报强制移除。 */
    public static void prepareForDiscard(@Nullable Entity entity, @Nullable LivingEntity cause) {
        if (!isGolemEntity(entity) || !(entity.level() instanceof ServerLevel level)) return;
        if (!isBoundForCompat(level, entity.getUUID())) return;
        try {
            if (recordedPositionField != null) recordedPositionField.set(entity, entity.position());
            if (getGuardPosMethod != null && recordedGuardPosField != null) {
                Object guardPos = getGuardPosMethod.invoke(entity);
                if (guardPos instanceof BlockPos) recordedGuardPosField.set(entity, guardPos);
            }
            if (untrackMethod != null && statusRetrieved != null && statusOtherRetrieved != null) {
                Object status = (cause == null || cause.getUUID().equals(getOwnerUUID(entity)))
                        ? statusRetrieved : statusOtherRetrieved;
                untrackMethod.invoke(entity, status, cause);
            }
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("ModularGolemsCompat.prepareForDiscard failed: {}", e.toString());
        }
    }

    /** 拦截回收手杖 / 全能手杖回收模式，返回 TRUE=已收回、FALSE=校验失败、null=回退原版。 */
    @Nullable
    public static Boolean tryRetrieveWithWand(Level level, Player user, LivingEntity golem) {
        if (!isGolemEntity(golem) || user == null) return null;
        try {
            if (golem.isRemoved()) return Boolean.FALSE;
            Predicate<Object> filter = getEntityConfigFilter(user);
            if (filter != null && !filter.test(golem)) return Boolean.FALSE;
            if (canWandModifyMethod != null && !(boolean) canWandModifyMethod.invoke(golem, user)) return Boolean.FALSE;
            if (!(user instanceof ServerPlayer sp)) return Boolean.TRUE;
            if (!sp.getUUID().equals(getOwnerUUID(golem))) return null;
            ServerLevel golemLevel = golem.level() instanceof ServerLevel sl ? sl : sp.serverLevel();
            if (!isBoundForCompat(golemLevel, golem.getUUID())) return null;

            List<LivingEntity> targets = collectRideGroupTargets(golem, sp.getUUID());
            if (targets.size() > 1) {
                for (LivingEntity member : targets) recallSingleGolemToTbf(sp, member);
                return Boolean.TRUE;
            }
            return recallSingleGolemToTbf(sp, golem) ? Boolean.TRUE : null;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.warn("ModularGolemsCompat.tryRetrieveWithWand failed: {}", e.toString());
            return null;
        }
    }

    private static List<LivingEntity> collectRideGroupTargets(LivingEntity root, UUID expectedOwner) {
        if (!canCarryRiders(root)) return List.of(root);
        List<LivingEntity> riders = new ArrayList<>();
        collectGolemRiders(root, riders);
        if (riders.isEmpty()) return List.of(root);
        List<LivingEntity> boundTargets = new ArrayList<>();
        for (LivingEntity rider : riders) {
            if (!expectedOwner.equals(getOwnerUUID(rider))) return List.of(root);
            ServerLevel riderLevel = rider.level() instanceof ServerLevel sl ? sl
                    : (root.level() instanceof ServerLevel rsl ? rsl : null);
            if (isBoundForCompat(riderLevel, rider.getUUID())) boundTargets.add(rider);
        }
        boundTargets.add(root);
        return boundTargets;
    }

    private static boolean canCarryRiders(LivingEntity golem) {
        if (dogGolemClass != null && dogGolemClass.isInstance(golem)) return true;
        if (metalGolemClass != null && metalGolemClass.isInstance(golem) && hasGolemSaddleMethod != null) {
            try {
                return (boolean) hasGolemSaddleMethod.invoke(golem);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static void collectGolemRiders(LivingEntity mount, List<LivingEntity> out) {
        for (Entity passenger : mount.getPassengers()) {
            if (passenger != mount && abstractGolemClass.isInstance(passenger) && passenger instanceof LivingEntity rider) {
                collectGolemRiders(rider, out);
                out.add(rider);
            }
        }
    }

    private static boolean recallSingleGolemToTbf(ServerPlayer player, LivingEntity golem) {
        ServerLevel golemLevel = (ServerLevel) golem.level();
        UUID petUuid = golem.getUUID();
        if (!trulybestfriends.isTrackedPet(petUuid)) {
            if (Config.performanceMode || trulybestfriends.isPetUUIDBlacklisted(golemLevel, petUuid)
                    || trulybestfriends.tryLoadPet(golem, golemLevel) != trulybestfriends.LoadResult.OK) {
                return false;
            }
        }
        golem.ejectPassengers();
        golem.stopRiding();
        prepareForDiscard(golem, player);
        if (!RecallPetPacket.savePetToDisk(player.getUUID(), golem, golemLevel)) return false;
        golemLevel.broadcastEntityEvent(golem, EntityEvent.POOF);
        golem.playSound(SoundEvents.ENDERMAN_TELEPORT, 0.5f, 1.0f);
        queueRecallMessage(player.getUUID(), golem);
        golem.discard();
        finishClientSync(player, petUuid);
        return true;
    }

    /** 召唤手杖 / 全能手杖从 TBF 收容空间放出傀儡（按选定队伍槽位 -> TBF 优先级升序）。 */
    public static void summonRecalledGolemsForWand(ServerPlayer player, Predicate<ItemStack> use) {
        if (Boolean.TRUE.equals(INTERNAL_SUMMON_GUARD.get()) || !isLoaded() || player == null || use == null) return;
        ServerLevel level = player.serverLevel();
        List<SummonCandidate> candidates = collectSortedSummonCandidates(player);
        if (candidates.isEmpty()) return;

        Predicate<Object> entityFilter = getEntityConfigFilter(player);
        for (SummonCandidate c : candidates) {
            CompoundTag backup = c.nbt.copy();
            ItemStack virtualStack = buildVirtualHolderStack(c.nbt, c.petUuid, level, player.getUUID(), entityFilter);
            if (virtualStack == null || virtualStack.isEmpty()) continue;
            if (!writeReleasedState(c.file, c.nbt, level, c.petUuid, "wand summon")) continue;

            boolean stop;
            try {
                stop = use.test(virtualStack);
            } catch (Throwable t) {
                rollbackRecalled(c.file, backup, level, c.petUuid);
                trulybestfriends.LOGGER.warn("ModularGolemsCompat.summonRecalledGolemsForWand error: {}", t.toString());
                continue;
            }
            if (virtualStack.isEmpty()) {
                finishClientSync(player, c.petUuid);
                if (stop) break;
            } else {
                rollbackRecalled(c.file, backup, level, c.petUuid);
            }
        }
    }

    /** 1.20.1 对着可骑乘傀儡右键召唤手杖时的兜底：从 TBF 收容空间放出第一只可骑乘到 {@code mount} 上的傀儡。 */
    public static boolean tryMountRecalledGolem(ServerPlayer sp, Level level, Player user, LivingEntity mount) {
        if (!isLoaded() || holderSummonMethod == null || checkRideMethod == null
                || sp == null || mount == null || !(level instanceof ServerLevel serverLevel)) return false;
        List<SummonCandidate> candidates = collectSortedSummonCandidates(sp);
        if (candidates.isEmpty()) return false;

        Predicate<ItemStack> stackFilter = getStackConfigFilter(sp);
        Predicate<Object> entityFilter = getEntityConfigFilter(sp);
        for (SummonCandidate c : candidates) {
            CompoundTag backup = c.nbt.copy();
            ItemStack virtualStack = buildVirtualHolderStack(c.nbt, c.petUuid, serverLevel, sp.getUUID(), entityFilter);
            if (virtualStack == null || virtualStack.isEmpty()) continue;
            if (stackFilter != null && !stackFilter.test(virtualStack)) continue;
            if (!writeReleasedState(c.file, c.nbt, serverLevel, c.petUuid, "mount summon")) continue;

            boolean[] placed = {false};
            LivingEntity[] spawned = {null};
            try {
                Consumer<Object> callback = raw -> {
                    if (raw instanceof LivingEntity living) {
                        spawned[0] = living;
                        try {
                            checkRideMethod.invoke(living, mount);
                            placed[0] = living.getVehicle() == mount;
                        } catch (Throwable ignored) {
                        }
                    }
                };
                holderSummonMethod.invoke(virtualStack.getItem(), virtualStack, level, mount.position(), user, callback);
            } catch (Throwable t) {
                trulybestfriends.LOGGER.warn("ModularGolemsCompat.tryMountRecalledGolem error: {}", t.toString());
            }
            if (placed[0]) {
                finishClientSync(sp, c.petUuid);
                return true;
            }
            if (spawned[0] != null && spawned[0].isAlive()) {
                prepareForDiscard(spawned[0], user);
                spawned[0].discard();
            }
            rollbackRecalled(c.file, backup, serverLevel, c.petUuid);
        }
        return false;
    }

    private static List<SummonCandidate> collectSortedSummonCandidates(ServerPlayer player) {
        trulybestfriends.flushPendingPetSaves(player.getUUID());
        Path ownerDir = PetIOUtil.getOwnerDir(player);
        File[] files = listPetFiles(ownerDir);
        if (files == null || files.length == 0) return List.of();

        Map<UUID, Integer> teamSlotOrder = readSelectedTeamOrder(ownerDir);
        List<SummonCandidate> candidates = new ArrayList<>();
        ServerLevel level = player.serverLevel();
        for (File file : files) {
            UUID petUuid = parseUuid(file);
            if (!isBoundForCompat(level, petUuid)) continue;
            CompoundTag nbt;
            try {
                nbt = NbtFileIO.readCompressed(file);
            } catch (IOException ignored) {
                continue;
            }
            if (!nbt.getBoolean("Recalled") || PetDeathState.isDeadSnapshot(nbt)
                    || isItemForm(nbt) || !isGolemSnapshot(nbt)) continue;
            candidates.add(new SummonCandidate(petUuid, file, nbt,
                    teamSlotOrder.getOrDefault(petUuid, Integer.MAX_VALUE),
                    PetIOUtil.priorityFrom(nbt), PetIOUtil.registeredAtFrom(nbt)));
        }
        candidates.sort(Comparator.comparingInt((SummonCandidate c) -> c.teamSlot)
                .thenComparingInt(c -> c.priority)
                .thenComparingLong(c -> c.registeredAt)
                .thenComparing(c -> c.petUuid));
        return candidates;
    }

    /** 傀儡被转化为物理物品时保留 TBF 记录并标记 {@link #ITEM_FORM_TAG}。 */
    public static void onGolemConvertedToItem(LivingEntity golem, @Nullable LivingEntity actor) {
        if (!isGolemEntity(golem) || !(golem.level() instanceof ServerLevel level)) return;
        UUID petUuid = golem.getUUID();
        if (!trulybestfriends.isTrackedPet(petUuid) || trulybestfriends.isPetUUIDBlacklisted(level, petUuid)) return;
        UUID ownerUuid = trulybestfriends.getCompatOwnerUUID(golem);
        if (ownerUuid == null) return;

        try {
            trulybestfriends.flushPendingPetSaves(ownerUuid);
            Path ownerDir = PetIOUtil.getOwnerDir(level, ownerUuid);
            Files.createDirectories(ownerDir);
            File nbtFile = ownerDir.resolve(petUuid + ".nbt").toFile();
            CompoundTag nbt = PetEntitySnapshot.capture(golem, ownerUuid, level);
            nbt.putBoolean(ITEM_FORM_TAG, true);
            nbt.remove(RECYCLE_REVIVABLE_TAG);
            nbt.remove("Recalled");
            PetIOUtil.writePetSnapshot(nbtFile, nbt, false);
            trulybestfriends.updatePetRecalledState(level, petUuid, false);
            finishClientSync(level.getServer().getPlayerList().getPlayer(ownerUuid), petUuid);
        } catch (IOException | RuntimeException e) {
            trulybestfriends.LOGGER.error("Failed to mark item-form golem {}: {}", petUuid, e.getMessage());
        }
    }

    /** 当物品形态或回收复活傀儡重新加入世界时清除临时状态标记并同步客户端。 */
    public static void onGolemJoinedLevel(Entity entity, UUID ownerUuid, ServerLevel level) {
        if (!isGolemEntity(entity) || ownerUuid == null) return;
        UUID petUuid = entity.getUUID();
        invalidateCache(petUuid);
        File nbtFile = PetIOUtil.getOwnerDir(level, ownerUuid).resolve(petUuid + ".nbt").toFile();
        if (!nbtFile.exists()) return;
        try {
            CompoundTag stored = NbtFileIO.readCompressed(nbtFile);
            if (isItemForm(stored) || isRecycleRevivable(stored)) {
                writeReleasedState(nbtFile, stored, level, petUuid, "clear joined flags");
                finishClientSync(level.getServer().getPlayerList().getPlayer(ownerUuid), petUuid);
            }
        } catch (IOException ignored) {
        }
    }

    /** 拦截回收升级的 {@code returnToInventory()}：主人在线时跨维度转为物品发还，离线则封存进 TBF 空间。 */
    public static boolean tryHandleRecycleDeath(Object golemObj) {
        if (!isLoaded() || !(golemObj instanceof LivingEntity golem)) return false;
        try {
            if (!(golem.level() instanceof ServerLevel level) || !isBoundForCompat(level, golem.getUUID())) return false;
            UUID ownerUuid = getOwnerUUID(golem);
            if (ownerUuid == null || !trulybestfriends.isKnownPlayer(level.getServer(), ownerUuid)) return false;

            ServerPlayer onlineOwner = level.getServer().getPlayerList().getPlayer(ownerUuid);
            if (onlineOwner != null && onlineOwner.isAlive() && getAsStackMethod != null) {
                golem.unRide();
                if (getAsStackMethod.invoke(golem) instanceof ItemStack stack && !stack.isEmpty()) {
                    onGolemConvertedToItem(golem, onlineOwner);
                    giveHolderStackToPlayer(onlineOwner, stack);
                    golem.discard();
                    finishClientSync(onlineOwner, golem.getUUID());
                    return true;
                }
            }

            if (trulybestfriends.tryStoreRecycledGolem(golem, ownerUuid, level)) {
                invalidateCache(golem.getUUID());
                queueRecallMessage(ownerUuid, golem);
                return true;
            }
        } catch (Throwable e) {
            trulybestfriends.LOGGER.warn("ModularGolemsCompat.tryHandleRecycleDeath failed: {}", e.toString());
        }
        return false;
    }

    /** TBF 无法接管回收时回退执行 ModularGolems 原版 {@code returnToInventory()}。 */
    public static void fallbackReturnToInventory(Object golemObj) {
        if (!isLoaded() || golemObj == null) return;
        if (defaultReturnToInventoryHandle != null) {
            try {
                defaultReturnToInventoryHandle.invoke(golemObj);
                return;
            } catch (Throwable e) {
                trulybestfriends.LOGGER.warn("ModularGolemsCompat.fallbackReturnToInventory MethodHandle invoke failed: {}", e.toString());
            }
        }
        if (golemObj instanceof LivingEntity golem && getAsStackMethod != null) {
            try {
                golem.unRide();
                if (getAsStackMethod.invoke(golem) instanceof ItemStack stack && !stack.isEmpty()) {
                    if (golem instanceof OwnableEntity ownable && transportAddGolemToPlayerMethod != null
                            && ownable.getOwner() instanceof ServerPlayer sp && sp.isAlive()) {
                        transportAddGolemToPlayerMethod.invoke(null, sp, stack, golem);
                        return;
                    }
                    golem.spawnAtLocation(stack);
                }
            } catch (Throwable e) {
                trulybestfriends.LOGGER.warn("ModularGolemsCompat.fallbackReturnToInventory fallback drop failed: {}", e.toString());
            }
        }
    }

    /** 将回收升级词条在工具提示中的描述替换为本模组兼容说明。 */
    @Nullable
    public static List<MutableComponent> overrideRecycleModifierDetail(Object simpleFlagModifier) {
        if (!isLoaded() || simpleFlagModifier == null || simpleFlagModifierClass == null) return null;
        try {
            if (!simpleFlagModifierClass.isInstance(simpleFlagModifier)) return null;
            Object flag = simpleFlagField != null ? simpleFlagField.get(simpleFlagModifier) : null;
            boolean isRecycle = flag != null && "RECYCLE".equals(flag.toString());
            if (!isRecycle && modifierGetDescriptionIdMethod != null) {
                String descId = (String) modifierGetDescriptionIdMethod.invoke(simpleFlagModifier);
                isRecycle = descId != null && descId.endsWith(".recycle");
            }
            return isRecycle
                    ? List.of(Component.translatable("trulybestfriends.compat.modulargolems.recycle.desc")
                            .withStyle(ChatFormatting.GREEN))
                    : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 每 20 tick 为在线玩家收容空间内的傀儡执行一次虚拟 {@code GolemHolder#inventoryTick}。 */
    public static void tickRecalledGolems(MinecraftServer server) {
        if (!isLoaded() || server == null) return;
        flushPendingRecallMessages(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isAlive() && player.tickCount % 20 == 0) {
                tickPlayerRecalledGolems(player);
            }
        }
    }

    private static void tickPlayerRecalledGolems(ServerPlayer player) {
        if (holderGetHealthMethod == null || holderSetHealthMethod == null) return;
        File[] files = listPetFiles(PetIOUtil.getOwnerDir(player));
        if (files == null || files.length == 0) return;

        ServerLevel level = player.serverLevel();
        for (File file : files) {
            UUID petUuid = parseUuid(file);
            if (!isBoundForCompat(level, petUuid)) continue;
            if (PetIOUtil.findEntity(player.server, petUuid) != null) {
                invalidateCache(petUuid);
                continue;
            }
            CompoundTag stored;
            try {
                stored = NbtFileIO.readCompressed(file);
            } catch (IOException ignored) {
                continue;
            }
            if (!stored.getBoolean("Recalled") || PetDeathState.isDeadSnapshot(stored)
                    || isItemForm(stored) || !isGolemSnapshot(stored)) continue;

            try {
                ItemStack virtualStack = getOrCreateVirtualHolder(petUuid, player.getUUID(), stored, level);
                if (virtualStack == null || virtualStack.isEmpty()) continue;

                float storedHealth = PetIOUtil.healthFrom(stored);
                holderSetHealthMethod.invoke(null, virtualStack, storedHealth);
                float before = (float) holderGetHealthMethod.invoke(null, virtualStack);
                virtualStack.getItem().inventoryTick(virtualStack, level, player, 0, false);
                float after = (float) holderGetHealthMethod.invoke(null, virtualStack);
                if (after > before && after > storedHealth) {
                    syncSnapshotHealth(stored, after);
                    PetIOUtil.writePetState(file, stored, level, petUuid);
                    RequestPetDataPacket.syncStoredPetToPlayer(player, petUuid);
                }
            } catch (Throwable e) {
                trulybestfriends.LOGGER.debug("ModularGolemsCompat.tickPlayerRecalledGolems failed for {}: {}",
                        petUuid, e.toString());
            }
        }
    }

    public static void invalidateCache(@Nullable UUID petUuid) {
        if (petUuid != null) VIRTUAL_HOLDERS.remove(petUuid);
    }

    public static void clearCaches() {
        VIRTUAL_HOLDERS.clear();
        PlayerInventoryScanner.clearCaches();
        synchronized (PENDING_RECALL_MESSAGES) {
            PENDING_RECALL_MESSAGES.clear();
        }
    }

    /** 为客户端队伍槽位悬停提示构建 {@code GolemHolder} 物品栈。 */
    public static ItemStack buildClientTooltipStack(@Nullable LivingEntity previewEntity, @Nullable CompoundTag nbt) {
        if (!isGolemEntity(previewEntity) || holderSetEntityMethod == null) return ItemStack.EMPTY;
        try {
            ItemStack stack = (ItemStack) holderSetEntityMethod.invoke(null, previewEntity);
            if (stack == null || stack.isEmpty()) return ItemStack.EMPTY;
            if (holderSetHealthMethod != null && nbt != null && nbt.contains("Health")) {
                holderSetHealthMethod.invoke(null, stack, Math.max(0.0F, nbt.getFloat("Health")));
            }
            return stack;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("ModularGolemsCompat.buildClientTooltipStack failed: {}", e.toString());
            return ItemStack.EMPTY;
        }
    }

    private static void queueRecallMessage(UUID ownerUuid, LivingEntity golem) {
        if (ownerUuid == null || golem == null) return;
        UUID petUuid = golem.getUUID();
        Component petName = golem.getDisplayName().copy();
        synchronized (PENDING_RECALL_MESSAGES) {
            List<AreaRecallPacket.RecalledPet> list =
                    PENDING_RECALL_MESSAGES.computeIfAbsent(ownerUuid, k -> new ArrayList<>());
            if (list.stream().noneMatch(e -> e.uuid().equals(petUuid))) {
                list.add(new AreaRecallPacket.RecalledPet(petUuid, petName));
            }
        }
    }

    private static void flushPendingRecallMessages(MinecraftServer server) {
        Map<UUID, List<AreaRecallPacket.RecalledPet>> snapshot;
        synchronized (PENDING_RECALL_MESSAGES) {
            if (PENDING_RECALL_MESSAGES.isEmpty()) return;
            snapshot = new HashMap<>(PENDING_RECALL_MESSAGES);
            PENDING_RECALL_MESSAGES.clear();
        }
        for (var entry : snapshot.entrySet()) {
            List<AreaRecallPacket.RecalledPet> recalled = entry.getValue();
            if (recalled == null || recalled.isEmpty()) continue;
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (owner != null) owner.sendSystemMessage(AreaRecallPacket.recallMessage(recalled));
        }
    }

    @Nullable
    private static ItemStack getOrCreateVirtualHolder(UUID petUuid, UUID ownerUuid,
                                                      CompoundTag snapshot, ServerLevel level) {
        VirtualHolderEntry cached = VIRTUAL_HOLDERS.get(petUuid);
        float maxHealth = PetIOUtil.maxHealthFrom(snapshot);
        if (cached != null && cached.ownerUuid.equals(ownerUuid)
                && Float.compare(cached.maxHealth, maxHealth) == 0) {
            return cached.stack;
        }
        ItemStack created = buildVirtualHolderStack(snapshot, petUuid, level, ownerUuid, null);
        if (created != null && !created.isEmpty()) {
            VIRTUAL_HOLDERS.put(petUuid, new VirtualHolderEntry(ownerUuid, maxHealth, created));
        }
        return created;
    }

    @Nullable
    private static ItemStack buildVirtualHolderStack(CompoundTag snapshot, UUID petUuid,
                                                     ServerLevel level, UUID ownerUuid,
                                                     @Nullable Predicate<Object> entityFilter) {
        if (holderSetEntityMethod == null) return null;
        try {
            CompoundTag restoreTag = stripStateFlags(snapshot);
            PetDeathState.clear(restoreTag);
            Entity entity = PetEntitySnapshot.restore(restoreTag, petUuid, level, ownerUuid);
            if (!isGolemEntity(entity)) return null;
            TeleportPetToPlayerPacket.restoreChestInventory(entity, restoreTag);
            if (entityFilter != null && !entityFilter.test(entity)) return null;
            ItemStack stack = (ItemStack) holderSetEntityMethod.invoke(null, entity);
            if (holderSetHealthMethod != null && stack != null && !stack.isEmpty()) {
                holderSetHealthMethod.invoke(null, stack, PetIOUtil.healthFrom(snapshot));
            }
            return stack;
        } catch (Throwable e) {
            trulybestfriends.LOGGER.debug("Failed to build virtual GolemHolder for {}: {}", petUuid, e.toString());
            return null;
        }
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private static Predicate<Object> getEntityConfigFilter(Player player) {
        if (configCardGetFilterMethod == null) return null;
        try {
            return (Predicate<Object>) configCardGetFilterMethod.invoke(null, player);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private static Predicate<ItemStack> getStackConfigFilter(Player player) {
        if (configCardGetStackFilterMethod == null) return null;
        try {
            return (Predicate<ItemStack>) configCardGetStackFilterMethod.invoke(null, player);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Map<UUID, Integer> readSelectedTeamOrder(Path ownerDir) {
        Map<UUID, Integer> order = new HashMap<>();
        try {
            CompoundTag data = PetTeamData.teamData(ownerDir);
            String color = data.getString("SelectedTeam");
            if (!PetTeamData.TEAM_COLORS.contains(color)) color = PetTeamData.TEAM_COLORS.get(0);
            List<UUID> members = PetTeamData.memberUuids(data, color);
            for (int i = 0; i < members.size(); i++) order.putIfAbsent(members.get(i), i);
        } catch (Exception ignored) {
        }
        return order;
    }

    /** 释放收容中的傀儡时优先走原生 {@code GolemHolder#summon(...)}，失败则交由 TBF 原逻辑兜底。 */
    public static boolean trySummonRecalledGolemFromSnapshot(
            CompoundTag nbt, UUID petUuid, ServerPlayer player, ServerLevel level, UUID ownerHint) {
        if (!isLoaded() || holderSummonMethod == null || nbt == null || player == null || level == null) return false;
        if (!isGolemSnapshot(nbt) || !isBoundForCompat(level, petUuid)) return false;
        ItemStack virtualStack = buildVirtualHolderStack(nbt, petUuid, level, ownerHint, null);
        if (virtualStack == null || virtualStack.isEmpty()) return false;
        try {
            if ((boolean) holderSummonMethod.invoke(
                    virtualStack.getItem(), virtualStack, level, player.position(), player, null)) {
                finishClientSync(player, petUuid);
                return true;
            }
        } catch (Throwable e) {
            trulybestfriends.LOGGER.warn("ModularGolemsCompat.trySummonRecalledGolemFromSnapshot failed for {}: {}",
                    petUuid, e.toString());
        }
        return false;
    }

    /** 将处于 TBF 收容空间的已收回傀儡转为 {@code GolemHolder} 物品放进玩家原版物品栏（满则掉落在脚下）。 */
    public static boolean convertRecalledGolemToItem(@Nullable ServerPlayer player, @Nullable UUID petUuid) {
        if (!isLoaded() || player == null || petUuid == null) return false;
        ServerLevel level = player.serverLevel();
        if (!isBoundForCompat(level, petUuid)) return false;

        trulybestfriends.flushPendingPetSaves(player.getUUID());
        File nbtFile = PetIOUtil.getOwnerDir(player).resolve(petUuid + ".nbt").toFile();
        if (!nbtFile.exists()) return false;
        if (PetIOUtil.findEntity(player.server, petUuid) != null) return false;

        CompoundTag stored;
        try {
            stored = NbtFileIO.readCompressed(nbtFile);
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to read recalled golem {}: {}", petUuid, e.getMessage());
            return false;
        }
        boolean isRecalledLiving = stored.getBoolean("Recalled") && !PetDeathState.isDeadSnapshot(stored);
        boolean isRecycledDead = isRecycleRevivable(stored) && PetDeathState.isDeadSnapshot(stored);
        if ((!isRecalledLiving && !isRecycledDead) || isItemForm(stored) || !isGolemSnapshot(stored)) {
            return false;
        }

        if (BoundRecallGroup.isBoundRecalled(stored)) {
            UUID groupId = BoundRecallGroup.getGroupId(stored);
            if (groupId != null) {
                BoundRecallGroup.unbindGroupById(player, groupId);
            }
            BoundRecallGroup.clearTags(stored);
        }

        ItemStack holderStack = buildVirtualHolderStack(stored, petUuid, level, player.getUUID(), null);
        if (holderStack == null || holderStack.isEmpty()) return false;

        // 先写盘落定物品形态标记，再交付物品，避免写盘失败或连点导致刷怪
        try {
            stored.putBoolean(ITEM_FORM_TAG, true);
            stored.remove(RECYCLE_REVIVABLE_TAG);
            stored.remove("Recalled");
            PetIOUtil.writePetSnapshot(nbtFile, stored, false);
            trulybestfriends.updatePetRecalledState(level, petUuid, false);
            invalidateCache(petUuid);
        } catch (IOException | RuntimeException e) {
            trulybestfriends.LOGGER.error("Failed to convert recalled golem {} to item: {}", petUuid, e.getMessage());
            return false;
        }

        giveHolderStackToPlayer(player, holderStack);
        finishClientSync(player, petUuid);
        return true;
    }

    private static void giveHolderStackToPlayer(ServerPlayer player, ItemStack holderStack) {
        if (!player.getInventory().add(holderStack)) {
            player.spawnAtLocation(holderStack);
        } else {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F,
                    ((player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.7F + 1.0F) * 2.0F);
        }
        player.inventoryMenu.broadcastChanges();
    }

    /** 处理处于物品形态的傀儡召唤；找不到时标记为丢失并提示玩家。 */
    public static boolean handleItemFormSummon(
            ServerPlayer player, UUID petUuid, CompoundTag nbt, File nbtFile, ServerLevel level, boolean warnIfDead) {
        if (!isItemForm(nbt)) return false;
        if (PetDeathState.isDeadSnapshot(nbt)) {
            if (warnIfDead) PetWarningPacket.send(player, 1, petUuid);
            return true;
        }
        if (!trySummonItemFormGolem(player, petUuid, nbt, nbtFile, level)) {
            markItemFormLost(player, petUuid, nbt, nbtFile, level);
            PetWarningPacket.send(player, 1, petUuid);
        }
        return true;
    }

    /** 只读收集玩家当前随身/装备/背包/空间/饰品容器内所有 {@code GolemHolder} 对应的傀儡 UUID。 */
    public static Set<UUID> collectCarriedGolemHolderUuids(@Nullable ServerPlayer player) {
        if (!isLoaded() || player == null) return Set.of();
        Set<UUID> found = new HashSet<>();
        Predicate<ItemStack> probe = stack -> {
            if (isGolemHolder(stack)) {
                UUID id = extractGolemUuidFromHolder(stack);
                if (id != null) found.add(id);
            }
            return false;
        };

        Boolean prevGuard = INTERNAL_SUMMON_GUARD.get();
        INTERNAL_SUMMON_GUARD.set(Boolean.TRUE);
        try {
            if (transportSummonFromPlayerMethod != null) {
                try {
                    transportSummonFromPlayerMethod.invoke(null, player, probe);
                } catch (Throwable ignored) {
                }
            }
        } finally {
            INTERNAL_SUMMON_GUARD.set(prevGuard);
        }

        PlayerInventoryScanner.forEachMatchingItem(
                player,
                ModularGolemsCompat::isGolemHolder,
                probe::test);
        return found;
    }

    /** 只读判断玩家随身或任意背包容器中是否存在指定傀儡 UUID 的物品形态。 */
    public static boolean hasCarriedGolemHolder(@Nullable ServerPlayer player, @Nullable UUID petUuid) {
        return petUuid != null && collectCarriedGolemHolderUuids(player).contains(petUuid);
    }

    /** 从玩家背包、副手、胸甲/盔甲栏、空间背包、精妙背包或旅行者背包（含穿戴及 Curios 槽）查找并释放物品形态傀儡。 */
    public static boolean trySummonItemFormGolem(
            ServerPlayer player, UUID petUuid, CompoundTag nbt, File nbtFile, ServerLevel level) {
        if (!isLoaded() || holderSummonMethod == null || player == null || petUuid == null
                || nbt == null || nbtFile == null || level == null) return false;
        if (!isBoundForCompat(level, petUuid) || PetDeathState.isDeadSnapshot(nbt)) return false;

        boolean[] summoned = {false};
        Predicate<ItemStack> directMatcher = stack -> isMatchingGolemHolder(stack, petUuid)
                && (summoned[0] = summonSingleHolderStack(player, petUuid, nbt, nbtFile, level, stack));

        Boolean prevGuard = INTERNAL_SUMMON_GUARD.get();
        INTERNAL_SUMMON_GUARD.set(Boolean.TRUE);
        try {
            if (transportSummonFromPlayerMethod != null) {
                try {
                    transportSummonFromPlayerMethod.invoke(null, player, directMatcher);
                } catch (Throwable e) {
                    trulybestfriends.LOGGER.warn("ModularGolemsCompat.trySummonItemFormGolem transport failed: {}",
                            e.toString());
                }
            }
            if (!summoned[0]) {
                directMatcher.test(player.getOffhandItem());
                if (!summoned[0]) {
                    for (ItemStack armor : player.getArmorSlots()) {
                        if (directMatcher.test(armor)) break;
                    }
                }
                if (!summoned[0]) {
                    for (int i = 0; i < 36; i++) {
                        if (directMatcher.test(player.getInventory().getItem(i))) break;
                    }
                }
                if (summoned[0]) {
                    player.getInventory().setChanged();
                }
            }
            return summoned[0] || PlayerInventoryScanner.extractSingleMatchingFromBackpacks(
                    player,
                    stack -> isMatchingGolemHolder(stack, petUuid),
                    extracted -> summonSingleHolderStack(player, petUuid, nbt, nbtFile, level, extracted));
        } finally {
            INTERNAL_SUMMON_GUARD.set(prevGuard);
        }
    }

    private static boolean isGolemHolder(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty() && golemHolderClass != null && golemHolderClass.isInstance(stack.getItem());
    }

    private static boolean isMatchingGolemHolder(@Nullable ItemStack stack, UUID petUuid) {
        return isGolemHolder(stack) && petUuid.equals(extractGolemUuidFromHolder(stack));
    }

    private static boolean summonSingleHolderStack(
            ServerPlayer player, UUID petUuid, CompoundTag nbt, File nbtFile, ServerLevel level, ItemStack stack) {
        CompoundTag backup = nbt.copy();
        if (!writeReleasedState(nbtFile, nbt, level, petUuid, "item-form summon")) return false;
        try {
            if ((boolean) holderSummonMethod.invoke(stack.getItem(), stack, level, player.position(), player, null)) {
                finishClientSync(player, petUuid);
                player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.0f);
                return true;
            }
        } catch (Throwable t) {
            trulybestfriends.LOGGER.warn("ModularGolemsCompat.trySummonItemFormGolem summon failed for {}: {}",
                    petUuid, t.toString());
        }
        rollbackRecalled(nbtFile, backup, level, petUuid);
        return false;
    }

    private static void markItemFormLost(
            ServerPlayer player, UUID petUuid, CompoundTag nbt, File nbtFile, ServerLevel level) {
        if (nbt == null || !isItemForm(nbt) || nbtFile == null || level == null || petUuid == null) return;
        nbt.remove(ITEM_FORM_TAG);
        try {
            PetIOUtil.writePetState(nbtFile, nbt, level, petUuid);
        } catch (IOException ignored) {
            return;
        }
        finishClientSync(player, petUuid);
    }

    @Nullable
    private static UUID extractGolemUuidFromHolder(ItemStack stack) {
        CompoundTag root = stack.getTag();
        if (root == null || !root.contains(holderKeyEntity, Tag.TAG_COMPOUND)) return null;
        CompoundTag entityTag = root.getCompound(holderKeyEntity);
        return entityTag.hasUUID("UUID") ? entityTag.getUUID("UUID") : null;
    }

    private static CompoundTag stripStateFlags(CompoundTag nbt) {
        CompoundTag copy = nbt.copy();
        copy.remove("Recalled");
        copy.remove(ITEM_FORM_TAG);
        copy.remove(RECYCLE_REVIVABLE_TAG);
        BoundRecallGroup.clearTags(copy);
        return copy;
    }

    private static boolean writeReleasedState(File file, CompoundTag nbt, ServerLevel level, UUID petUuid, String ctx) {
        try {
            PetIOUtil.writePetState(file, stripStateFlags(nbt), level, petUuid);
            return true;
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to {} for {}: {}", ctx, petUuid, e.getMessage());
            return false;
        }
    }

    private static void rollbackRecalled(File file, CompoundTag recalledSnapshot, ServerLevel level, UUID petUuid) {
        try {
            PetIOUtil.writePetState(file, recalledSnapshot, level, petUuid);
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to roll back recalled state for {}: {}", petUuid, e.getMessage());
        }
    }

    private static void finishClientSync(@Nullable ServerPlayer player, UUID petUuid) {
        invalidateCache(petUuid);
        if (player != null) RequestPetDataPacket.syncStoredPetToPlayer(player, petUuid);
    }

    @Nullable
    private static File[] listPetFiles(Path ownerDir) {
        return Files.isDirectory(ownerDir) ? ownerDir.toFile().listFiles((d, n) -> PetIOUtil.isPetDataFileName(n)) : null;
    }

    @Nullable
    private static UUID getOwnerUUID(Entity entity) {
        return entity instanceof OwnableEntity ownable ? ownable.getOwnerUUID() : null;
    }

    @Nullable
    private static UUID parseUuid(File file) {
        String name = file.getName();
        if (!name.endsWith(".nbt")) return null;
        try {
            return UUID.fromString(name.substring(0, name.length() - 4));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private record SummonCandidate(UUID petUuid, File file, CompoundTag nbt,
                                   int teamSlot, int priority, long registeredAt) {}

    private record VirtualHolderEntry(UUID ownerUuid, float maxHealth, ItemStack stack) {}
}
