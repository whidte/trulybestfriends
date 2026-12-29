package com.whidte.trulybestfriends.api;

import com.whidte.trulybestfriends.compat.PlayerInventoryScanner;
import com.whidte.trulybestfriends.network.NbtFileIO;
import com.whidte.trulybestfriends.network.PetDeathState;
import com.whidte.trulybestfriends.network.PetEntitySnapshot;
import com.whidte.trulybestfriends.network.PetIOUtil;
import com.whidte.trulybestfriends.network.RequestPetDataPacket;
import com.whidte.trulybestfriends.network.RevivePetPacket;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

import javax.annotation.Nullable;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Stable public API entry point for addon mods integrating with Truly Best Friends Forever.
 */
public final class TrulyBestFriendsApi {
    /** Root compound key inside serialized entity NBT snapshots storing persistent mod data. */
    public static final String ENTITY_PERSISTENT_DATA_KEY = "NeoForgeData";

    private TrulyBestFriendsApi() {
    }

    /**
     * 以 TBF 的正常流程复活一只已存储死亡的宠物。
     *
     * @param free {@code true} 时跳过复活物品、复活冷却与复活锁，由调用方自行承担代价
     * @return 是否真的复活成功
     */
    public static boolean revivePet(ServerPlayer player, UUID petUuid, boolean free) {
        if (player == null || petUuid == null) return false;
        return RevivePetPacket.revivePet(player, petUuid, free);
    }

