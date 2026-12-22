package com.whidte.trulybestfriends;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 验证外部模组（如 Echo-Warrior）依赖的 TBF 字节码契约签名、字段与精确重载数量，
 * 防止后续清理“0 引用死代码”或调整重载时破坏外部集成。
 *
 * <p>仅通过 {@code Class.forName(..., false, classLoader)} 检查类元数据，不触发 Minecraft 运行期静态初始化。</p>
 */
public final class ExternalCompatContractSmokeTest {
    private static final String ROOT = "com.whidte.trulybestfriends.";
    private static final ClassLoader LOADER = ExternalCompatContractSmokeTest.class.getClassLoader();

    private static int checks;

    private ExternalCompatContractSmokeTest() {}

    public static void main(String[] args) throws Exception {
        Class<?> entity = load("net.minecraft.world.entity.Entity");
        Class<?> player = load("net.minecraft.server.level.ServerPlayer");
        Class<?> level = load("net.minecraft.server.level.ServerLevel");
        Class<?> nbt = load("net.minecraft.nbt.CompoundTag");
        Class<?> commandSource = load("net.minecraft.commands.CommandSourceStack");
        Class<?> packetContext = load("com.whidte.trulybestfriends.network.PacketContext");

        // 1. 主模组类与 LoadResult 枚举
        Class<?> mod = load(ROOT + "trulybestfriends");
        Class<?> loadResult = load(ROOT + "trulybestfriends$LoadResult");
        requireStaticMethod(mod, "getCompatOwnerUUID", UUID.class, entity);
        requireStaticMethod(mod, "tryForceLoadPet", loadResult, entity, player, level);
        requireStaticMethod(mod, "deletePetData", boolean.class, player, UUID.class);
        Method isTrackedPet = requireStaticMethod(mod, "isTrackedPet", boolean.class, UUID.class);
        require(Modifier.isPublic(isTrackedPet.getModifiers()), "trulybestfriends.isTrackedPet must be public");
        requireStaticField(loadResult, "OK", loadResult);
        requireStaticField(loadResult, "NOT_A_PET", loadResult);

        // 2. ModCommands 手动注册入口
        Class<?> commands = load(ROOT + "command.ModCommands");
        requireStaticMethod(commands, "loadPet", int.class, commandSource, player, entity, boolean.class);
        requireStaticMethod(commands, "reportLoadResult", int.class,
                commandSource, entity, loadResult, String.class, String.class, boolean.class);

        // 3. 11 个网络数据包处理器与关键字段
        List<String> packetNames = List.of(
                "RecallPetPacket",
                "SummonPetPacket",
                "TeleportPetToPlayerPacket",
                "DirectTeleportPetToPlayerPacket",
                "ReleaseRecalledPetPacket",
                "RevivePetPacket",
                "HealPetPacket",
                "DeletePetDataPacket",
                "SetPriorityPacket",
                "RequestPetDataPacket",
                "AreaRecallPacket"
        );
        for (String packetName : packetNames) {
            Class<?> packetClass = load(ROOT + "network." + packetName);
            requireStaticMethod(packetClass, "handle", void.class, packetClass, packetContext);
            if ("AreaRecallPacket".equals(packetName)) {
                requireInstanceField(packetClass, "range", int.class);
            } else if (!"RequestPetDataPacket".equals(packetName)) {
                requireInstanceField(packetClass, "petUuid", UUID.class);
            }
            if ("RecallPetPacket".equals(packetName) || "TeleportPetToPlayerPacket".equals(packetName)) {
                requireStaticMethod(packetClass, "handleWithoutRideSwap", void.class, UUID.class, packetContext);
            }
        }

        // 4. RequestPetDataPacket.shouldMarkLost 精确单重载（供无描述符 Mixin 注入）
        Class<?> requestPetData = load(ROOT + "network.RequestPetDataPacket");
        requireExactMethodCount(requestPetData, "shouldMarkLost", 1);
        requireStaticMethod(requestPetData, "shouldMarkLost", boolean.class, nbt, boolean.class);

        // 5. PetDeathState.shouldReleaseBeforeUntracking 精确双重载
        Class<?> deathState = load(ROOT + "network.PetDeathState");
        requireExactMethodCount(deathState, "shouldReleaseBeforeUntracking", 2);
        requireStaticMethod(deathState, "shouldReleaseBeforeUntracking", boolean.class, nbt, boolean.class);
        requireStaticMethod(deathState, "shouldReleaseBeforeUntracking", boolean.class, nbt, boolean.class, boolean.class);

        // 6. PetEntitySnapshot.restore 精确双重载（3 参契约入口 + 4 参 ownerHint 入口）
        Class<?> snapshot = load(ROOT + "network.PetEntitySnapshot");
        requireExactMethodCount(snapshot, "restore", 2);
        requireStaticMethod(snapshot, "restore", entity, nbt, UUID.class, level);
        requireStaticMethod(snapshot, "restore", entity, nbt, UUID.class, level, UUID.class);

        // 7. IO、同步包、存在性探测与 Owner 标签
        requireStaticMethod(load(ROOT + "network.PetIOUtil"), "getOwnerDir", Path.class, player);

        Class<?> nbtIo = load(ROOT + "network.NbtFileIO");
        requireStaticMethod(nbtIo, "readCompressed", nbt, File.class);
        requireStaticMethod(nbtIo, "writeCompressed", void.class, nbt, File.class);

        Class<?> syncPacket = load(ROOT + "network.SyncPetDataPacket");
        requireStaticMethod(syncPacket, "update", syncPacket, UUID.class, nbt);
        requireStaticMethod(syncPacket, "delete", syncPacket, UUID.class);
        requireStaticMethod(syncPacket, "sendToPlayer", void.class, player, syncPacket);

        Class<?> presenceProbe = load(ROOT + "network.PetPresenceProbe");
        requireStaticMethod(presenceProbe, "shouldProbe", boolean.class, player, UUID.class, nbt);

        Class<?> ownerTag = load(ROOT + "TbfOwnerTag");
        requireStaticMethod(ownerTag, "write", void.class, nbt, UUID.class);
        requireStaticMethod(ownerTag, "read", UUID.class, nbt);

        System.out.println("ExternalCompatContractSmokeTest: " + checks + " checks passed");
    }

