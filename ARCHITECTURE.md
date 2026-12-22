# Truly Best Friends Forever (`trulybestfriends`) Fabric 架构映射清单

> **维护约定**：在创建或修改本项目任何文件前，优先阅读本清单定位相关模块与类；每次创建或修改文件后，同步更新本清单中受影响的条目。

## 1. 环境与构建差异

| 项目 | `Fabric1.21.1`（Fabric） | `Fabric1.20.1`（Fabric） |
|---|---|---|
| 工作目录 | `D:\trulybestfriends-fabric-1.21.1` | `D:\trulybestfriends-fabric-1.20.1` |
| MC / 加载器 | `1.21.1` / Fabric Loader `0.16.14` / Fabric API `0.116.15+1.21.1` | `1.20.1` / Fabric Loader `0.15.11` / Fabric API `0.92.2+1.20.1` |
| Loom / Java 工具链 | Fabric Loom `1.10.5` / Java 21 | Fabric Loom `1.6-SNAPSHOT` / Java 17 |
| 模组清单 | `src/main/resources/fabric.mod.json` | `src/main/resources/fabric.mod.json` |
| Mixin 配置 | `trulybestfriends.mixins.json`（`JAVA_21`，含 client mixins） | `trulybestfriends.mixins.json`（`JAVA_17`，含 client mixins） |
| 配置文件 | `config/trulybestfriends.json`（Gson） | `config/trulybestfriends.json`（Gson） |
| 模组版本 | `1.0.0` | `1.0.0` |

## 2. 依赖与软兼容矩阵

### Gradle 编译依赖
- `modCompileOnly "dev.ftb.mods:ftb-teams-fabric:${ftb_teams_version}"`（`1.20.1`: `2001.3.1`，`1.21.1`: `2101.1.10`）
- 无 L2Tabs 编译依赖（已移除 `libs/l2tabs-0.3.3.jar` 与 `L2TabsIntegration`）。

### 已移植的可选模组兼容
- **`ftbteams`**：`compat.FtbTeamsCompat`（`FabricLoader` 检测，`rememberPet` / `forgetPet` / `clear` 缓存优化）
- **`jade`**（仅客户端反射）：`compat.JadeCompat`（`1.20.1` 使用 `TooltipRenderer`，`1.21.1` 使用 `BoxElement`）
- **`sophisticatedbackpacks`**（纯反射）：`compat.PlayerInventoryScanner`
- **`travelersbackpack`**（纯反射）：`compat.PlayerInventoryScanner`（含穿戴背包探测与 Trinkets 去重）
- **`trinkets`**（纯反射）：`compat.PlayerInventoryScanner`（支持嵌套背包扫描）
- **原版潜影盒**：`compat.PlayerInventoryScanner`（`1.20.1` 读 `BlockEntityTag.Items`，`1.21.1` 读 `DataComponents.CONTAINER`）
- **Xaero's Minimap / World Map**（纯反射）：`compat.XaeroWaypointCompat`、`compat.XaeroWorldMapCompat`、`client.PetWaypointTracker`

### 明确未移植 / 已移除
- `l2tabs` / `l2library`（含 `L2TabsIntegration`、`L2AttributeTooltipCompat`、`L2AttributeTooltipSmokeTest`）
- `sable`（含 `SableCompat`、`SableSubLevelSyncPacket`）
- `modulargolems`（含 `ModularGolemsCompat`、`TbfMixinPlugin`、`ModularGolems*Mixin`、`ConvertRecalledGolemToItemPacket`）
- `maidspell`（`MaidSpellCompat`）
- `curios`（Fabric 侧改为 `trinkets`）

## 3. 源码分层与类映射（`com.whidte.trulybestfriends`）

### 核心与根包
- `trulybestfriends`、`Config`（JSON 配置，默认 `noReviveWhitelist=[]`、`ownerNbtFields=["Owner","OwnerUUID"]`）
- `EnhancedPetAi`、`EntityTypeListMatcher`、`ForcedTrackingWhitelist`、`OwnerNbtResolver`
- `PetClearOnDeath`、`PetIndexBlacklist`、`PetIndexState`、`PetSnapshotOwners`
- `ReviveCostResolver`、`ReviveProtection`、`TbfOwnerTag`

### `api`（仅 `Fabric1.21.1`）
- `PetStoredDeathEvent`（Fabric `Event<Listener>` 回调）
- `TrulyBestFriendsApi`

