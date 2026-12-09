# 更新日志

## 未发布

### 修复：`clearOnDeathWhitelist` 死亡后残留数据、事件优先级与客户端缓存同步

- **禁止扫描濒死/已死实体**：在所有周期扫描、本地扫描、性能模式扫描与自动注册入口增加 `isAlive() && !isDeadOrDying()` 守卫（`PetClearOnDeath.shouldSyncLivingState`），防止 `clearOnDeathWhitelist` 实体在约 20 tick 的死亡动画期间被重新登记写回磁盘。
- **降低死亡事件监听优先级**：将 `onLivingDeath` 从 `EventPriority.HIGHEST` 调整为 `EventPriority.LOWEST` 并忽略已取消事件；同时在 `tryStoreFatalPet` 中提前短路 `isNoReviveEntity`，避免其他模组取消死亡（如免死/替死机制）时被提前误清数据与治疗状态。
- **补全服务端内存与磁盘清理**：清理 `clearOnDeath` 宠物时同步清理 `localSyncCandidates`、跨主人目录旧文件与编队记录、`TeleportPetToPlayerPacket` 待处理召唤、`PetPresenceProbe` 待处理探测、`PetSyncTracker` 全部玩家指纹、`FtbTeamsCompat` 主人缓存及 `indexCache` / `forcedTrackingOwners`。
- **同步清除在线客户端缓存**：清理完成后主动向受影响的在线玩家推送 `SyncPetDataPacket.delete`，若编队成员变化则一并推送 `TeamDataPacket`，即时刷新宠物面板与召唤轮盘。

### 清理：移除两分支确认无用的死代码

- 清理 `trulybestfriends`、`PetEntitySnapshot`、`PetIOUtil`（已废弃的 `findSafeY` 重载簇）、`PetPresenceProbe`、`SyncPetDataPacket`、`TrulyScreen`、`IconNavigationButton`、`SortToggleButton`、`TrulyConstants` 中 0 引用的方法、字段、常量与未使用的 import，并新增 `ClearOnDeathCleanupSmokeTest` 回归测试。

### 调整：`noReviveWhitelist` 默认改用命名空间通配

- 默认值原来是三个具名条目（`modulargolems:metal_golem`、`humanoid_golem`、`dog_golem`），现合并为一条 `modulargolems:*`，该模组的其它傀儡（含附属或自定义的）也一并按「保留掉落物、不可复活」处理。
- 通配写法一直受支持（`EntityTypeListMatcher` 的 `namespace:*` 匹配，指令表里也早有说明），只是默认值没跟上；`autoRegisterBlacklist`、`clearOnDeathWhitelist`、`claimablePetWhitelist` 同理可写通配。
- **已存在的 `config/trulybestfriends-common.toml` 不会被自动改写**：列表值属于玩家配置，升级后仍保留原来的三条具名条目。想用通配需把这三行手动换成 `modulargolems:*`（或删掉该文件让模组重新生成）。

### 说明：复活锁 API 仅 1.21.1 提供

- 1.21.1 的 0.2.6 新增了 `TrulyBestFriendsApi`（`revivePet` / `setReviveLocked` / `isReviveLocked`）与 `PetStoredDeathEvent`，供兼容模组接管宠物的收纳死亡与复活流程。
- 这些是**纯对外钩子**：模组自身的界面、命令、配置里没有任何上锁入口，`PetStoredDeathEvent` 也没有订阅者，所以玩家可见行为与 0.2.5 一致。因此 1.20.1 不提供这套 API，两个版本的玩法不受影响。
- 1.20.1 的 `RevivePetPacket` 也保持原样（1.21.1 那版把它抽成了可复用的 `revivePet(ServerPlayer, UUID, boolean)`，只是内部重构，行为等价）。

### 调整：未选中的侧标签改到面板背景（empty.png）之下绘制

- 侧标签 `x = leftPos + 172`、宽 28，会压住面板右边缘 4px。未选中态原来和选中态一样画在面板之上，那 4px 盖在面板边缘上显得"浮着"。
- 现在 `TrulyScreen.render` 在 `g.blit(TEXTURE /* empty.png */, ...)` **之前**调 `SideTabButton.renderBehindPanel`：未选中的标签先画一层，面板背景再压上去，只露出伸到界面外的部分，像从背后伸出来。
- 选中态仍走正常控件渲染（贴合边缘）；`renderWidget` 里用 `renderingBehindPanel` 标志跳过控件层那一次，避免把未选中态又盖回面板上。注意 1.21 的 `AbstractWidget.render` 是 `final`，不能覆写，只能这样分流。

