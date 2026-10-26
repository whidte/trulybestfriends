package com.whidte.trulybestfriends.api;

import com.whidte.trulybestfriends.network.NbtFileIO;
import com.whidte.trulybestfriends.network.PetDeathState;
import com.whidte.trulybestfriends.network.PetIOUtil;
import com.whidte.trulybestfriends.network.RevivePetPacket;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

/** 供其它模组调用的稳定入口：复活宠物与接管复活。 */
public final class TrulyBestFriendsApi {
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
     * <p>锁定后常规复活（客户端复活按钮、指令等走 {@code RevivePetPacket} 的路径）会被拒绝并提示；
     * 只有 {@link #revivePet(ServerPlayer, UUID, boolean) revivePet(..., true)} 可以越过。
     * 标记写在宠物快照里，跨重启有效。</p>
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

    private static File petFile(ServerLevel level, UUID ownerUuid, UUID petUuid) {
        if (level == null || ownerUuid == null || petUuid == null) return null;
        return PetIOUtil.getOwnerDir(level, ownerUuid).resolve(petUuid + ".nbt").toFile();
    }
}
