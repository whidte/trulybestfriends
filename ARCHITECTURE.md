# Truly Best Friends Forever (`trulybestfriends`) 架构映射清单

> **维护约定**：在创建或修改本项目任何文件前，**优先阅读本清单**定位相关模块与类，减少盲目深究各层代码；每次创建或修改文件后，**同步更新本清单**中受影响的条目。
>
> **双分支同步**：`1.21.1`（NeoForge 1.21.1，`D:\trulybestfriends`）与 `master`（Forge 1.20.1，`D:\trulybestfriends-master`）需保持代码与本清单同步，并各自执行 `gradlew compileJava` 验证。

## 1. 环境与构建差异

| 项目 | `1.21.1`（NeoForge） | `master`（Forge） |
|---|---|---|
| 工作目录 | `D:\trulybestfriends` | `D:\trulybestfriends-master` |
| MC / 加载器 | `1.21.1` / NeoForge `21.1.228` | `1.20.1` / Forge `47.4.20` |
| Java 工具链 | Java 21 | Java 17 |
| 模组清单 | `src/main/resources/META-INF/neoforge.mods.toml` | `src/main/resources/META-INF/mods.toml` |
| Mixin 配置 | `trulybestfriends.mixins.json`（`JAVA_21`） | `trulybestfriends.mixins.json`（`JAVA_17`，含 refmap） |
| 主源码数量 | 111 | 110 |
| 发布工作流 | `.github/workflows/release.yml`（手动触发，双端构建并发布 CurseForge #1587653 与 GitHub Release；强制从 `CHANGELOG.md` 读取对应版本英文更新日志并拦截中文字符） | 同左 |

## 2. 依赖与软兼容项目

### Gradle 编译/运行依赖
- **`1.21.1`**：
  - `compileOnly dev.ftb.mods:ftb-teams-neoforge:2101.1.2`
  - `compileOnly libs/l2tabs-3.0.5+7.jar`
  - `compileOnly libs/l2core-3.0.8+15.jar`
  - `compileOnly libs/l2serial-3.1.1.jar`
  - `compileOnly libs/Registrate-MC1.21-1.3.0+67.jar`
  - `runtimeOnly maven.modrinth:l2library:3.0.8`（可通过 `-PskipOptionalRuntime` 跳过）
  - （注：`libs/DomesticationInnovation-main` 为本地参考目录，未列入 `dependencies`）
- **`master`**：
  - `compileOnly fg.deobf("curse.maven:l2library-620203:6806000")`
  - `compileOnly fg.deobf("dev.ftb.mods:ftb-teams-forge:2001.3.1")`
  - `compileOnly libs/l2tabs-0.3.3.jar`
  - `annotationProcessor org.spongepowered:mixin:0.8.5:processor`

### 运行时可选依赖 / 反射桥 / Mixin 兼容目标
- **在 mods.toml 声明的 `optional` / `mandatory=false` 模组**：
  - `l2library` / `l2tabs`：`tab.L2TabsIntegration`、`compat.L2AttributeTooltipCompat`
  - `ftbteams`：`compat.FtbTeamsCompat`（直接引用 `dev.ftb.mods.ftbteams.api.FTBTeamsAPI`）
  - `modulargolems`：`compat.ModularGolemsCompat`、`mixin.TbfMixinPlugin`、`mixin.compat.ModularGolems*Mixin`（反射目标 `dev.xkmc.modulargolems.*`）
  - `jade`（仅客户端）：`compat.JadeCompat`（反射目标 `snownee.jade.*`）
  - `sophisticatedbackpacks`：`compat.PlayerInventoryScanner`（反射目标 `net.p3pp3rf1y.sophisticatedbackpacks.*`）
  - `travelersbackpack`：`compat.PlayerInventoryScanner`（反射目标 `com.tiviacz.travelersbackpack.*`）
- **仅通过反射/包名探测的可选联动（未在 mods.toml 声明）**：
  - Curios：`compat.PlayerInventoryScanner`（`top.theillusivec4.curios.api.*`）
  - Touhou Little Maid: Spell（万法皆通）：`compat.MaidSpellCompat`（`com.github.yimeng261.maidspell.*`）
  - Xaero's Minimap：`compat.XaeroWaypointCompat`（`xaero.hud.minimap.*`、`xaero.common.minimap.waypoints.Waypoint`）
  - Xaero's World Map：`compat.XaeroWorldMapCompat`（`xaero.map.*`）
  - Sable（仅 `1.21.1`）：`compat.SableCompat`、`network.SableSubLevelSyncPacket`

## 3. 源码分层与类映射（`com.whidte.trulybestfriends`）

### 核心与根包
- `trulybestfriends`（主类、生命周期、宠物存储/复活/事件核心）
- `Config`、`EnhancedPetAi`、`EntityTypeListMatcher`、`ForcedTrackingWhitelist`、`OwnerNbtResolver`
- `PetClearOnDeath`、`PetIndexBlacklist`、`PetIndexState`、`PetSnapshotOwners`
- `ReviveCostResolver`、`ReviveProtection`、`TbfOwnerTag`

### `api`（双分支公开扩展 API）
- 服务端：`PetRecord`、`PetRegisteredEvent`、`PetRestoredEvent`、`PetClientNbtBuildEvent`、`PetStoredDeathEvent`、`TrulyBestFriendsApi`（含 `listOwnerPets` / `readPetSnapshot` / `mutatePetPersistentData` / `findLoadedPet` / `isTrackedOwnedPet` / `getPetOwnerUuid` / `getPetPriority` 及 `PlayerInventoryScanner` 代理）
- 客户端（`api.client`）：`TrulyBestFriendsClientApi`、`TrulySideTabExtension`、`TrulySideTabContext`、`PetAttributeRowOverlay`、`PetAttributeRowContext`