### 变更：1.21.1 的侧标签也改为自绘，两分支共用一份实现

- 之前 1.21.1 走 L2Tabs 的 `TabGroup(TabType.RIGHT, 8, false)` 托管、1.20.1 是自绘，两套代码两套边界行为（未选中标签是否可见、点当前页是否重建界面、竖排间距）。
- 现在统一为 `tab/SideTabButton`：`AbstractWidget` 子类，自己 `blit` 贴图、自己算位置（`界面宽 - 4`、`28 × 序号`）、自己处理点击与悬浮提示。**两分支这个文件逐字节一致**。
- L2Tabs 只剩顶部标签栏的「宠物」入口：`L2TabsIntegration` 只保留 `TrulyTab` 与 `createTabManager`，`SIDE_GROUP`、两个侧标签 token、`SideTabData`、`createSideTabManager`、`sideTabManager` 字段全部删除。
- 面板内的「队伍 / 单项」切换按钮（`SquadButton` / `DetailsButton`）与它们的 8x8 图标常量一并删除 —— 侧标签是自绘的，不再依赖 L2Tabs 是否安装。

### 调整：侧标签贴图改用 L2Tabs 3.0.6 的 28×24 版本

- 项目编译依赖的是 L2Tabs **3.0.5**，它的 `right/sel_0`、`des_0` 是 **32×28** 的分片，首片 `(0,0)` 是透明格、描边从 `(1,0)` 才开始，把标签排在界面最顶端时左上角会缺一格。
- L2Tabs **3.0.6**（1.21 分支）把这套图重画成了 **28×24**：首片第 0 行透明、第 1 行起就是白色高亮，白边把左上角整个包住。傀儡装配在 1.21.1 上看着完整，就是因为它依赖的是 3.0.6。
- 现在把 3.0.6 的 `right/{des,sel}_{0,2}.png` 共 4 张随模组打包（`assets/truly_best_friends/textures/gui/side_tab/side_{first,last}[_sel].png`），两分支都用 `blit` 自己画：尺寸 28×24、图标偏移 `x+6 / y+4`（3.0.6 的 `drawIcon` 值）。1.21.1 不再走 `blitSprite`，也就不受运行时 L2Tabs 版本影响；1.20.1 的自绘同款。
- 顺带修掉基类「只在选中时画背景」导致未选中标签看不见的问题。贴图版权见 `CREDITS.txt`。

### 修复：直接打开队伍页时客户端崩溃

- 队伍页现在能被右侧标签直接打开，第一帧渲染时服务端还没回 `TeamDataPacket`，`teamMembers` 是空的，`TrulyScreen.selectedTeamSlots()` 直接返回 `null`，`SquadSummonButton` 在渲染线程上调用 `.isEmpty()` 就 NPE 了（崩溃报告：`Rendering screen` → `SquadSummonButton.renderWidget`）。
- 这个空值以前不会出现 —— 队伍页只能从已经打开的界面里切过去，那时队伍数据早就到了。现在 `selectedTeamSlots()` 在数据未到时返回空表，召唤按钮只显示为不可用，回包后自动恢复。

### 变更：「单项 / 队伍」改为界面右侧竖排标签

- 面板里那两个切换小按钮已移除，改成宠物界面**右侧竖排**的两个标签：单项页图标用**世界瓶那张 16x16 贴图**（与召唤动画同一个资源），队伍页图标是当前选中队伍的旗帜（八色旗帜随队伍切换）。
- 1.20.1 的 L2Tabs（0.3.3）做不了侧标签 —— `TabType` 枚举里只有 `ABOVE`，`TabToken` 在构造里就把方向写死成 `ABOVE`，jar 里也只有顶部标签用的原版贴图。因此这两个标签由本模组自绘，**贴图取自傀儡装配的 `textures/gui/tabs.png`**（28x24 的 RIGHT 切片：首/中/末 × 选中/未选中）—— 它的首片左上角是闭合的，不会像 L2Tabs 的首片那样缺一格描边。位置沿用 `界面宽-4` / `24×序号`，图标偏移仍是 x+6 / y+5。贴图版权见 `CREDITS.txt`。

### 新增：无主友好生物认领（`claimablePetWhitelist`）