### `command`
- `ModCommands`（`CommandRegistrationCallback` + `UseEntityCallback`，支持 `/tbf load [master]`、`/tbf open <uuid>`、`/tbf clear [confirm]` 与全部 `EntityTypeList` 子命令）

### `compat`
- `CompatReflect`、`DeathInterceptionCompat`、`FtbTeamsCompat`、`JadeCompat`
- `PartEntityCompat`、`PlayerInventoryScanner`、`XaeroWaypointCompat`、`XaeroWorldMapCompat`

### `mixin`
- 通用：`EntityMixin`、`LivingEntityMixin`（`1.20.1` 含 `hurt` 钩子驱动 `EnhancedPetAi`）、`AnimalMixin`
- 客户端：`KeyboardInputMixin`、`KeyMappingAccessor`、`KeyboardHandlerMixin`、`MouseHandlerMixin`

### `network`
- 传输与上下文：`TrulyNetwork`（`1.20.1`: `FabricPacket`，`1.21.1`: `CustomPacketPayload` + `StreamCodec`）、`PacketContext`、`PacketSupport`
- 数据/状态/IO：`BoundRecallGroup`、`NbtFileIO`、`PetDeathState`、`PetEntitySnapshot`、`PetHealingManager`、`PetIOUtil`、`PetPresenceProbe`、`PetSyncTracker`、`PetTeamData`
- 数据包（ID 0..20）：`HealPetPacket`(0)、`RecallPetPacket`(1)、`TeleportToPetPacket`(2)、`TeleportPetToPlayerPacket`(3)、`AreaRecallPacket`(4)、`PetWarningPacket`(5)、`RequestPetDataPacket`(6)、`RevivePetPacket`(7)、`SetPriorityPacket`(8)、`SyncPetDataPacket`(9)、`DeletePetDataPacket`(10)、`ReleaseRecalledPetPacket`(11)、`DirectTeleportPetToPlayerPacket`(12)、`RequestTeamDataPacket`(13)、`SetTeamMemberPacket`(14)、`TeamDataPacket`(15)、`SummonTeamPacket`(16)、`SummonPetPacket`(17)、`SetLastSummonPacket`(18)、`UnbindRecalledGroupPacket`(19)、`OpenPetScreenPacket`(20)

### `client`
- `ClientEvents`、`ClientPacketHandlers`、`AreaRecallKeyHandler`、`AreaRecallRangeRenderer`
- `ModParticleTypes`（`trulybestfriends:short_portal`）、`ShortPortalParticle`、`PetWaypointTracker`、`SummonKeyHandler`

### `tab`
- 主界面与组件：`TrulyScreen`、`TrulyConstants`、`PetDataLoader`、`PetEntry`、`PetDetailsSidebar`、`PetHealthTooltip`、`PreviewEntityCache`、`RenderHelper`、`HoverDelay`、`ListSortMode`、`TabWidget`、`TeamBanners`
- 按钮与下拉：`ActionButton`、`CompactDropdown`、`DeleteButton`、`GridColumnsButton`、`HealButton`、`IconNavigationButton`、`SearchModeButton`、`SideTabButton`、`SpeciesDropdown`、`SquadSummonButton`、`SummonToPlayerButton`、`TeamSelectorButton`
- 召唤轮盘：`SummonWheelData`、`SummonWheelScreen`
- 粒子资源：`assets/trulybestfriends/particles/short_portal.json`

## 4. 验证与冒烟测试（`src/test/java`，共 21 项）
- 根包：`ClearOnDeathCleanupSmokeTest`、`ConfigDimensionTest`、`EnhancedPetAiSmokeTest`、`EntityTypeListMatcherSmokeTest`、`ExternalCompatContractSmokeTest`、`OwnerNbtResolverSmokeTest`、`PetIndexBlacklistTest`、`ReviveCooldownTest`、`ReviveCostResolverSmokeTest`、`ReviveProtectionSmokeTest`、`TbfOwnerTagTest`
- `command`：`ModCommandSuggestionSmokeTest`
- `network`：`AreaRecallMessageSmokeTest`、`PetGuiNbtSmokeTest`、`PetHealingSmokeTest`、`PetPersistenceSmokeTest`、`PetPresenceProbeSmokeTest`、`PetTeamDataTest`
- `tab`：`MultipartRotationSmokeTest`、`PetListFilterSmokeTest`、`PetSortSmokeTest`