### `command`
- `ModCommands`

### `compat`
- `CompatReflect`、`DeathInterceptionCompat`、`FtbTeamsCompat`、`JadeCompat`、`L2AttributeTooltipCompat`
- `MaidSpellCompat`、`ModularGolemsCompat`、`PlayerInventoryScanner`
- `SableCompat`（仅 `1.21.1`）、`XaeroWaypointCompat`、`XaeroWorldMapCompat`

### `mixin`
- 插件：`TbfMixinPlugin`（仅在 `modulargolems` 存在时启用 `ModularGolems*` Mixin）
- 通用：`EntityMixin`、`LivingEntityMixin`
- 兼容：`compat.ModularGolemsAbstractGolemMixin`、`compat.ModularGolemsRecycleDescMixin`、`compat.ModularGolemsRetrievalWandMixin`、`compat.ModularGolemsTransportMixin`
- 仅 `master`：`compat.ModularGolemsDispenseWandMixin`

### `network`
- 数据/状态/IO：`BoundRecallGroup`、`NbtFileIO`、`PacketSupport`、`PetDeathState`、`PetEntitySnapshot`、`PetHealingManager`、`PetIOUtil`、`PetPresenceProbe`、`PetSyncTracker`、`PetTeamData`
- 数据包（C2S / S2C）：`AreaRecallPacket`、`ConvertRecalledGolemToItemPacket`、`DeletePetDataPacket`、`DirectTeleportPetToPlayerPacket`、`HealPetPacket`、`OpenPetScreenPacket`、`PetWarningPacket`、`RecallPetPacket`、`ReleaseRecalledPetPacket`、`RequestPetDataPacket`、`RequestTeamDataPacket`、`RevivePetPacket`、`SableSubLevelSyncPacket`（仅 `1.21.1`）、`SetLastSummonPacket`、`SetPriorityPacket`、`SetTeamMemberPacket`、`SummonPetPacket`、`SummonTeamPacket`、`SyncPetDataPacket`、`TeamDataPacket`、`TeleportPetToPlayerPacket`、`TeleportToPetPacket`、`UnbindRecalledGroupPacket`

### `client`
- `AreaRecallKeyHandler`、`AreaRecallRangeRenderer`、`ClientPacketHandlers`、`ModParticleTypes`、`PetWaypointTracker`、`ShortPortalParticle`、`SummonKeyHandler`（支持键盘与鼠标按键/侧键绑定）
- 仅 `1.21.1`：`TrulyClient`（监听 `InputEvent.Key` 与 `InputEvent.MouseButton.Post`）
- 仅 `master`：`ClientEvents`（监听 `InputEvent.Key` 与 `InputEvent.MouseButton.Post`）

### `tab`（UI / 轮盘 / L2Tabs 入口）
- 主界面与常量：`TrulyScreen`（含紧凑/全屏自适应双栏视图、动态网格列数与 `enableScissor` 裁剪，紧凑模式死亡宠物复活消耗使用统一 `18×18` 原比例消耗槽位并带持有/需求悬浮提示）、`TrulyConstants`、`L2TabsIntegration`、`PetDataLoader`、`PetEntry`、`PetDetailsSidebar`（紧凑滑出侧边栏与全屏左栏内嵌合并详情列表，支持存活宠物非零伤害吸收值显示、死亡宠物统一 `18×18` 复活消耗槽位与悬浮提示，持久化 `detailsSidebarOpen` 与 `fullscreenMode`）、`PetHealthTooltip`、`PreviewEntityCache`、`RenderHelper`（含统一 `18×18` 消耗槽位渲染、带缓存库存检查与 Tooltip 构建工具）、`HoverDelay`、`ListSortMode`、`TabWidget`、`TeamBanners`
- 按钮与下拉：`ActionButton`、`CompactDropdown`、`DeleteButton`、`GridColumnsButton`、`HealButton`、`IconNavigationButton`、`SearchModeButton`、`SideTabButton`、`SpeciesDropdown`、`SquadSummonButton`、`SummonToPlayerButton`、`TeamSelectorButton`
- 召唤轮盘：`SummonWheelData`、`SummonWheelScreen`（支持每队独立的 `AreaRecallSlot` 群体收回槽位，图标按 16×16 原生像素比例绘制，并支持滚轮调距与粒子范围预览）
- 贴图精灵（`assets/truly_best_friends/textures/gui/`）：`1.21.1` 在 `sprites/` 下提供 `panel_bg` / `inset_bg` / `preview_bg`（含 `.png.mcmeta` `nine_slice` 配置），`master` 在 `gui/` 下由 `RenderHelper.blitNineSlice` 绘制；双分支新增 `fullscreen_enter.png` / `fullscreen_exit.png`

## 4. 验证与冒烟测试（`src/test/java`）
- 根包：`ClearOnDeathCleanupSmokeTest`、`ConfigDimensionTest`、`EnhancedPetAiSmokeTest`、`EntityTypeListMatcherSmokeTest`、`ExternalCompatContractSmokeTest`、`OwnerNbtResolverSmokeTest`、`PetIndexBlacklistTest`、`ReviveCooldownTest`、`ReviveCostResolverSmokeTest`、`ReviveProtectionSmokeTest`、`TbfOwnerTagTest`
- `command`：`ModCommandSuggestionSmokeTest`
- `compat`：`L2AttributeTooltipSmokeTest`
- `network`：`AreaRecallMessageSmokeTest`、`PetGuiNbtSmokeTest`、`PetHealingSmokeTest`、`PetPersistenceSmokeTest`、`PetPresenceProbeSmokeTest`、`PetTeamDataTest`
- `tab`：`MultipartRotationSmokeTest`、`PetListFilterSmokeTest`、`PetSortSmokeTest`