- 名单内的生物在**没有任何主人**时，可以用配置的手动注册物品（默认羽毛）右击、或直接骑上去，登记到自己名下；已经有主人的生物不会被抢走。
- 认领**不改写生物自身的 NBT** —— `setOwnerUUID` 只对带 `Owner` 字段的实体有效，而悦灵这类生物根本没有该字段。归属改落在本模组自己的快照目录 `<玩家UUID>/<宠物UUID>.nbt`，`getCompatOwnerUUID` 在实体自己说不清归属时由该目录兜底（内存映射，启动时扫一次盘，之后随快照写入/删除增量维护），所以收回、传送、治疗这些依赖归属的功能照常工作。
- 默认收录骆驼与悦灵（`minecraft:camel`、`minecraft:allay`）。`performanceMode` 下取消「骑乘认领」，右击认领照常可用；`maxPets` 上限、`autoRegisterBlacklist`、读取黑名单等既有判定不变。
- 新增 `/tbf claimablePetWhitelist`：把准星指向的生物类型加入名单并写盘。

### 修复：删除追踪失败时不再「点了没反应」

- 从标签页删除追踪后，客户端摘掉列表条目完全依赖服务端回送的 DELETE 包；`deletePetData` 返回 `false` 时这条包根本不会发出，玩家看到的就是按钮点了没反应、宠物还在列表里。
- 现在每个失败分支都会推一条界面警告（`PetWarningPacket` 类型 5 / 6）：读盘、找回、写盘失败 → 「删除失败，请稍后重试」；删除前「先把宠物释放回世界」失败 → 「删除失败：这里放不下它，换个位置再试」。后者宠物本身没丢，`Recalled` 已回滚。
- 卸载了宠物所属模组、或模组改过实体 id 之后，快照里的实体类型已不在注册表中，删除前的释放**必然**失败，记录会永久卡在列表里。新增 `canRestoreStoredPet` 预检：类型不存在时跳过释放、直接删数据，并在日志里留一条 warn。
- 服务端已经没有该宠物任何痕迹时（文件、待落盘快照、肩上、世界内实体都没有），不再静默返回，而是顺手回一个 DELETE 把客户端那条陈旧条目摘掉。
- `deletePetData` 增加带 `notify` 的重载：界面路径传 `true` 弹警告，存在性探测（`PetPresenceProbe`）传 `false` 走自己的汇总提示，避免重复打扰。1.20.1 与 1.21.1 使用同一份实现。

### 新增：生存模式下点击坐标可创建宠物临时路径点