    private static Class<?> load(String binaryName) throws ClassNotFoundException {
        return Class.forName(binaryName, false, LOADER);
    }

    private static Method requireStaticMethod(Class<?> owner, String name, Class<?> returnType, Class<?>... params)
            throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(name, params);
        require(Modifier.isStatic(method.getModifiers()),
                owner.getName() + "." + name + " must be static");
        require(method.getReturnType() == returnType,
                owner.getName() + "." + name + " return type expected " + returnType.getName()
                        + " but was " + method.getReturnType().getName());
        checks++;
        return method;
    }

    private static void requireExactMethodCount(Class<?> owner, String name, int expectedCount) {
        long actual = Arrays.stream(owner.getDeclaredMethods())
                .filter(method -> method.getName().equals(name))
                .count();
        require(actual == expectedCount,
                owner.getName() + "." + name + " overload count expected " + expectedCount + " but was " + actual);
        checks++;
    }

    private static void requireStaticField(Class<?> owner, String name, Class<?> fieldType)
            throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        require(Modifier.isStatic(field.getModifiers()), owner.getName() + "." + name + " must be static");
        require(field.getType() == fieldType, owner.getName() + "." + name + " type mismatch");
        checks++;
    }

    private static void requireInstanceField(Class<?> owner, String name, Class<?> fieldType)
            throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        require(!Modifier.isStatic(field.getModifiers()), owner.getName() + "." + name + " must be instance field");
        require(field.getType() == fieldType, owner.getName() + "." + name + " type mismatch");
        checks++;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