    /**
     * 锁定 / 解锁该宠物的 TBF 复活入口。
     *
     * @return 是否成功写入标记（宠物快照不存在时返回 {@code false}）
     */
    public static boolean setReviveLocked(ServerLevel level, UUID ownerUuid, UUID petUuid, boolean locked) {
        File file = petFile(level, ownerUuid, petUuid);
        if (file == null || !file.isFile()) return false;
        try {
            CompoundTag nbt = NbtFileIO.readCompressed(file);
            PetDeathState.setReviveLocked(nbt, locked);
            NbtFileIO.writeCompressed(nbt, file);
            return true;
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to {} revive lock for {}: {}",
                    locked ? "set" : "clear", petUuid, e.getMessage());
            return false;
        }
    }

    public static boolean isReviveLocked(ServerLevel level, UUID ownerUuid, UUID petUuid) {
        File file = petFile(level, ownerUuid, petUuid);
        if (file == null || !file.isFile()) return false;
        try {
            return PetDeathState.isReviveLocked(NbtFileIO.readCompressed(file));
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Lists all persisted pet records belonging to {@code ownerUuid}, sorted by priority ascending,
     * registration timestamp ascending, and UUID.
     */
    public static List<PetRecord> listOwnerPets(MinecraftServer server, UUID ownerUuid) {
        if (server == null || ownerUuid == null) return List.of();
        trulybestfriends.flushPendingPetSaves(ownerUuid);
        Path ownerDir = ownerDir(server, ownerUuid);
        File dir = ownerDir.toFile();
        if (!dir.isDirectory()) return List.of();
        File[] files = dir.listFiles((f, name) -> PetIOUtil.isPetDataFileName(name));
        if (files == null || files.length == 0) return List.of();

        List<PetRecord> records = new ArrayList<>(files.length);
        for (File file : files) {
            try {
                String name = file.getName();
                UUID petUuid = UUID.fromString(name.substring(0, name.length() - 4));
                CompoundTag nbt = NbtFileIO.readCompressed(file);
                records.add(new PetRecord(
                        petUuid,
                        nbt.copy(),
                        PetIOUtil.priorityFrom(nbt),
                        nbt.getBoolean("Recalled"),
                        PetDeathState.isDeadSnapshot(nbt),
                        PetIOUtil.registeredAtFrom(nbt)
                ));
            } catch (Exception e) {
                trulybestfriends.LOGGER.warn("Failed to read pet record from {}: {}", file, e.getMessage());
            }
        }
        records.sort(Comparator
                .comparingInt(PetRecord::priority)
                .thenComparingLong(PetRecord::registeredAt)
                .thenComparing(PetRecord::petUuid));
        return List.copyOf(records);
    }

    /**
     * Safely reads a defensive copy of the pet's persisted snapshot NBT (works for live, recalled, unloaded, and dead pets).
     */
    public static Optional<CompoundTag> readPetSnapshot(MinecraftServer server, UUID ownerUuid, UUID petUuid) {
        if (server == null || ownerUuid == null || petUuid == null) return Optional.empty();
        trulybestfriends.flushPendingPetSaves(ownerUuid);
        File file = ownerDir(server, ownerUuid).resolve(petUuid + ".nbt").toFile();
        if (!file.isFile()) return Optional.empty();
        try {
            return Optional.of(NbtFileIO.readCompressed(file).copy());
        } catch (IOException e) {
            trulybestfriends.LOGGER.warn("Failed to read pet snapshot {}: {}", petUuid, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Finds a currently loaded tracked {@link LivingEntity} pet across all server dimensions.
     */
    @Nullable
    public static LivingEntity findLoadedPet(MinecraftServer server, UUID petUuid) {
        if (server == null || petUuid == null) return null;
        Entity entity = PetIOUtil.findEntity(server, petUuid, e -> e instanceof LivingEntity);
        return entity instanceof LivingEntity living ? living : null;
    }

    /**
     * Mutates a pet's persistent mod data whether the pet is currently loaded & alive or stored offline/recalled/dead.
     * On live entities, {@code liveEntityPostHook} is invoked immediately after mutating {@link Entity#getPersistentData()}.
     * In all cases, the snapshot is persisted atomically and pushed to the online owner.
     */
    public static boolean mutatePetPersistentData(MinecraftServer server,
                                                  UUID ownerUuid,
                                                  UUID petUuid,
                                                  Consumer<CompoundTag> persistentDataMutator,
                                                  @Nullable Consumer<LivingEntity> liveEntityPostHook) {
        if (server == null || ownerUuid == null || petUuid == null || persistentDataMutator == null) return false;
        trulybestfriends.flushPendingPetSaves(ownerUuid);

        Path ownerDir = ownerDir(server, ownerUuid);
        File file = ownerDir.resolve(petUuid + ".nbt").toFile();
        ServerPlayer ownerPlayer = server.getPlayerList().getPlayer(ownerUuid);

        LivingEntity live = findLoadedPet(server, petUuid);
        if (live != null && !live.isRemoved() && live.isAlive() && live.level() instanceof ServerLevel serverLevel) {
            persistentDataMutator.accept(live.getPersistentData());
            if (liveEntityPostHook != null) {
                liveEntityPostHook.accept(live);
            }
            try {
                File parent = file.getParentFile();
                if (parent != null) parent.mkdirs();
                CompoundTag snapshot = PetEntitySnapshot.capture(live, ownerUuid, serverLevel);
                PetIOUtil.writePetSnapshotPreservingRecall(file, snapshot);
                CompoundTag persisted = file.isFile() ? NbtFileIO.readCompressed(file) : snapshot;
                if (ownerPlayer != null) {
                    RequestPetDataPacket.syncStoredPetToPlayer(ownerPlayer, petUuid, persisted);
                }
                return true;
            } catch (IOException e) {
                trulybestfriends.LOGGER.error("Failed to persist live pet mutation for {}: {}", petUuid, e.getMessage());
                return false;
            }
        }

        if (!file.isFile()) return false;
        try {
            CompoundTag nbt = NbtFileIO.readCompressed(file);
            CompoundTag persistent = nbt.getCompound(ENTITY_PERSISTENT_DATA_KEY).copy();
            persistentDataMutator.accept(persistent);
            nbt.put(ENTITY_PERSISTENT_DATA_KEY, persistent);
            NbtFileIO.writeCompressed(nbt, file);
            if (ownerPlayer != null) {
                RequestPetDataPacket.syncStoredPetToPlayer(ownerPlayer, petUuid, nbt);
            }
            return true;
        } catch (IOException e) {
            trulybestfriends.LOGGER.error("Failed to persist offline pet mutation for {}: {}", petUuid, e.getMessage());
            return false;
        }
    }

    /**
     * Checks whether {@code entity} is a tracked TBF pet, optionally verifying ownership against {@code expectedOwnerUuid}.
     */
    public static boolean isTrackedOwnedPet(Entity entity, @Nullable UUID expectedOwnerUuid) {
        if (!(entity instanceof LivingEntity)) return false;
        if (!trulybestfriends.isTrackedPet(entity.getUUID())) return false;
        UUID owner = trulybestfriends.getCompatOwnerUUID(entity);
        if (owner == null) return false;
        return expectedOwnerUuid == null || expectedOwnerUuid.equals(owner);
    }

    /**
     * Resolves the owner UUID of a pet entity using TBF's compatibility resolver.
     */
    @Nullable
    public static UUID getPetOwnerUuid(Entity entity) {
        if (entity == null) return null;
        return trulybestfriends.getCompatOwnerUUID(entity);
    }

    /**
     * Returns the list priority (1..6, default 6) recorded for a pet.
     */
    public static int getPetPriority(MinecraftServer server, UUID ownerUuid, UUID petUuid) {
        return readPetSnapshot(server, ownerUuid, petUuid)
                .map(PetIOUtil::priorityFrom)
                .orElse(PetIOUtil.DEFAULT_PRIORITY);
    }

    // ---- Player inventory scanning / consumption proxies ----

    public static boolean hasMatchingItems(Player player, Predicate<ItemStack> matcher, int requiredCount) {
        return PlayerInventoryScanner.hasMatchingItems(player, matcher, requiredCount);
    }

    public static int countMatchingItems(Player player, Predicate<ItemStack> matcher, int maxNeeded) {
        return PlayerInventoryScanner.countMatchingItems(player, matcher, maxNeeded);
    }

    public static boolean consumeMatchingItems(ServerPlayer player, Predicate<ItemStack> matcher, int requiredCount) {
        return PlayerInventoryScanner.consumeMatchingItems(player, matcher, requiredCount);
    }

    private static Path ownerDir(MinecraftServer server, UUID ownerUuid) {
        Path modDir = server.getWorldPath(LevelResource.ROOT).resolve("trulybestfriends");
        return PetIOUtil.getOwnerDir(modDir, ownerUuid);
    }

    private static File petFile(ServerLevel level, UUID ownerUuid, UUID petUuid) {
        if (level == null || ownerUuid == null || petUuid == null) return null;
        return PetIOUtil.getOwnerDir(level, ownerUuid).resolve(petUuid + ".nbt").toFile();
    }
}