- 安装 Xaero's Minimap 后，宠物标签页的坐标行在生存模式（没有传送能力）下变成可点击：悬停显示「点击创建临时路径点」，点击后在宠物最后已知位置生成一个以宠物名命名的临时路径点，小地图与世界地图上同时可见。
- 该点只活在当前会话：Xaero 的临时点不写盘（`WaypointIO` 显式跳过 `isTemporary()`），退出游戏即消失；玩家走到 10 格内自动删除；同一只宠物再次创建时旧点被顶掉，一只宠物最多一个点。
- 宠物被召唤走（轮盘召唤 / 快速召唤 / 宠物界面的召唤按钮）或被收回（按钮收回、Shift + 点击的区域收回、区域收回快捷键）时，它的临时点立刻删除——宠物已经离开原来标的位置，旧标记没有意义了。这一条必须显式触发：10 格判定算的是「玩家 ↔ 路径点」，召唤和收回挪的都是宠物、路径点没动，距离一点没变。区域收回在客户端不知道服务端最终收走了哪几只，按同一套距离口径把玩家身边该半径内的点一并清掉。
- 创造模式仍是原来的「点击传送到此处」，两种交互互斥。跨维度同样可建：落点挂到宠物所在维度自己的世界实例上，不会被塞进当前维度的集合；距离判定也只在同一维度内生效，免得换维度后坐标恰好凑巧靠近而误删。
- Xaero 无公开 API，路径点走反射（`compat/XaeroWaypointCompat`），签名按 xaerominimap 26.6.0 的 javap 结果固定；不装小地图、版本不匹配或只装了世界地图时功能静默关闭。1.20.1 与 1.21.1 共用同一份实现。
- 顺带修掉坐标行的悬停态残留：限时警告占据第二行时不再沿用上一帧的悬停标志，避免点警告文字仍触发传送。
- 装了 Xaero's World Map 时，路径点建好后会自动打开世界地图并把画面移动到该点；只装小地图时只生成路径点、不弹地图。写入后还要清掉 `shouldResetCameraPos`，否则第一帧就被拉回玩家位置。
- **相机坐标就是「地图当前显示维度」的方块坐标，不用再除任何比例。** `GuiMap` 里鼠标换算直接 `屏幕上偏移 / scale + cameraX` 再 `floor` 成方块坐标；Xaero 自己的「跳转到坐标」也是把玩家输入的整数原样写进 `cameraDestination`；`calculateDimDiv` 只用来把「别的维度的坐标」搬进当前显示维度（路径点、玩家、追踪玩家都用它换算）。所以按 `x / dimDiv` 写相机是错的：同维度 `dimDiv` 恒为 1，看着正常；跨维度它是 8 或 1/8，画面偏出一大截——这才是「同维度的点能居中、跨维度的不行」的真正原因。
- 跨维度跳转走世界地图自己的「自定义维度」通道：`MapWorld#setCustomDimensionId(目标维度)` + `MapProcessor#checkForWorldUpdate()`，也就是它维度下拉框点一下做的事。手写 `setFutureDimensionId` + `switchToFutureUnsynced` 绕过了这套状态，`MapProcessor#updateWorldSynced` 下一轮仍会把 `futureDimensionId` 重算回 `getPotentialDimId()`（自定义维度，没设就是玩家所在维度），视图和相机就这样错开。
- 维度切换是地图线程异步做的（要读存档、扫区域），所以开图后每 tick 观察 `getCurrentDimensionId()`：等它变成目标维度再把相机写上去；写完后连看几 tick，被 render 的比例修正推走了就再写一次，连续几次稳住才收手。等不到（玩家提前关图、或 5 秒内没切完）就放弃定位，路径点本身早已建好。
- 写相机时连 `prevPlayerDimDiv` 一起对齐：`GuiMap#render` 里有 `else if (prevPlayerDimDiv != 0 && playerDimDiv != prevPlayerDimDiv) { cameraX = cameraX - 玩家X/旧div + 玩家X/新div; }`——「比例变了就把相机按玩家位移平移」，目的是让玩家在屏幕上不动，正好和「让目标点居中」冲突。预先写成同一个值，它判定「比例没变」，这段就不触发。
- 打开地图前会先关掉世界地图的「相机跟随玩家」开关（`GuiMap.attachedCamera`，一个 `static` 字段）。它开着时 `GuiMap#render` 每帧都用 `if (shouldResetCameraPos || attachedCamera)` 把相机重置到玩家，写进去的 cameraX/cameraZ 当场被覆盖——表现就是「地图打开了，但画面没挪到路径点」。Xaero 自己的「跳转到坐标」在设置目标前也是这么做的。
- 绝不自己用 `createDimensionUnsynced` 造 `MapDimension`：造出来的没跑过 `updateFutureAutomaticUnsynced(...)`，两个多世界字段都是 null，世界地图线程随后在 `MapProcessor#updateWorldSynced` 里对 `getFutureMultiworldUnsynced()` 的返回值调 `.equals`，NPE 会被它自己的 `CrashHandler` 升级成整局崩溃（实测 xaeroworldmap 1.47.0 / xaeroplus 2.37.2）。走 `checkForWorldUpdate()` 就由它自己创建并初始化，没去过的维度也能正常显示。
- 副作用与官方维度下拉框一致：地图会停在被点开的维度，直到玩家自己切回（下拉框里带 `(auto)` 的那项是玩家所在维度）。

### 兼容：万法皆通（锚定核心）不再拦截本模组的快照与收回

- 女仆戴着「锚定核心」时，万法皆通会把本模组的 `PetEntitySnapshot` 当作非法调用者：序列化时整个 NBT 被清空（快照只剩 `id`、血量、归属等几个键，还会覆盖掉真文件），`discard()` 被取消（收回后女仆仍留在世界里，磁盘却记成已收回）。
- 万法皆通自 `81089c6` 起提供 `AnchorCoreWhitelist`，现通过反射把 `com.whidte.trulybestfriends` 注册为可信调用者，序列化与移除都会被放行。
- 不引入编译期依赖：未安装时静默跳过，版本过旧或该分支尚未提供该 API 时在日志里留一条提示，其余功能不受影响。1.20.1 与 1.21.1 使用同一份实现。

### 变更：轮盘中心宠物名字号缩小

- 中心宠物名原先用原生 9px 字号绘制，比下方两条提示文字（0.5 倍 = 4.5px）大了一倍。现按 0.75 倍绘制（约 6.75px），三层文字形成主次。
- 名称的遮挡框收在中心徽记（50px）以内，左右各内缩 3px 即 44px；字号缩小后同一个框里能容纳的字数从约 4 个汉字增加到约 6 个。名称块底边仍与「松开召唤 / 选择宠物」齐平在 `cy+11`。

## v0.2.5

**对应构建**：`trulybestfriends-0.2.5-1.21.1.jar`（Minecraft 1.21.1 / NeoForge 21.1.228+）
· `trulybestfriends-0.2.5.jar`（Minecraft 1.20.1 / Forge 47.4.20+）

### 修复：轮盘半透明斜面被当成不透明

- 1.21.1 的 `GuiGraphics.innerBlit` 是立即绘制、不经过 `RenderType`，也不自己开关混合，而 `position_tex` 着色器只丢弃 `a==0` 的像素——原先只给徽记那一层开了混合，指针与外环上 40% / 50% 的斜面会显示成实心白块与实心黑块。现三层贴图统一在开启混合的状态下绘制。

### 修复：轮盘打开时无法潜行与疾跑

- 轮盘打开期间按 Shift / Ctrl 毫无反应。根因是 NeoForge / Forge 把前进、跳跃、潜行、疾跑这些移动类按键的冲突上下文设成了 `IN_GAME`（`isActive()` 就是「当前没有界面」），而 `KeyMapping.isDown()` 是 `isDown && 冲突上下文生效`，所以界面一开，这两个键的 `isDown()` 恒为 false，光把状态写进按键映射没有任何效果——界面前进 / 跳跃之所以还能用，是因为它们由 `MovementInputUpdateEvent` 直接写进 `Input`。现在轮盘打开时把潜行 / 疾跑临时切到 `UNIVERSAL` 上下文，关闭时还原。
- 同步改为边沿触发：只在物理按键状态真正变化时推给原版一次，避免潜行 / 疾跑在开启「切换」模式时被每 tick 反复翻转。
- 打开界面的瞬间已经被按住的键只补一次（切换模式下的状态本来就会被保留），不会被反向切掉。

### 变更：轮盘径向底图改为 1:1 居中

- 轮盘中心的径向压暗底图原先按 480×480 放大绘制，在缩放 3 的 1080p 窗口里几乎糊满整个逻辑画布。现改为按贴图原尺寸 128×128 绘制并居中，只在轮盘正后方留一层柔光阴影，八个宠物槽与界面边缘不再被压暗。

### 文案

- 动作标签精简：「收回该实体 / 放出该实体 / 该实体已死亡」→「收回 / 放出 / 已死亡」，「实体超出收回距离」→「超出收回距离」，英文同步为 `Recall` / `Summon` / `Dead` / `Out of range`。
- 群体收回提示改为「%s 格范围内群体收回（可通过滚轮切换范围）」，英文补上括号前的空格。
- 队伍选择器标题「当前队伍 / Current Team」简化为「队伍 / Team」。

## v0.2.4.1

**对应构建**：`trulybestfriends-0.2.4.1-1.21.1.jar`（Minecraft 1.21.1 / NeoForge 21.1.228+）
· `trulybestfriends-0.2.4.1.jar`（Minecraft 1.20.1 / Forge 47.4.20+）

### 修复：队伍选择无法切换

- 修复队伍选择器点其他颜色旗帜「闪一下就回到原队」的问题。v0.2.4 为 `team.nbt` 加的「内容没变就不写盘」优化，把规范化结果与**已被就地改写的内存数据**相比较，比对恒等，于是选中队伍、把宠物放进末尾槽位、轮盘召唤记录等改动全都没有落盘；而服务端紧接着又从文件读回权威快照，读到的仍是旧值，客户端因此被拉回原来那支队伍。
- 修复展开的队伍选择面板会被渲染帧用旧的鼠标坐标误收起，导致点击旗帜没有反应的问题。

### 性能优化

- 周期性宠物落盘改为按 tick 限额分批写入（每 tick 最多 4 只），多只宠物同时移动时不再于单个 tick 内批量写盘；登出、关服、主人变更等路径仍即时全额落盘。
- 复活保护表为空时跳过每 tick 的扫描。
- 打开宠物界面时，存在性探测复用同一轮已解析的宠物快照，省掉第二轮读盘。
- 同步包分片前先用 NBT 负载的保守上界判断「肯定放得下」，省掉一次仅为量尺寸的完整编码；遇到未知标签类型仍回退到精确编码。
- 未启用搜索时不再解析每只宠物的显示名组件。

### 其他

- 断开连接时清空客户端持有的宠物 / 队伍快照与「界面关闭期间」缓存的同步包，避免切换服务器后残留过期数据。
- 关闭界面时一并清理预览实体。

## v0.2.4

**对应构建**：`trulybestfriends-0.2.4-1.21.1.jar`（Minecraft 1.21.1 / NeoForge 21.1.228+）
· `trulybestfriends-0.2.4.jar`（Minecraft 1.20.1 / Forge 47.4.20+）

### 宠物列表排序

- 新增排序依据选择器，可按 **优先级**、**注册时间**、**当前生命值** 排序宠物列表。
- 新增**升序 / 降序**方向切换，与排序依据合并为一个切换按钮，避免面板控件拥挤。
- 「注册时间」使用登记时写入的时间戳字段记录，而不是文件创建时间，因此复制存档、迁移目录都不会打乱顺序。
- 「当前生命值」按**当前生命值 ÷ 最大生命值**的比例排序：已死亡的宠物比例记 0，已收回但满血的宠物比例记 1。

### 群体收回（范围收回）

- 新增独立快捷键，**按住时滚动滚轮**可实时调整收回半径（1~16 格，默认 8 格）。
- 按住快捷键期间在屏幕内显示范围预览。
- 只收回属于玩家自己的宠物，不会误收他人的宠物。
- 收回完成后在聊天栏列出被收回的宠物名称。

### 聊天栏宠物名可点击

- 群体收回提示中的宠物名变为**可左键点击**，点击直接打开该宠物的管理界面。

### `/tbf open` 命令与 TAB 补全

- 新增 `/tbf open <uuid>` 命令，可直接打开指定宠物的管理界面。
- `<uuid>` 参数支持 **TAB 补全**，补全列表按距离排序并截断，并标注「准星 / X 格 / 你的宠物」。
- 对不属于自己的宠物会给出明确提示，而不是静默失败。

### 收回 / 召唤粒子效果

- 收回与召唤宠物时新增粒子效果。

### 宠物归属字段规范化

- 归属信息改用模组独立字段 `TBF_OwnerUUID`；旧字段仍可读取，作为向后兼容。
- 读取旧字段时只接受字符串类型，避免把其他类型的同名数据误判为归属信息。
- 修复了部分模组实体在收回后丢失「已招募」状态的问题。

### 宠物存在性精确探测（可配置）

- 新增配置项 `presenceProbeWhitelist`（默认关闭）：为名单内的实体类型执行存在性精确探测。
- 打开管理界面时逐只确认宠物是否**真实存在于世界中**，并且能区分「区块未加载」与「已彻底不存在」两种情况。
- 确认已不存在的宠物会自动从宠物列表、磁盘数据与内存缓存中一并清理，并在聊天栏报告清理数量。
- 名单同样支持 `命名空间:*` 通配写法。

### 实体类型名单支持命名空间通配

- 三个名单配置项（`autoRegisterBlacklist`、`noReviveWhitelist`、`clearOnDeathWhitelist`）统一支持
  `命名空间:*` 通配条目，例如 `some_mod:*` 可一次屏蔽整个模组的实体类型。
- 三个名单的判定逻辑合并到同一处，通配与原有的精确匹配行为完全一致。

### 兼容性修复

- 修复 Minecraft 1.21.1 上的两处运行期崩溃（模组加载阶段的事件总线注册、粒子效果注册）。
- 群体收回与单只收回统一距离判定口径，并兼容 Sable 子维度坐标（仅 1.21.1）。

---

## 历史版本

| 版本 | 主要内容 |
| --- | --- |
| v0.2.4 | 宠物列表排序、群体收回与存在性探测 |
| v0.2.3 | 优化宠物数据落盘，消除服务端 tick 卡顿 |
| v0.2.2 | 修复轮盘召唤在未加载区块失败的问题 |
| v0.2.1 | 队伍同步与标签页按钮重构、悬停提示与文档更新 |
| v0.2.0.1 | 防群殴限制与队伍轮盘交互完善 |
| v0.2.0 | 队伍编队、召唤轮盘与快捷操作完善 |
