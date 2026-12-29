package com.whidte.trulybestfriends.tab;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import com.whidte.trulybestfriends.Config;
import com.whidte.trulybestfriends.api.client.TrulyBestFriendsClientApi;
import com.whidte.trulybestfriends.api.client.TrulySideTabContext;
import com.whidte.trulybestfriends.api.client.TrulySideTabExtension;
import com.whidte.trulybestfriends.client.PetWaypointTracker;
import com.whidte.trulybestfriends.compat.JadeCompat;
import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.compat.SableCompat;
import com.whidte.trulybestfriends.compat.XaeroWaypointCompat;
import com.whidte.trulybestfriends.compat.XaeroWorldMapCompat;
import com.whidte.trulybestfriends.network.BoundRecallGroup;
import com.whidte.trulybestfriends.network.ConvertRecalledGolemToItemPacket;
import com.whidte.trulybestfriends.network.PetTeamData;
import com.whidte.trulybestfriends.network.PetIOUtil;
import com.whidte.trulybestfriends.network.RequestPetDataPacket;
import com.whidte.trulybestfriends.network.RequestTeamDataPacket;
import com.whidte.trulybestfriends.network.SetTeamMemberPacket;
import com.whidte.trulybestfriends.network.SyncPetDataPacket;
import com.whidte.trulybestfriends.network.TeamDataPacket;
import com.whidte.trulybestfriends.network.TeleportToPetPacket;
import com.whidte.trulybestfriends.network.UnbindRecalledGroupPacket;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import org.joml.Quaternionf;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.whidte.trulybestfriends.tab.TrulyConstants.*;
import static com.whidte.trulybestfriends.tab.RenderHelper.*;

public class TrulyScreen extends Screen {

	protected int leftPos, topPos, imageWidth, imageHeight;

	// --- 状态 ---
	List<UUID> petUuids = new ArrayList<>();
	Map<UUID, CompoundTag> petNbtCache = new LinkedHashMap<>();
	private final PreviewEntityCache previewCache = new PreviewEntityCache();
	Map<UUID, Integer> petPriorities = new LinkedHashMap<>();
	Map<UUID, Long> cooldowns = new java.util.HashMap<>();
	long serverTimeOffsetMs = 0L;
	int selectedPetIndex = -1;
	int scrollOffset = 0;
	float currentScale = 17;
	/**
	 * 当前选中实体自动计算出的缩放值；滚轮缩放的
	 * 边界按比例由此值推导，使每个
	 * 实体（微小宠物或巨型龙）都拥有相同的相对缩放范围。
	 */
	float referenceScale = 17;
	float rotX = DEFAULT_ROT_X;
	float rotY = DEFAULT_ROT_Y;
	boolean isDraggingEntity = false;
	boolean isDraggingScrollbar = false;
	boolean sortNeeded = false;
	/** 列表当前的排序依据。 */
	private ListSortMode sortMode = ListSortMode.PRIORITY;
	/** 列表当前的排序方向：true 为升序（优先级数值小的在前，或注册时间早的在前）。 */
	private boolean sortAscending = true;
	int tickCounter = 0;
	UUID deletePromptUuid;
	HealButton healButton;
	DeleteButton deleteButton;
	ActionButton actionButton;
	SummonToPlayerButton summonToPlayerButton;
	IconNavigationButton detailsSidebarButton;
	IconNavigationButton fullscreenButton;
	private final PetDetailsSidebar detailsSidebar = new PetDetailsSidebar();
	private final List<Renderable> topTabWidgets = new ArrayList<>();
	private int sidebarShiftX = 0;
	private boolean fullscreenMode;
	private boolean preserveDataOnInit;
	private UUID preservedSelectionOnInit;
	// 动态布局字段（由 computeLayout() 计算；紧凑模式下列表/滚动条/编队坐标由 leftPos 动态推导）
	private int gridColumns = COLUMNS;
	private int gridRows = MAX_VISIBLE / COLUMNS;
	private int autoMaxColumns = COLUMNS;
	private int maxVisible = MAX_VISIBLE;
	private int leftPaneX, leftPaneY, leftPaneW, leftPaneH;
	private int previewBoxX, previewBoxY, previewBoxW, previewBoxH;
	private int healthBarX, healthBarY, healthBarMiddleW = BAR_MIDDLE_WIDTH;
	private int detailsBoxX, detailsBoxY, detailsBoxW, detailsBoxH;
	private int rightPaneX, rightPaneY, rightPaneW, rightPaneH;
	private int gridFrameX, gridFrameY, gridFrameW, gridFrameH;
	private int fsListPanelX, fsListPanelY, fsGridClipLeft, fsGridClipTop, fsGridClipRight, fsGridClipBottom;
	private int fsScrollbarX, fsScrollbarY, fsScrollbarH;
	private int fsSquadGridX, fsSquadGridY;
	private int toolbarControlY, toolbarColsBtnX;
	private int toolbarSearchToggleX, toolbarSearchX, toolbarSearchW;
	private int toolbarSortDropX, toolbarSortDropW, toolbarSortBtnX;
	private static final int GRID_COLS_BUTTON_W = 18;
	private SpeciesDropdown speciesFilterButton;
	CompactDropdown<ListSortMode> sortModeDropdown;
	GridColumnsButton gridColsButton;
	IconNavigationButton sortButton;
	/** 面板右侧竖排的页面标签（自绘，不经过 L2Tabs）。 */
	SideTabButton petsSideTab;
	SideTabButton squadSideTab;
	private final List<SideTabButton> customSideTabs = new ArrayList<>();
	private final @org.jetbrains.annotations.Nullable ResourceLocation activeCustomTabId;
	private int customTabAreaX, customTabAreaY, customTabAreaW, customTabAreaH;
	private UUID lastNotifiedCustomTabPet;
	private CompoundTag lastNotifiedCustomTabNbt;
	SquadSummonButton squadSummonButton;
	TeamSelectorButton teamSelectorButton;
	boolean squadMode = false;
	private int selectedTeamIndex;
	private final Map<String, Map<Integer, UUID>> teamMembers = new java.util.HashMap<>();
	private final Map<String, Integer> teamAreaRecallSlots = new java.util.HashMap<>();
	private int teamCapacity = Config.maxPendingSummons;
	private boolean squadDragPending;
	private boolean squadDragConsumed;
	private boolean squadDragging;
	private boolean squadDragFromGrid;
	private boolean squadDragAreaRecall;
	private UUID squadDragUuid;
	private int squadDragSourceSlot = -1;
	private double squadDragStartX;
	private double squadDragStartY;
	private final HoverDelay emptySlotHoverDelay = new HoverDelay();
	private final HoverDelay areaRecallSlotHoverDelay = new HoverDelay();
	private final Map<UUID, CachedGolemTooltip> golemTooltipCache = new java.util.HashMap<>();
	private final List<Renderable> renderDropdowns = new ArrayList<>(2);
	private final List<TabWidget> tooltipWidgets = new ArrayList<>(6);
	private int nbtCacheRevision;
	private UUID cachedBoundGroupId;
	private int cachedBoundGroupRevision = -1;
	private List<Component> cachedBoundGroupNames = List.of();
	private String cachedXaeroDimKey;
	private long cachedXaeroCheckMs;
	private boolean cachedXaeroHasWorld;
	private Class<?> cachedTabManagerClass;
	private java.lang.reflect.Method cachedTabTooltipMethod;
	private boolean cachedTabTooltipLookupDone;

	private static final java.util.Set<String> NON_VISUAL_UPDATE_KEYS = java.util.Set.of(
			"Pos", "Dimension", "Health", "AbsorptionAmount", "Lost", "Rideable", "TBF_HealData",
			"TBF_HasReviveItems", "TBF_Attributes", "TBF_AttributeDetails",
			"LastDeathTime", "TBF_LastDeathTime", "TBF_SubLevelId", "TBF_WorldPos",
			"TBF_BoundGroup", "TBF_BoundParent", "TBF_BoundOrder");

	private record CachedGolemTooltip(CompoundTag nbtRef, ItemStack stack) {
	}

	private EditBox searchBox;
	private boolean searchMode;
	private String speciesFilter = "";
	private String searchQuery = "";
	String tpDimKey;
	int tpX, tpY, tpZ;
	UUID tpSubLevelId;
	boolean coordsHovered;
	/** 生存模式下鼠标悬停在坐标上（装了 Xaero's Minimap 时改为创建临时路径点）。 */
	boolean waypointHovered;
	/** 鼠标悬停在已收回傀儡的“变回物品请点击”提示行上。 */
	boolean convertToItemHovered;
	/** 鼠标悬停在“已绑定收回”状态字样上。 */
	boolean boundRecalledHovered;
	/** 鼠标悬停在已绑定收回宠物的“解绑请点击”提示行上。 */
	boolean unbindBoundHovered;
	private int reviveCostSlotX, reviveCostSlotY, reviveCostSlotSize;
	private ItemStack reviveCostSlotIcon;
	private int reviveCostSlotOwned, reviveCostSlotRequired;
	private boolean reviveCostSlotEnough;
	int areaRecallRange = Config.areaRecallDefaultRange;
	Component warningText;
	long warningUntil;
	UUID warningUuid;

	/** 界面打开前收到的全量列表批次。在 init() 时按顺序应用。 */
	private static final List<SyncPetDataPacket> pendingSyncPackets = new ArrayList<>();

	/** 界面关闭期间收到的最新队伍数据。在下一次 init() 时应用。 */
	private static TeamDataPacket pendingTeamData;

	/** 当前分批全量列表快照之前的缓存状态。 */
	private Map<UUID, CompoundTag> fullListPreviousNbt;
	private Map<UUID, CompoundTag> pendingFullListNbt;
	private Map<UUID, Integer> pendingFullListPriorities;

	/**
	 * 调用 saveSelectionThenReload 时被选中的宠物 UUID。
	 * 供 applySyncPacket(MODE_FULL_LIST) 用于还原选中项。
	 */
	private UUID lastRequestedSelection;

	/**
	 * 界面首次 init 时要选中的宠物 UUID。由「已被收回」消息里点击名字打开时写入，
	 * 在 saveSelectionThenReload 里消费一次后清空，避免影响后续的列表刷新。
	 */
	private UUID initialSelection;

	public Object tabManager;

	// --- 构造函数 ---
	public TrulyScreen(Component title) {
		this(title, null, false);
	}

	/**
	 * @param initialSelection 打开后要选中的宠物；为 null 时沿用列表首项。
	 */
	public TrulyScreen(Component title, UUID initialSelection) {
		this(title, initialSelection, false);
	}

	/**
	 * @param squadMode 是否为「队伍」页。两个页面是各自独立的界面实例，
	 *                  通过右侧竖排的 L2Tabs 标签互相切换（没有 L2Tabs 时用面板内按钮）。
	 */
	public TrulyScreen(Component title, UUID initialSelection, boolean squadMode) {
		this(title, initialSelection, squadMode, null);
	}

	public TrulyScreen(Component title, UUID initialSelection, boolean squadMode,
			@org.jetbrains.annotations.Nullable ResourceLocation customTabId) {
		super(title);
		this.fullscreenMode = PetDetailsSidebar.isFullscreen();
		this.imageWidth = COMPACT_WIDTH;
		this.imageHeight = COMPACT_HEIGHT;
		this.initialSelection = initialSelection;
		this.activeCustomTabId = customTabId;
		this.squadMode = customTabId == null && squadMode;
	}

	@org.jetbrains.annotations.Nullable
	ResourceLocation getActiveCustomTabId() {
		return activeCustomTabId;
	}

	@org.jetbrains.annotations.Nullable
	private TrulySideTabExtension getActiveCustomTab() {
		return TrulyBestFriendsClientApi.findSideTab(activeCustomTabId);
	}

	private TrulySideTabContext buildCustomTabContext() {
		UUID selUuid = getSelectedUuid();
		CompoundTag selNbt = getSelectedNbt();
		LivingEntity preview = selUuid != null ? getPreviewEntity(selUuid) : null;
		return new TrulySideTabContext(
				this, font(), fullscreenMode,
				customTabAreaX, customTabAreaY, customTabAreaW, customTabAreaH,
				selUuid, selNbt, preview);
	}

	private void notifyCustomTabSelectionIfNeeded() {
		TrulySideTabExtension ext = getActiveCustomTab();
		if (ext == null) return;
		UUID selUuid = getSelectedUuid();
		CompoundTag selNbt = getSelectedNbt();
		if (!java.util.Objects.equals(lastNotifiedCustomTabPet, selUuid) || lastNotifiedCustomTabNbt != selNbt) {
			lastNotifiedCustomTabPet = selUuid;
			lastNotifiedCustomTabNbt = selNbt;
			ext.onSelectionChanged(selUuid, selNbt);
		}
	}

	boolean isFullscreenMode() {
		return fullscreenMode;
	}

	int nbtCacheRevision() {
		return nbtCacheRevision;
	}

	void markNbtCacheMutated() {
		nbtCacheRevision++;
	}

	void toggleFullscreen() {
		UUID current = getSelectedUuid();
		if (current == null) current = lastRequestedSelection;
		fullscreenMode = !fullscreenMode;
		PetDetailsSidebar.setFullscreen(fullscreenMode);
		detailsSidebar.resetHover();
		collapseToolbarDropdowns(null);
		if (teamSelectorButton != null) teamSelectorButton.collapse();
		preserveDataOnInit = true;
		preservedSelectionOnInit = current;
		this.setFocused(null);
		this.rebuildWidgets();
	}

	private void collapseToolbarDropdowns(Object except) {
		if (speciesFilterButton != null && speciesFilterButton != except) speciesFilterButton.collapse();
		if (sortModeDropdown != null && sortModeDropdown != except) sortModeDropdown.collapse();
	}

	int autoMaxColumns() {
		return autoMaxColumns;
	}

	void applyGridColumnsChange(int newCols) {
		PetDetailsSidebar.setFullscreenGridCols(newCols);
		collapseToolbarDropdowns(null);
		preserveDataOnInit = true;
		preservedSelectionOnInit = getSelectedUuid() != null ? getSelectedUuid() : lastRequestedSelection;
		this.setFocused(null);
		this.rebuildWidgets();
	}

	private int listPanelX() {
		return fullscreenMode ? fsListPanelX : this.leftPos + LIST_PANEL_OFFSET_X;
	}

	private int listPanelY() {
		return fullscreenMode ? fsListPanelY : this.topPos + LIST_PANEL_OFFSET_Y;
	}

	private int gridClipLeft() {
		return fullscreenMode ? fsGridClipLeft : this.leftPos + LIST_PANEL_OFFSET_X;
	}

	private int gridClipTop() {
		return fullscreenMode ? fsGridClipTop : this.topPos + LIST_PANEL_OFFSET_Y;
	}

	private int gridClipRight() {
		return fullscreenMode ? fsGridClipRight
				: this.leftPos + LIST_PANEL_OFFSET_X + ENTRY_WIDTH + (COLUMNS - 1) * ENTRY_COLUMN_STEP;
	}

	private int gridClipBottom() {
		return fullscreenMode ? fsGridClipBottom : this.topPos + LIST_PANEL_OFFSET_Y + LIST_PANEL_HEIGHT;
	}

	private int scrollbarX() {
		return fullscreenMode ? fsScrollbarX : this.leftPos + SCROLLBAR_OFFSET_X;
	}

	private int scrollbarY() {
		return fullscreenMode ? fsScrollbarY : this.topPos + LIST_PANEL_OFFSET_Y;
	}

	private int scrollbarH() {
		return fullscreenMode ? fsScrollbarH : LIST_PANEL_HEIGHT;
	}

	private int squadGridX() {
		return fullscreenMode ? fsSquadGridX : this.leftPos + SQUAD_GRID_X;
	}

	private int squadGridY() {
		return fullscreenMode ? fsSquadGridY : this.topPos + SQUAD_GRID_Y;
	}

	private void computeLayout() {
		if (!fullscreenMode) {
			this.imageWidth = COMPACT_WIDTH;
			this.imageHeight = COMPACT_HEIGHT;
			this.leftPos = (this.width - this.imageWidth) / 2;
			this.topPos = (this.height - this.imageHeight) / 2;
			this.gridColumns = COLUMNS;
			this.gridRows = MAX_VISIBLE / COLUMNS;
			this.maxVisible = MAX_VISIBLE;
			this.healthBarMiddleW = BAR_MIDDLE_WIDTH;
			this.customTabAreaX = this.leftPos + 7;
			this.customTabAreaY = this.topPos + 6;
			this.customTabAreaW = 162;
			this.customTabAreaH = 68;
			return;
		}

		int sideTabReserve = SideTabButton.TAB_WIDTH - 4;
		int maxW = Math.max(240, this.width - FULLSCREEN_MARGIN_X * 2 - sideTabReserve);
		int maxH = Math.max(166, this.height - FULLSCREEN_MARGIN_TOP - FULLSCREEN_MARGIN_BOTTOM);

		// 先按窗口最大可用宽度计算自动最大列数，再根据用户选择的列数收缩全屏 GUI 宽度。
		int fixedHorizontalOverhead = FULLSCREEN_PANEL_PAD * 2 + FULLSCREEN_LEFT_PANE_WIDTH
				+ FULLSCREEN_PANE_GAP + 12;
		int maxGridInnerW = Math.max(ENTRY_WIDTH, maxW - fixedHorizontalOverhead);
		autoMaxColumns = Math.max(1, (maxGridInnerW - 1) / ENTRY_COLUMN_STEP);
		int prefCols = PetDetailsSidebar.getFullscreenGridCols();
		gridColumns = (prefCols > 0 && autoMaxColumns >= 3)
				? Mth.clamp(prefCols, 3, autoMaxColumns) : autoMaxColumns;

		if (gridColumns < autoMaxColumns) {
			int colsPixelW = gridColumns * ENTRY_COLUMN_STEP + 1;
			int desiredRightPaneW = Math.max(146, colsPixelW + 14);
			int desiredTotalW = FULLSCREEN_PANEL_PAD * 2 + FULLSCREEN_LEFT_PANE_WIDTH
					+ FULLSCREEN_PANE_GAP + desiredRightPaneW;
			this.imageWidth = Math.min(maxW, desiredTotalW);
		} else {
			this.imageWidth = maxW;
		}
		this.imageHeight = maxH;
		this.leftPos = Math.max(FULLSCREEN_MARGIN_X, (this.width - (this.imageWidth + sideTabReserve)) / 2);
		this.topPos = FULLSCREEN_MARGIN_TOP
				+ Math.max(0, (this.height - FULLSCREEN_MARGIN_TOP - FULLSCREEN_MARGIN_BOTTOM - this.imageHeight) / 2);

		// 左栏固定 150px
		leftPaneX = this.leftPos + FULLSCREEN_PANEL_PAD;
		leftPaneY = this.topPos + FULLSCREEN_PANEL_PAD;
		leftPaneW = FULLSCREEN_LEFT_PANE_WIDTH;
		leftPaneH = this.imageHeight - FULLSCREEN_PANEL_PAD * 2;

		TrulySideTabExtension activeCustom = getActiveCustomTab();
		if (activeCustom != null) {
			int desiredH = activeCustom.preferredFullscreenHeight(leftPaneH);
			int customH = Mth.clamp(desiredH, 96, Math.max(96, leftPaneH - 52));
			customTabAreaX = leftPaneX;
			customTabAreaY = leftPaneY;
			customTabAreaW = leftPaneW;
			customTabAreaH = customH;
			detailsBoxX = leftPaneX;
			detailsBoxY = leftPaneY + customH + 4;
			detailsBoxW = leftPaneW;
			detailsBoxH = Math.max(48, (leftPaneY + leftPaneH) - detailsBoxY);
		} else if (!squadMode) {
			previewBoxX = leftPaneX;
			previewBoxY = leftPaneY;
			previewBoxW = FULLSCREEN_PREVIEW_W;
			previewBoxH = Mth.clamp(leftPaneH / 3, 54, 76);
			healthBarX = leftPaneX;
			healthBarY = previewBoxY + previewBoxH + 5;
			healthBarMiddleW = leftPaneW - 12 - 10;
			int summonY = healthBarY + 12;
			detailsBoxX = leftPaneX;
			detailsBoxY = summonY + 24;
			detailsBoxW = leftPaneW;
			detailsBoxH = Math.max(36, (leftPaneY + leftPaneH) - detailsBoxY);
		} else {
			fsSquadGridX = leftPaneX + 74;
			fsSquadGridY = leftPaneY + 6;
			detailsBoxX = leftPaneX;
			detailsBoxY = leftPaneY + FULLSCREEN_SQUAD_HEADER_H + 4;
			detailsBoxW = leftPaneW;
			detailsBoxH = Math.max(36, (leftPaneY + leftPaneH) - detailsBoxY);
		}

		// 右栏流式自适应宽度
		rightPaneX = leftPaneX + leftPaneW + FULLSCREEN_PANE_GAP;
		rightPaneY = leftPaneY;
		rightPaneW = Math.max(96, (this.leftPos + this.imageWidth - FULLSCREEN_PANEL_PAD) - rightPaneX);
		rightPaneH = leftPaneH;

		// 网格内嵌框（覆盖整个右栏高度，包含顶部工具栏深色标题带，使遮罩上下与主面板边距完全对称）
		gridFrameX = rightPaneX;
		gridFrameY = rightPaneY;
		gridFrameW = rightPaneW;
		gridFrameH = Math.max(ENTRY_HEIGHT + 18, rightPaneH);

		// 工具栏位于内嵌框顶部深色条带内（y = gridFrameY + 1 .. gridFrameY + 16）
		// 左侧：全屏切换 + 列数点击/滚轮切换；右侧：搜索切换/搜索框/筛选框 + 排序下拉 + 排序方向按钮
		toolbarControlY = gridFrameY + 2;
		toolbarColsBtnX = gridFrameX + 3 + FULLSCREEN_BUTTON_SIZE + 2;
		int leftGroupEnd = toolbarColsBtnX + GRID_COLS_BUTTON_W + 3;

		toolbarSortBtnX = gridFrameX + gridFrameW - 3 - SORT_BUTTON_SIZE;
		int gap = LIST_CONTROL_GAP_X;
		int avail = Math.max(48, (toolbarSortBtnX - gap) - (leftGroupEnd + SEARCH_TOGGLE_SIZE + gap));
		toolbarSortDropW = Mth.clamp(avail * 42 / 100, 38, 60);
		toolbarSearchW = Math.min(84, Math.max(28, avail - toolbarSortDropW - gap));
		toolbarSortDropX = toolbarSortBtnX - gap - toolbarSortDropW;
		toolbarSearchX = toolbarSortDropX - gap - toolbarSearchW;
		toolbarSearchToggleX = toolbarSearchX - gap - SEARCH_TOGGLE_SIZE;

		fsScrollbarX = gridFrameX + gridFrameW - 2 - SCROLLBAR_WIDTH;
		fsScrollbarY = gridFrameY + 16;
		fsScrollbarH = Math.max(SCROLLBAR_THUMB_HEIGHT, (gridFrameY + gridFrameH - 2) - fsScrollbarY);
		fsGridClipLeft = gridFrameX + 2;
		fsGridClipTop = gridFrameY + 16;
		fsGridClipRight = fsScrollbarX - 2;
		fsGridClipBottom = gridFrameY + gridFrameH - 2;

		int gridInnerW = Math.max(ENTRY_WIDTH, fsGridClipRight - fsGridClipLeft);
		int gridInnerH = Math.max(ENTRY_HEIGHT, fsGridClipBottom - fsGridClipTop);
		gridRows = Math.max(1, (gridInnerH - 1) / ENTRY_ROW_STEP);
		maxVisible = gridColumns * gridRows;

		int usedW = gridColumns * ENTRY_COLUMN_STEP + 1;
		fsListPanelX = fsGridClipLeft + Math.max(0, (gridInnerW - usedW) / 2);
		fsListPanelY = fsGridClipTop;
	}

	/** 当前是否为「队伍」页；L2Tabs 用它决定右侧哪个标签处于选中态。 */
	boolean isSquadMode() {
		return squadMode;
	}

	net.minecraft.client.gui.Font font() {
		return this.font;
	}

	/** 为 L2Tabs TabManager 暴露受保护的 addRenderableWidget。 */
	public <T extends net.minecraft.client.gui.components.events.GuiEventListener & net.minecraft.client.gui.components.Renderable & net.minecraft.client.gui.narration.NarratableEntry> T addWidgetPublic(
			T widget) {
		topTabWidgets.add(widget);
		return this.addRenderableWidget(widget);
	}

	// === 选中辅助方法 ===

	UUID getSelectedUuid() {
		if (selectedPetIndex < 0 || selectedPetIndex >= petUuids.size())
			return null;
		return petUuids.get(selectedPetIndex);
	}

	/** 由 PetWarningPacket（客户端线程）调用，在坐标位置显示限时警告。 */
	public void showWarning(Component msg, UUID uuid) {
		this.warningText = msg;
		this.warningUntil = System.currentTimeMillis() + 3000;
		this.warningUuid = uuid;
	}

	/**
	 * 由 OpenPetScreenPacket（客户端线程）调用，把列表选中项切到指定宠物。
	 *
	 * <p>
	 * 界面已经开着时用它，比重建整个界面更稳妥（不会把搜索/筛选状态清掉）。
	 * 若该宠物还不在当前列表里（例如首次打开时全量列表快照尚未到达），
	 * 就记下来交给 {@code applySyncPacket} 通过 {@link #lastRequestedSelection} 还原。
	 * </p>
	 */
	public void selectPet(UUID uuid) {
		if (uuid == null)
			return;
		int index = petUuids.indexOf(uuid);
		// 被当前的搜索/物种筛选挡住了：清掉筛选再找一次，
		// 否则玩家点了名字却毫无反应。
		if (index < 0 && isListFiltered()) {
			clearListFilters();
			index = petUuids.indexOf(uuid);
		}
		if (index < 0) {
			initialSelection = uuid;
			lastRequestedSelection = uuid;
			return;
		}
		selectedPetIndex = index;
		scrollOffset = (index / gridColumns) * gridColumns;
		snapScrollOffset();
		finishPetListUpdate(false, true);
	}

	/** 列表当前是否被搜索或物种筛选收窄过。 */
	private boolean isListFiltered() {
		return searchMode || !speciesFilter.isEmpty() || !searchQuery.isEmpty();
	}

	/** 清空搜索词与物种筛选（不改搜索/筛选模式本身）。 */
	private void clearListFilters() {
		speciesFilter = "";
		searchQuery = "";
		if (searchBox != null)
			searchBox.setValue("");
		applyPetFilters();
		// 物种筛选按钮的文字由它自己维护，程序化改值后要重建一次才不会显示旧值。
		if (!searchMode)
			refreshSpeciesFilterButton();
	}

	CompoundTag getSelectedNbt() {
		UUID uuid = getSelectedUuid();
		return uuid != null ? petNbtCache.get(uuid) : null;
	}

	boolean isTrackedPet(UUID uuid) {
		return uuid != null && petNbtCache.containsKey(uuid);
	}

	boolean canSwapToSelectedPet() {
		UUID targetUuid = getSelectedUuid();
		CompoundTag nbt = getSelectedNbt();
		var player = getMinecraft().player;
		if (targetUuid == null || nbt == null || player == null
				|| !nbt.getBoolean("Rideable") || isPetOnShoulder(targetUuid)
				|| !(player.getVehicle() instanceof LivingEntity mount))
			return false;
		return !targetUuid.equals(mount.getUUID()) && isTrackedPet(mount.getUUID());
	}

	boolean hasSelection() {
		return getSelectedUuid() != null;
	}

	boolean isSelectedPetDead() {
		return isDeadNbt(getSelectedNbt());
	}

	boolean isSelectedPetRecalled() {
		CompoundTag nbt = getSelectedNbt();
		return nbt != null && nbt.getBoolean("Recalled");
	}

	boolean isSelectedPetItemForm() {
		return ModularGolemsCompat.isItemForm(getSelectedNbt());
	}

	boolean isDetailsSidebarOpen() {
		return detailsSidebar.isOpen();
	}

	void toggleDetailsSidebar() {
		detailsSidebar.toggle();
		applySidebarLayoutShift();
	}

	private void applySidebarLayoutShift() {
		if (fullscreenMode) return;
		int baseLeft = (this.width - this.imageWidth) / 2;
		int targetLeft = isDetailsSidebarOpen()
				? Math.max(DETAILS_SIDEBAR_WIDTH + 2,
						(this.width - (DETAILS_SIDEBAR_WIDTH + this.imageWidth)) / 2 + DETAILS_SIDEBAR_WIDTH)
				: baseLeft;
		int targetShift = targetLeft - baseLeft;
		int delta = targetShift - sidebarShiftX;
		if (delta == 0)
			return;
		this.leftPos += delta;
		this.sidebarShiftX = targetShift;
		for (GuiEventListener child : this.children()) {
			if (topTabWidgets.contains(child))
				continue;
			if (child instanceof AbstractWidget w) {
				w.setX(w.getX() + delta);
			}
		}
	}

	boolean isButtonCooldownActive(long lastClickTick) {
		return minecraft.level == null
				|| minecraft.level.getGameTime() - lastClickTick < BUTTON_COOLDOWN_TICKS;
	}

	long currentGameTick() {
		return minecraft.level != null ? minecraft.level.getGameTime() : 0L;
	}

	/** 乐观清除客户端缓存中同绑定组的临时绑定标记（可选同时清除 Recalled）。 */
	void clearOptimisticBoundRecalled(UUID petUuid, boolean alsoClearRecalled) {
		if (petUuid == null)
			return;
		CompoundTag selectedNbt = petNbtCache.get(petUuid);
		UUID groupId = BoundRecallGroup.getGroupId(selectedNbt);
		if (groupId == null)
			return;
		for (CompoundTag entry : petNbtCache.values()) {
			if (entry != null && groupId.equals(BoundRecallGroup.getGroupId(entry))) {
				BoundRecallGroup.clearTags(entry);
				if (alsoClearRecalled) {
					entry.remove("Recalled");
				}
				nbtCacheRevision++;
			}
		}
	}

	List<Component> getBoundGroupDisplayNames(UUID groupId) {
		if (groupId == null)
			return List.of();
		if (groupId.equals(cachedBoundGroupId) && cachedBoundGroupRevision == nbtCacheRevision) {
			return cachedBoundGroupNames;
		}
		List<UUID> sorted = BoundRecallGroup.collectSortedGroupUuids(petNbtCache, groupId);
		List<Component> lines = new ArrayList<>(sorted.size());
		for (UUID id : sorted) {
			lines.add(getPetDisplayName(id));
		}
		cachedBoundGroupId = groupId;
		cachedBoundGroupRevision = nbtCacheRevision;
		cachedBoundGroupNames = lines;
		return lines;
	}

	private static boolean hasVisualChange(CompoundTag oldNbt, CompoundTag merged) {
		if (oldNbt == null)
			return true;
		for (String key : merged.getAllKeys()) {
			if (NON_VISUAL_UPDATE_KEYS.contains(key) || TrulyBestFriendsClientApi.isNonVisualUpdateKey(key))
				continue;
			if (!java.util.Objects.equals(oldNbt.get(key), merged.get(key)))
				return true;
		}
		for (String key : oldNbt.getAllKeys()) {
			if (NON_VISUAL_UPDATE_KEYS.contains(key) || TrulyBestFriendsClientApi.isNonVisualUpdateKey(key))
				continue;
			if (!merged.contains(key))
				return true;
		}
		return false;
	}

	private static boolean isMetaChanged(CompoundTag oldNbt, CompoundTag merged) {
		if (oldNbt == null)
			return true;
		if (!oldNbt.getString("EntityType").equals(merged.getString("EntityType")))
			return true;
		if (!oldNbt.getString("CustomName").equals(merged.getString("CustomName")))
			return true;
		if (PetIOUtil.priorityFrom(oldNbt) != PetIOUtil.priorityFrom(merged))
			return true;
		if (PetIOUtil.registeredAtFrom(oldNbt) != PetIOUtil.registeredAtFrom(merged))
			return true;
		boolean oldDead = oldNbt.contains("Health") && oldNbt.getFloat("Health") <= 0f;
		boolean newDead = merged.contains("Health") && merged.getFloat("Health") <= 0f;
		return oldDead != newDead;
	}

	/**
	 * 数据损坏（无 Pos 或 Dimension）的宠物：单击直接删除，无需两步确认。
	 * 仅检查数据完整性，不包含 Lost 标志；NBT 的 Lost=true 仅表示实体当前未加载
	 * （可能在卸载区块中），数据本身可能完好，不应跳过确认。
	 */
	boolean isSelectedPetDataCorrupted() {
		CompoundTag nbt = getSelectedNbt();
		return nbt != null && (!nbt.contains("Pos") || !nbt.contains("Dimension"));
	}

	LivingEntity getPreviewEntity(UUID uuid) {
		return previewCache.get(getMinecraft().level, uuid, petNbtCache.get(uuid));
	}

	private void invalidatePreviewEntity(UUID uuid) {
		golemTooltipCache.remove(uuid);
		previewCache.invalidate(uuid);
	}

	private void clearPreviewEntities() {
		previewCache.clear();
		golemTooltipCache.clear();
		JadeCompat.clearCache();
	}

	// === 生命周期 ===

	@Override
	public void init() {
		super.init();
		speciesFilterButton = null;
		searchBox = null;
		topTabWidgets.clear();
		sidebarShiftX = 0;
		computeLayout();

		// L2Tabs 标签栏集成：顶部入口
		if (net.neoforged.fml.ModList.get().isLoaded("l2tabs")) {
			try {
				Class<?> integration = Class.forName("com.whidte.trulybestfriends.tab.L2TabsIntegration");
				integration.getMethod("createTabManager", TrulyScreen.class).invoke(null, this);
			} catch (Exception | LinkageError e) {
				// 装了但版本对不上时（类缺失 / 方法签名变化）也要降级，不能让界面打不开：
				// 顶部标签栏拿不到就只是少了背包入口，侧标签是自绘的，不受影响。
				trulybestfriends.LOGGER.warn("L2Tabs tab bar init failed: {}", e.toString());
			}
		}

		if (preserveDataOnInit) {
			preserveDataOnInit = false;
			UUID targetSelection = preservedSelectionOnInit != null ? preservedSelectionOnInit : getSelectedUuid();
			preservedSelectionOnInit = null;
			lastRequestedSelection = targetSelection;
			rebuildFilteredPetUuids(targetSelection, true);
			rebuildPetWidgets();
			if (hasSelection()) {
				adjustScaleForCurrentPet();
			}
		} else {
			saveSelectionThenReload();
		}
		addButtons();
		addListControls();
		applySidebarLayoutShift();
	}

	@Override
	public void removed() {
		// 清理 PetEntry 渲染遗留的预览实体（此前只调用了 super，与注释不符）
		super.removed();
		clearPreviewEntities();
	}

	/** 断开连接时丢弃「界面关闭期间」缓存的同步包，避免跨服务器残留过期宠物数据。 */
	public static void clearPendingSyncState() {
		pendingSyncPackets.clear();
		pendingTeamData = null;
	}

	private void saveSelectionThenReload() {
		UUID selectedUuid = getSelectedUuid();
		// 首次 init 时还没有选中项：若本次是「点击已被收回的宠物名」打开的，
		// 就用那一只作为初始选中项。只消费一次，后续刷新不受影响。
		if (selectedUuid == null && initialSelection != null)
			selectedUuid = initialSelection;
		initialSelection = null;
		lastRequestedSelection = selectedUuid;

		if (pendingTeamData != null) {
			applyTeamData(pendingTeamData);
			pendingTeamData = null;
		}

		petUuids.clear();
		petNbtCache.clear();
		nbtCacheRevision++;
		clearPreviewEntities();
		petPriorities.clear();
		selectedPetIndex = -1;
		scrollOffset = 0;

		// 1. 应用任何已缓存的全量列表快照（界面关闭期间收到）。
		if (!pendingSyncPackets.isEmpty()) {
			List<SyncPetDataPacket> packets = new ArrayList<>(pendingSyncPackets);
			pendingSyncPackets.clear();
			for (SyncPetDataPacket packet : packets) {
				applySyncPacket(packet);
			}
		}

		// 2. 单人模式：同时从磁盘加载以即时反馈（服务端是
		// 同一进程，无需网络往返）。
		Minecraft mc = getMinecraft();
		if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null && petNbtCache.isEmpty()) {
			PetDataLoader.loadAll(mc, petNbtCache, petPriorities);
		}

		rebuildFilteredPetUuids(selectedUuid, true);
		rebuildPetWidgets();

		// 3. 始终向服务端请求一份全新的全量列表快照（单人
		// 与多人模式都适用）。回复会通过
		// applySyncPacket() 更新缓存。在单人模式下这会用
		// 权威的服务端版本覆盖磁盘加载的数据。
		if (mc.player != null && mc.getConnection() != null) {
			PacketDistributor.sendToServer(RequestPetDataPacket.requestFullList());
			PacketDistributor.sendToServer(new RequestTeamDataPacket());
		}

		if (hasSelection()) {
			adjustScaleForCurrentPet();
		}
	}

	private void addButtons() {
		tooltipWidgets.clear();
		if (fullscreenMode) {
			int btnColX = previewBoxX + previewBoxW + FULLSCREEN_PREVIEW_BUTTON_GAP;
			int pairTop = previewBoxY + Math.max(0, (previewBoxH - 44) / 2);
			healButton = this.addRenderableWidget(new HealButton(btnColX, pairTop, this));
			actionButton = this.addRenderableWidget(new ActionButton(btnColX, pairTop + 24, this));
			deleteButton = this.addRenderableWidget(new DeleteButton(previewBoxX + 2, previewBoxY + 2, this));
			summonToPlayerButton = this.addRenderableWidget(new SummonToPlayerButton(
					leftPaneX, healthBarY + 12, leftPaneW, this));
			// 全屏模式左侧详情栏常驻，移除原有的折叠按钮。
			detailsSidebarButton = null;
			fullscreenButton = this.addRenderableWidget(new IconNavigationButton(
					gridFrameX + 3, toolbarControlY + 1, FULLSCREEN_BUTTON_SIZE, BORDER_10,
					this, this::isFullscreenMode, FULLSCREEN_EXIT_ICON, FULLSCREEN_ENTER_ICON,
					"trulybestfriends.fullscreen.exit", "trulybestfriends.fullscreen.enter", this::toggleFullscreen));
			squadSummonButton = this.addRenderableWidget(new SquadSummonButton(
					fsSquadGridX + (SQUAD_GRID_SIZE - SQUAD_SUMMON_BUTTON_SIZE) / 2, leftPaneY + 76, this));
			teamSelectorButton = this.addRenderableWidget(new TeamSelectorButton(
					leftPaneX + 24, leftPaneY + 24, this));
			tooltipWidgets.add(fullscreenButton);
		} else {
			healButton = this.addRenderableWidget(
					new HealButton(this.leftPos + HEAL_X, this.topPos + HEAL_Y, this));
			deleteButton = this.addRenderableWidget(
					new DeleteButton(this.leftPos + DELETE_X, this.topPos + DELETE_Y, this));
			actionButton = this.addRenderableWidget(
					new ActionButton(this.leftPos + ACTION_X, this.topPos + ACTION_Y, this));
			summonToPlayerButton = this.addRenderableWidget(new SummonToPlayerButton(
					this.leftPos + SUMMON_TO_PLAYER_X, this.topPos + SUMMON_TO_PLAYER_Y, SUMMON_TO_PLAYER_W, this));
			detailsSidebarButton = this.addRenderableWidget(new IconNavigationButton(
					this.leftPos + DETAILS_BUTTON_X, this.topPos + DETAILS_BUTTON_Y, DETAILS_BUTTON_SIZE, BORDER_10,
					this, this::isDetailsSidebarOpen, SIDEBAR_CLOSE_ICON, SIDEBAR_OPEN_ICON,
					"trulybestfriends.sidebar.close", "trulybestfriends.sidebar.open", this::toggleDetailsSidebar));
			fullscreenButton = this.addRenderableWidget(new IconNavigationButton(
					this.leftPos - DETAILS_SIDEBAR_WIDTH + 5, this.topPos + 5, FULLSCREEN_BUTTON_SIZE, BORDER_10,
					this, this::isFullscreenMode, FULLSCREEN_EXIT_ICON, FULLSCREEN_ENTER_ICON,
					"trulybestfriends.fullscreen.exit", "trulybestfriends.fullscreen.enter", this::toggleFullscreen));
			squadSummonButton = this.addRenderableWidget(new SquadSummonButton(
					this.leftPos + SQUAD_SUMMON_X, this.topPos + SQUAD_SUMMON_Y, this));
			teamSelectorButton = this.addRenderableWidget(new TeamSelectorButton(
					this.leftPos + TEAM_SELECTOR_X, this.topPos + TEAM_SELECTOR_Y, this));
			tooltipWidgets.add(detailsSidebarButton);
			tooltipWidgets.add(fullscreenButton);
		}
		// 右侧竖排页面标签：自绘，与 1.20.1 共用 SideTabButton。
		int sideTabX = this.leftPos + this.imageWidth - 4;
		List<TrulySideTabExtension> extTabs = TrulyBestFriendsClientApi.getSideTabs();
		customSideTabs.clear();
		petsSideTab = this.addRenderableWidget(new SideTabButton(sideTabX, this.topPos, this, false, false));
		squadSideTab = this.addRenderableWidget(new SideTabButton(
				sideTabX, this.topPos + SideTabButton.TAB_STEP, this, true, extTabs.isEmpty()));
		tooltipWidgets.addAll(List.of(petsSideTab, squadSideTab, squadSummonButton, teamSelectorButton));
		for (int i = 0; i < extTabs.size(); i++) {
			TrulySideTabExtension ext = extTabs.get(i);
			boolean isLast = (i == extTabs.size() - 1);
			SideTabButton customBtn = this.addRenderableWidget(new SideTabButton(
					sideTabX, this.topPos + SideTabButton.TAB_STEP * (2 + i), this, false, isLast, ext));
			customSideTabs.add(customBtn);
			tooltipWidgets.add(customBtn);
		}
		TrulySideTabExtension activeCustom = getActiveCustomTab();
		if (activeCustom != null) {
			activeCustom.onOpened(buildCustomTabContext());
		}
		updateButtonVisibility();
	}

	private void addListControls() {
		int ctrlY = fullscreenMode ? toolbarControlY : this.topPos + LIST_CONTROLS_OFFSET_Y;
		int searchX = fullscreenMode ? toolbarSearchX : this.leftPos + LIST_MODE_CONTROL_OFFSET_X;
		int searchW = fullscreenMode ? toolbarSearchW : LIST_MODE_CONTROL_WIDTH;
		int searchToggleX = fullscreenMode ? toolbarSearchToggleX : this.leftPos + SEARCH_TOGGLE_OFFSET_X;
		int sortDropX = fullscreenMode ? toolbarSortDropX : this.leftPos + SORT_MODE_SELECTOR_X;
		int sortDropW = fullscreenMode ? toolbarSortDropW : SORT_MODE_SELECTOR_WIDTH;
		int sortBtnX = fullscreenMode ? toolbarSortBtnX : this.leftPos + SORT_BUTTON_X;
		int sortBtnY = ctrlY + (LIST_CONTROL_HEIGHT - SORT_BUTTON_SIZE) / 2;

		searchBox = new EditBox(
				font(),
				searchX,
				ctrlY,
				searchW,
				LIST_CONTROL_HEIGHT,
				Component.translatable("trulybestfriends.search.name"));
		searchBox.setHint(Component.translatable("trulybestfriends.search.hint"));
		searchBox.setMaxLength(64);
		searchBox.setValue(searchQuery);
		searchBox.setResponder(value -> {
			searchQuery = value;
			applyPetFilters();
		});
		searchBox.setVisible(searchMode);
		this.addRenderableWidget(searchBox);
		refreshSpeciesFilterButton();

		this.addRenderableWidget(new SearchModeButton(
				searchToggleX,
				ctrlY,
				this));

		sortModeDropdown = new CompactDropdown<>(
				sortDropX,
				ctrlY,
				sortDropW,
				LIST_CONTROL_HEIGHT,
				this,
				List.of(ListSortMode.values()),
				sortMode,
				Integer.MAX_VALUE,
				true,
				ListSortMode::label,
				this::setSortMode);
		this.addRenderableWidget(sortModeDropdown);

		sortButton = this.addRenderableWidget(new IconNavigationButton(
				sortBtnX, sortBtnY, SORT_BUTTON_SIZE, BORDER_10,
				this, this::isSortAscending, SORT_ASCENDING_ICON, SORT_DESCENDING_ICON,
				"trulybestfriends.sort.ascending", "trulybestfriends.sort.descending", this::toggleSortDirection));
		tooltipWidgets.add(sortButton);

		gridColsButton = null;
		if (fullscreenMode) {
			gridColsButton = this.addRenderableWidget(new GridColumnsButton(
					toolbarColsBtnX, ctrlY, GRID_COLS_BUTTON_W, LIST_CONTROL_HEIGHT, this));
			tooltipWidgets.add(gridColsButton);
		}
	}

	private void refreshSpeciesFilterButton() {
		if (searchBox == null)
			return;
		if (speciesFilterButton != null)
			removeWidget(speciesFilterButton);

		int ctrlY = fullscreenMode ? toolbarControlY : this.topPos + LIST_CONTROLS_OFFSET_Y;
		int filterX = fullscreenMode ? toolbarSearchX : this.leftPos + LIST_MODE_CONTROL_OFFSET_X;
		int filterW = fullscreenMode ? toolbarSearchW : LIST_MODE_CONTROL_WIDTH;

		List<String> species = getAvailableSpeciesFilters();
		speciesFilterButton = new SpeciesDropdown(
				filterX,
				ctrlY,
				filterW,
				LIST_CONTROL_HEIGHT,
				this,
				species,
				speciesFilter,
				this::getSpeciesFilterLabel,
				value -> {
					speciesFilter = value;
					applyPetFilters();
				});
		speciesFilterButton.visible = !searchMode;
		this.addRenderableWidget(speciesFilterButton);
	}

	void toggleListControlMode() {
		searchMode = !searchMode;
		if (searchBox != null) {
			searchBox.setVisible(searchMode);
			if (!searchMode)
				searchBox.setFocused(false);
		}
		if (speciesFilterButton != null) {
			speciesFilterButton.visible = !searchMode;
			if (searchMode)
				speciesFilterButton.collapse();
		}
		applyPetFilters();
	}

	Component listControlToggleLabel() {
		return Component.translatable(searchMode
				? "trulybestfriends.filter.toggle"
				: "trulybestfriends.search.toggle");
	}

	private List<String> getAvailableSpeciesFilters() {
		List<String> result = new ArrayList<>();
		result.add("");
		for (CompoundTag nbt : petNbtCache.values()) {
			String key = nbt.getString("EntityType");
			if (!key.isEmpty() && !result.contains(key))
				result.add(key);
		}
		if (!speciesFilter.isEmpty() && !result.contains(speciesFilter))
			result.add(speciesFilter);
		result.subList(1, result.size()).sort(Comparator.comparing(
				key -> getSpeciesFilterLabel(key).getString(), String.CASE_INSENSITIVE_ORDER));
		return result;
	}

	private Component getSpeciesFilterLabel(String key) {
		if (key == null || key.isEmpty()) {
			return Component.translatable("trulybestfriends.filter.all");
		}
		EntityType<?> type = PetDataLoader.entityType(key);
		return type != null ? type.getDescription() : Component.literal(key);
	}

	private void normalizeSpeciesFilter() {
		if (speciesFilter.isEmpty())
			return;
		boolean available = petNbtCache.values().stream()
				.anyMatch(nbt -> speciesFilter.equals(nbt.getString("EntityType")));
		if (!available)
			speciesFilter = "";
	}

	private void applyPetFilters() {
		UUID previousSelection = getSelectedUuid();
		rebuildFilteredPetUuids(previousSelection, true);
		if (!java.util.Objects.equals(previousSelection, getSelectedUuid()))
			deletePromptUuid = null;
		finishPetListUpdate(false, true);
	}

	private void finishPetListUpdate(boolean refreshSpecies, boolean adjustScale) {
		rebuildPetWidgets();
		if (refreshSpecies)
			refreshSpeciesFilterButton();
		updateButtonVisibility();
		if (adjustScale && hasSelection())
			adjustScaleForCurrentPet();
	}

	private void rebuildFilteredPetUuids(UUID preferredSelection, boolean revealSelection) {
		int previousScrollOffset = scrollOffset;
		int previousSelectedIndex = selectedPetIndex;
		petUuids.clear();
		String activeSpeciesFilter = searchMode ? "" : speciesFilter;
		String activeSearchQuery = searchMode ? searchQuery : "";
		for (Map.Entry<UUID, CompoundTag> entry : petNbtCache.entrySet()) {
			// matchesPetFilter 仅在搜索词非空时读取 displayName；未启用搜索时跳过，
			// 可省下每只宠物一次潜在的 Component.Serializer.fromJson（Gson）解析。
			String displayName = activeSearchQuery == null || activeSearchQuery.trim().isEmpty()
					? ""
					: getPetDisplayName(entry.getKey()).getString();
			if (matchesPetFilter(entry.getValue(), activeSpeciesFilter, activeSearchQuery, displayName)) {
				petUuids.add(entry.getKey());
			}
		}
		sortPetUuids();

		selectedPetIndex = preferredSelection != null ? petUuids.indexOf(preferredSelection) : -1;
		if (selectedPetIndex < 0) {
			selectedPetIndex = petUuids.isEmpty() ? -1 : 0;
			scrollOffset = 0;
		} else if (revealSelection) {
			scrollOffset = (selectedPetIndex / gridColumns) * gridColumns;
			snapScrollOffset();
		} else {
			scrollOffset = previousScrollOffset;
			snapScrollOffset();
			if (selectedPetIndex != previousSelectedIndex
					&& (selectedPetIndex < scrollOffset || selectedPetIndex >= scrollOffset + maxVisible)) {
				scrollOffset = (selectedPetIndex / gridColumns) * gridColumns;
				snapScrollOffset();
			}
		}
	}

	static boolean matchesPetFilter(CompoundTag nbt, String speciesFilter,
			String searchQuery, String displayName) {
		if (nbt == null)
			return false;
		if (speciesFilter != null && !speciesFilter.isEmpty()
				&& !speciesFilter.equals(nbt.getString("EntityType")))
			return false;
		String query = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
		return query.isEmpty() || (displayName != null
				&& displayName.toLowerCase(Locale.ROOT).contains(query));
	}

	// === 实时刷新 ===

	@Override
	public void tick() {
		super.tick();
		tickCounter++;
		if (tickCounter % REFRESH_INTERVAL == 0) {
			refreshSelectedFromDisk();
			cleanExpiredCooldowns();
		}
	}

	private void refreshSelectedFromDisk() {
		// 已由服务端驱动的同步取代：向服务端请求所选宠物的
		// 最新 NBT。服务端以 SyncPetDataPacket（更新/删除）回复，
		// 在 applySyncPacket() 中处理。无客户端磁盘 I/O。
		UUID selUuid = getSelectedUuid();
		if (selUuid == null || isSelectedPetRecalled())
			return;
		Minecraft mc = getMinecraft();
		if (mc.player == null || mc.getConnection() == null)
			return;
		PacketDistributor.sendToServer(RequestPetDataPacket.requestSelected(selUuid));
	}

	/**
	 * 应用服务端推送的同步数据包。当此界面打开时由 SyncPetDataPacket.handle
	 * 调用。
	 */
	public void applySyncPacket(SyncPetDataPacket packet) {
		serverTimeOffsetMs = packet.getServerTime() - System.currentTimeMillis();
		switch (packet.getMode()) {
			case SyncPetDataPacket.MODE_FULL_LIST -> {
				if (packet.isFirstBatch() || pendingFullListNbt == null) {
					fullListPreviousNbt = new LinkedHashMap<>(petNbtCache);
					pendingFullListNbt = new LinkedHashMap<>();
					pendingFullListPriorities = new LinkedHashMap<>();
				}
				for (Tag raw : packet.getFullList()) {
					if (raw instanceof CompoundTag entry && entry.hasUUID("UUID")) {
						UUID uuid = entry.getUUID("UUID");
						CompoundTag nbt = entry.getCompound("NBT").copy();
						pendingFullListNbt.put(uuid, nbt);
						pendingFullListPriorities.put(uuid, PetIOUtil.priorityFrom(nbt));
					}
				}
				if (!packet.isLastBatch())
					break;

				previewCache.invalidateChanged(pendingFullListNbt, fullListPreviousNbt);
				UUID prevSelected = getSelectedUuid();
				if (prevSelected == null)
					prevSelected = lastRequestedSelection;
				petNbtCache.clear();
				petNbtCache.putAll(pendingFullListNbt);
				petPriorities.clear();
				petPriorities.putAll(pendingFullListPriorities);
				nbtCacheRevision++;
				fullListPreviousNbt = null;
				pendingFullListNbt = null;
				pendingFullListPriorities = null;
				normalizeSpeciesFilter();
				rebuildFilteredPetUuids(prevSelected, true);
				finishPetListUpdate(true, true);
			}
			case SyncPetDataPacket.MODE_UPDATE -> {
				UUID uuid = packet.getPetUuid();
				UUID previousSelection = getSelectedUuid();
				CompoundTag nbt = packet.getPetNbt();
				CompoundTag oldNbt = petNbtCache.get(uuid);
				String oldSpecies = oldNbt != null ? oldNbt.getString("EntityType") : "";
				CompoundTag merged = oldNbt != null ? oldNbt.copy() : new CompoundTag();
				for (String key : nbt.getAllKeys()) {
					merged.put(key, nbt.get(key));
				}
				boolean anyChanged = !merged.equals(oldNbt);
				boolean visualChanged = anyChanged && hasVisualChange(oldNbt, merged);
				boolean metaChanged = anyChanged && isMetaChanged(oldNbt, merged);
				if (anyChanged) {
					golemTooltipCache.remove(uuid);
					nbtCacheRevision++;
				}
				if (visualChanged) {
					invalidatePreviewEntity(uuid);
				}
				petNbtCache.put(uuid, merged);
				petPriorities.put(uuid, PetIOUtil.priorityFrom(merged));
				if (metaChanged) {
					rebuildFilteredPetUuids(previousSelection, false);
					finishPetListUpdate(
							!oldSpecies.equals(merged.getString("EntityType")),
							!java.util.Objects.equals(previousSelection, getSelectedUuid()));
				}
				if (visualChanged && uuid.equals(getSelectedUuid())) {
					refreshScaleForCurrentPetPreservingZoom();
				}
			}
			case SyncPetDataPacket.MODE_DELETE -> {
				UUID uuid = packet.getPetUuid();
				UUID previousSelection = getSelectedUuid();
				boolean deletedSelectedPet = uuid.equals(previousSelection);
				int deletedIndex = petUuids.indexOf(uuid);
				petNbtCache.remove(uuid);
				nbtCacheRevision++;
				invalidatePreviewEntity(uuid);
				petPriorities.remove(uuid);
				cooldowns.remove(uuid);
				if (uuid.equals(warningUuid)) {
					warningUuid = null;
					warningText = null;
					warningUntil = 0L;
				}
				if (uuid.equals(deletePromptUuid))
					deletePromptUuid = null;
				normalizeSpeciesFilter();
				rebuildFilteredPetUuids(deletedSelectedPet ? null : previousSelection, false);
				if (deletedSelectedPet) {
					selectedPetIndex = petUuids.isEmpty() ? -1
							: Math.min(Math.max(deletedIndex, 0), petUuids.size() - 1);
					scrollOffset = selectedPetIndex < 0 ? 0 : (selectedPetIndex / gridColumns) * gridColumns;
					snapScrollOffset();
					if (hasSelection())
						adjustScaleForCurrentPet();
				}
				finishPetListUpdate(true, false);
			}
		}
	}

	/**
	 * 缓存界面未打开期间收到的同步数据包。
	 * 在下一次 init() 时应用。
	 */
	public static void cacheSyncPacket(SyncPetDataPacket packet) {
		// 只有全量列表快照值得为下一次界面打开而缓存；
		// 界面关闭期间的更新/删除已过期，可以丢弃。
		if (packet.getMode() == SyncPetDataPacket.MODE_FULL_LIST) {
			if (packet.isFirstBatch())
				pendingSyncPackets.clear();
			else if (pendingSyncPackets.isEmpty())
				return;
			pendingSyncPackets.add(packet);
		}
	}

	long currentServerTimeMillis() {
		return System.currentTimeMillis() + serverTimeOffsetMs;
	}

	/** 让某个 L2Tabs TabManager 画自己的悬浮提示；对象为 null 或版本不提供该钩子时静默跳过。 */
	private void renderTabTooltips(GuiGraphics g, int mouseX, int mouseY, Object manager) {
		if (manager == null)
			return;
		Class<?> cls = manager.getClass();
		if (cls != cachedTabManagerClass || !cachedTabTooltipLookupDone) {
			cachedTabManagerClass = cls;
			cachedTabTooltipLookupDone = true;
			try {
				cachedTabTooltipMethod = cls.getMethod("onToolTipRender", GuiGraphics.class, int.class, int.class);
			} catch (ReflectiveOperationException ignored) {
				cachedTabTooltipMethod = null;
			}
		}
		if (cachedTabTooltipMethod == null)
			return;
		try {
			cachedTabTooltipMethod.invoke(manager, g, mouseX, mouseY);
		} catch (ReflectiveOperationException ignored) {
			// 可选的 L2Tabs 版本并非都暴露悬浮提示钩子。
		}
	}

	boolean isSelectedRecycledGolemInSpace() {
		CompoundTag nbt = getSelectedNbt();
		return nbt != null
				&& ModularGolemsCompat.isRecycleRevivable(nbt)
				&& !ModularGolemsCompat.isItemForm(nbt);
	}

	void updateButtonVisibility() {
		boolean inCustomTab = activeCustomTabId != null;
		boolean has = hasSelection() && !squadMode && !inCustomTab;
		if (healButton != null)
			healButton.visible = has;
		if (deleteButton != null)
			deleteButton.visible = has;
		if (actionButton != null)
			actionButton.visible = has;
		if (summonToPlayerButton != null)
			summonToPlayerButton.visible = has && !isSelectedRecycledGolemInSpace();
		if (squadSummonButton != null)
			squadSummonButton.visible = squadMode && !inCustomTab;
		if (teamSelectorButton != null)
			teamSelectorButton.visible = squadMode && !inCustomTab;
		if (fullscreenButton != null)
			fullscreenButton.visible = fullscreenMode || isDetailsSidebarOpen();
		applySidebarLayoutShift();
	}

	int selectedTeamIndex() {
		return selectedTeamIndex;
	}

	void selectTeam(int teamIndex) {
		selectedTeamIndex = Mth.clamp(teamIndex, 0, 7);
		if (getMinecraft().player != null && getMinecraft().getConnection() != null) {
			PacketDistributor.sendToServer(SetTeamMemberPacket.select(selectedTeamIndex));
		}
	}

	// === 编队队伍数据 ===

	/** 用权威的服务端快照替换缓存的编队队伍数据。 */
	public void applyTeamData(TeamDataPacket packet) {
		CompoundTag data = packet.teamData();
		if (data.contains("Capacity")) {
			teamCapacity = Math.max(1, data.getInt("Capacity"));
		}
		if (data.contains("SelectedTeam", Tag.TAG_STRING)) {
			int index = PetTeamData.TEAM_COLORS.indexOf(data.getString("SelectedTeam"));
			if (index >= 0)
				selectedTeamIndex = index;
		}
		teamMembers.clear();
		teamMembers.putAll(SummonWheelData.parseTeamSlots(data));
		teamAreaRecallSlots.clear();
		teamAreaRecallSlots.putAll(SummonWheelData.parseAreaRecallSlots(data, teamMembers));
	}

	/** 缓存界面关闭期间收到的队伍数据。 */
	public static void cacheTeamData(TeamDataPacket packet) {
		pendingTeamData = packet;
	}

	private String selectedTeamColor() {
		return PetTeamData.TEAM_COLORS.get(selectedTeamIndex);
	}

	Map<Integer, UUID> selectedTeamSlots() {
		Map<Integer, UUID> slots = teamMembers.get(selectedTeamColor());
		// 队伍数据是异步来的（打开界面时发 RequestTeamDataPacket，下一程才回包）。
		// 队伍页现在可以被直接打开，第一帧时 teamMembers 还是空的 —— 这里必须兜底，
		// 否则 SquadSummonButton 在渲染线程上直接 NPE。
		return slots != null ? slots : Map.of();
	}

	private UUID squadMemberAtSlot(int slot) {
		Map<Integer, UUID> slots = selectedTeamSlots();
		return slots != null ? slots.get(slot) : null;
	}

	private int selectedTeamRawAreaRecallSlot() {
		String color = selectedTeamColor();
		int raw = teamAreaRecallSlots.getOrDefault(color, PetTeamData.DEFAULT_AREA_RECALL_SLOT);
		return PetTeamData.resolveAreaRecallSlot(raw, selectedTeamSlots().keySet());
	}

	private int selectedTeamVisibleAreaRecallSlot() {
		return PetTeamData.visibleSquadUiAreaRecallSlot(
				selectedTeamRawAreaRecallSlot(), selectedTeamSlots().size(), teamCapacity);
	}

	private void refreshAreaRecallSlotLocally(String color) {
		Map<Integer, UUID> slots = teamMembers.getOrDefault(color, Map.of());
		int raw = teamAreaRecallSlots.getOrDefault(color, PetTeamData.DEFAULT_AREA_RECALL_SLOT);
		teamAreaRecallSlots.put(color, PetTeamData.resolveAreaRecallSlot(raw, slots.keySet()));
	}

	/** 返回鼠标下方的编队槽位，若没有则返回 -1。 */
	private int squadSlotAt(double mouseX, double mouseY) {
		int gridX = squadGridX();
		int gridY = squadGridY();
		for (int cell = 0; cell < SQUAD_CELL_SLOTS.length; cell++) {
			if (SQUAD_CELL_SLOTS[cell] < 0)
				continue;
			int column = cell % 3;
			int row = cell / 3;
			int x = gridX + column * SQUAD_GRID_STEP;
			int y = gridY + row * SQUAD_GRID_STEP;
			if (mouseX >= x && mouseX < x + SQUAD_GRID_SLOT_SIZE
					&& mouseY >= y && mouseY < y + SQUAD_GRID_SLOT_SIZE) {
				return SQUAD_CELL_SLOTS[cell];
			}
		}
		return -1;
	}

	private PetEntry squadPetEntryAt(double mouseX, double mouseY) {
		for (GuiEventListener child : this.children()) {
			if (child instanceof PetEntry entry && entry.isMouseOver(mouseX, mouseY))
				return entry;
		}
		return null;
	}

	private void assignSquadMemberLocally(String color, int slot, UUID uuid) {
		Map<Integer, UUID> slots = teamMembers.computeIfAbsent(color, k -> new java.util.HashMap<>());
		slots.entrySet().removeIf(entry -> uuid.equals(entry.getValue()) && entry.getKey() != slot);
		slots.put(slot, uuid);
	}

	private void moveSquadMemberLocally(String color, int fromSlot, int toSlot) {
		Map<Integer, UUID> slots = teamMembers.get(color);
		if (slots == null)
			return;
		UUID from = slots.get(fromSlot);
		if (from == null)
			return;
		UUID to = slots.get(toSlot);
		if (to == null)
			slots.remove(fromSlot);
		else
			slots.put(fromSlot, to);
		slots.put(toSlot, from);
	}

	private void removeSquadMemberLocally(String color, UUID uuid) {
		Map<Integer, UUID> slots = teamMembers.get(color);
		if (slots == null)
			return;
		slots.entrySet().removeIf(entry -> uuid.equals(entry.getValue()));
	}

	private void resolveSquadDrop(double mouseX, double mouseY) {
		int slot = squadSlotAt(mouseX, mouseY);
		String color = selectedTeamColor();
		if (squadDragAreaRecall) {
			if (slot >= 0 && slot != squadDragSourceSlot) {
				UUID targetPet = squadMemberAtSlot(slot);
				if (targetPet != null) {
					moveSquadMemberLocally(color, slot, squadDragSourceSlot);
				}
				teamAreaRecallSlots.put(color, slot);
				PacketDistributor.sendToServer(
						SetTeamMemberPacket.move(selectedTeamIndex, squadDragSourceSlot, slot));
			}
		} else if (slot < 0) {
			if (squadDragFromGrid && squadDragSourceSlot >= 0) {
				removeSquadMemberLocally(color, squadDragUuid);
				refreshAreaRecallSlotLocally(color);
				PacketDistributor.sendToServer(
						SetTeamMemberPacket.remove(selectedTeamIndex, squadDragUuid));
			}
		} else if (squadDragFromGrid) {
			if (squadDragSourceSlot >= 0 && squadDragSourceSlot != slot) {
				int areaSlot = selectedTeamRawAreaRecallSlot();
				moveSquadMemberLocally(color, squadDragSourceSlot, slot);
				if (slot == areaSlot) {
					teamAreaRecallSlots.put(color, squadDragSourceSlot);
				}
				PacketDistributor.sendToServer(
						SetTeamMemberPacket.move(selectedTeamIndex, squadDragSourceSlot, slot));
			}
		} else if (!squadDragUuid.equals(squadMemberAtSlot(slot))) {
			Map<Integer, UUID> slots = selectedTeamSlots();
			int count = slots != null ? slots.size() : 0;
			boolean member = slots != null && slots.containsValue(squadDragUuid);
			boolean occupied = squadMemberAtSlot(slot) != null;
			if (count < teamCapacity || member || occupied) {
				assignSquadMemberLocally(color, slot, squadDragUuid);
				refreshAreaRecallSlotLocally(color);
			}
			PacketDistributor.sendToServer(
					SetTeamMemberPacket.assign(selectedTeamIndex, slot, squadDragUuid));
		}
		clearSquadDrag();
	}

	private void startSquadAreaRecallDrag(int sourceSlot, double mx, double my) {
		squadDragPending = true;
		squadDragConsumed = true;
		squadDragging = false;
		squadDragFromGrid = true;
		squadDragAreaRecall = true;
		squadDragUuid = null;
		squadDragSourceSlot = sourceSlot;
		squadDragStartX = mx;
		squadDragStartY = my;
	}

	private void startSquadDrag(boolean consumed, boolean fromGrid, UUID uuid, int sourceSlot, double mx, double my) {
		squadDragPending = true;
		squadDragConsumed = consumed;
		squadDragging = false;
		squadDragFromGrid = fromGrid;
		squadDragAreaRecall = false;
		squadDragUuid = uuid;
		squadDragSourceSlot = sourceSlot;
		squadDragStartX = mx;
		squadDragStartY = my;
	}

	private void clearSquadDrag() {
		squadDragging = false;
		squadDragFromGrid = false;
		squadDragAreaRecall = false;
		squadDragUuid = null;
		squadDragSourceSlot = -1;
	}

	private void cleanExpiredCooldowns() {
		// 冷却时间不会超过 recallCooldownMs；保留 2 倍作为时钟偏差的安全余量。
		long cutoff = System.currentTimeMillis() - (Config.recallCooldownMs * 2L);
		cooldowns.values().removeIf(t -> t < cutoff);
	}

	// === 缩放 ===

	private float previewBaseScale() {
		return fullscreenMode ? BASE_SCALE * Math.min(1.25f, previewBoxH / 56f) : BASE_SCALE;
	}

	void adjustScaleForCurrentPet() {
		UUID uuid = getSelectedUuid();
		if (uuid == null)
			return;
		LivingEntity entity = getPreviewEntity(uuid);
		if (entity == null)
			return;
		// 存储原始自动计算的缩放值，作为滚轮缩放的参考
		// 边界。currentScale 被重置为该值，这样切换宠物时会丢弃
		// 上一只宠物的手动缩放。
		this.referenceScale = computePreviewScale(entity, previewBaseScale());
		this.currentScale = this.referenceScale;
	}

	private void refreshScaleForCurrentPetPreservingZoom() {
		UUID uuid = getSelectedUuid();
		if (uuid == null)
			return;
		LivingEntity entity = getPreviewEntity(uuid);
		if (entity == null)
			return;

		float newReferenceScale = computePreviewScale(entity, previewBaseScale());
		float zoomRatio = referenceScale > 0.0f && Float.isFinite(currentScale)
				? currentScale / referenceScale
				: 1.0f;
		this.referenceScale = newReferenceScale;
		this.currentScale = Mth.clamp(
				newReferenceScale * zoomRatio,
				newReferenceScale * 0.5f,
				newReferenceScale * 2.0f);
	}

	/**
	 * 计算
	 * {@link InventoryScreen#renderEntityInInventory} 的缩放参数，采用
	 * Ice &amp; Fire 的 {@code GuiDragon} 所使用的做法。
	 *
	 * <p>
	 * Forge 的 {@link Entity#getScale()} 反映实体的可视缩放
	 * 属性（例如 IaF 龙在更高阶段返回较大的值，
	 * 末影龙返回约 1.0 但其模型本身就已超大）。将
	 * 基础尺寸除以该缩放值得到的参数能让任何实体
	 * 保持在预览区域内，包括那些碰撞箱本身
	 * 远小于实际模型的多部件实体。
	 * </p>
	 *
	 * <p>
	 * 对于普通实体（{@code getScale() == 1.0}），我们使用其站立
	 * 尺寸结合经典的碰撞箱启发式。使用当前
	 * 碰撞箱会让睡觉或蹲伏的宠物在
	 * 预览中显得大很多，因为这些姿势会暂时降低实体高度。
	 * </p>
	 *
	 * <p>
	 * 此处不应用固定的数值钳制 —— 调用方将结果
	 * 存储为 {@code referenceScale}，由滚轮缩放处理器
	 * 围绕它按比例进行钳制。
	 * </p>
	 *
	 * @param entity   预览实体（不能为 null）
	 * @param baseSize 用于普通实体的参考尺寸
	 * @return 原始自动计算的缩放值（未钳制）
	 */
	static float computePreviewScale(LivingEntity entity, float baseSize) {
		float scale = entity.getScale();
		boolean multipart = entity.getParts() != null && entity.getParts().length > 0;
		if (scale > 1.0001f) {
			// 已缩放实体（IaF 龙……）：使用 IaF 公式。
			return baseSize / scale;
		}
		// 普通实体：使用稳定的站立尺寸，而非
		// 依赖姿势的当前碰撞箱。
		var standingDimensions = entity.getDimensions(Pose.STANDING);
		float maxDim = Math.max(standingDimensions.width(), standingDimensions.height());
		if (maxDim <= 0)
			return baseSize;
		float computed = baseSize * (HORSE_MAX_DIM / maxDim);
		// getScale() == 1 的多部件实体（例如末影龙）
		// 其碰撞箱非常大，会让该启发式算出一个
		// 极小的值。应用一个下限，使模型保持可见。
		if (multipart) {
			return Math.max(computed, baseSize * 0.25f);
		}
		return computed;
	}

	// === 滚动 / 排序 ===

	private int getMaxScrollOffset() {
		if (petUuids.isEmpty()) return 0;
		return Math.max(0, (petUuids.size() - 1) / gridColumns - (gridRows - 1)) * gridColumns;
	}

	private void snapScrollOffset() {
		scrollOffset = (scrollOffset / gridColumns) * gridColumns;
		scrollOffset = Mth.clamp(scrollOffset, 0, getMaxScrollOffset());
	}

	private void rebuildPetWidgets() {
		var toRemove = new ArrayList<GuiEventListener>();
		for (var child : this.children()) {
			if (child instanceof PetEntry)
				toRemove.add(child);
		}
		toRemove.forEach(this::removeWidget);

		int listX = listPanelX();
		int listY = listPanelY();
		int endIdx = Math.min(scrollOffset + maxVisible, petUuids.size());

		for (int i = scrollOffset; i < endIdx; i++) {
			int pos = i - scrollOffset;
			int col = pos % gridColumns;
			int row = pos / gridColumns;
			UUID uuid = petUuids.get(i);
			Component name = getPetDisplayName(uuid);
			this.addRenderableWidget(new PetEntry(
					listX + col * ENTRY_COLUMN_STEP, listY + row * ENTRY_ROW_STEP,
					ENTRY_WIDTH, ENTRY_HEIGHT, name, i, this));
		}
	}

	private void sortPetUuids() {
		petUuids.sort(petSortComparator(sortMode, sortAscending,
				uuid -> PetIOUtil.clampPriority(
						petPriorities.getOrDefault(uuid, PetIOUtil.DEFAULT_PRIORITY)),
				petNbtCache::get));
	}

	/**
	 * 按给定排序依据与方向构造宠物排序器。
	 *
	 * <p>
	 * 抽成静态纯函数以便脱离界面状态直接测试；两个取值函数分别提供
	 * 宠物的优先级与快照标签，这样比较器本身不依赖任何界面字段。
	 * </p>
	 */
	static <T> Comparator<T> petSortComparator(ListSortMode mode, boolean ascending,
			ToIntFunction<T> priorityOf,
			Function<T, CompoundTag> nbtOf) {
		Comparator<T> byPriority = Comparator.comparingInt(priorityOf);
		Comparator<T> comparator = switch (mode) {
			case PRIORITY -> byPriority;
			// 缺失注册时间戳的旧宠物读作 0，统一排到“最早”的一端；
			// 时间戳相同时退化为按优先级排列，避免呈现出无意义的哈希顺序。
			case REGISTERED_AT -> Comparator
					.comparingLong((T pet) -> PetIOUtil.registeredAtFrom(nbtOf.apply(pet)))
					.thenComparing(byPriority);
			// 生命值比例越低越“需要治疗”，升序时排在最前；
			// 比例相同时同样退化为按优先级排列（例如一群满血宠物）。
			case HEALTH -> Comparator
					.comparingDouble((T pet) -> (double) PetIOUtil.healthRatioFrom(nbtOf.apply(pet)))
					.thenComparing(byPriority);
		};
		// reversed() 只反转方向：比较结果相同时仍为 0，稳定排序会保留它们原有的相对顺序。
		return ascending ? comparator : comparator.reversed();
	}

	/** 当前是否按升序排列列表。 */
	boolean isSortAscending() {
		return sortAscending;
	}

	/** 在升序与降序之间切换。 */
	void toggleSortDirection() {
		sortAscending = !sortAscending;
		resortPetList();
	}

	/** 切换排序依据并立即重排列表。 */
	void setSortMode(ListSortMode mode) {
		if (mode == null || mode == sortMode)
			return;
		sortMode = mode;
		resortPetList();
	}

	/** 按当前排序设置重新过滤并重排列表，按 UUID 保留当前选中项，然后回到列表顶部。 */
	private void resortPetList() {
		scrollOffset = 0;
		applyPetFilters();
	}

	void onShiftReleased() {
		sortPetUuids();
		scrollOffset = 0;
		rebuildPetWidgets();
	}

	Component getPetDisplayName(UUID uuid) {
		CompoundTag nbt = petNbtCache.get(uuid);
		if (nbt == null)
			return Component.literal("???");
		return PetDataLoader.displayName(minecraft, nbt);
	}

	// ============================
	// 渲染
	// ============================

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		// 先绘制面板，再在其上叠加自定义控件与覆盖层。
		this.renderBackground(g, mouseX, mouseY, partialTick);
		// 未选中的侧标签画在面板之前：面板会盖住它贴近边缘的那一截，看起来像从背后伸出。
		if (petsSideTab != null)
			petsSideTab.renderBehindPanel(g, mouseX, mouseY, partialTick);
		if (squadSideTab != null)
			squadSideTab.renderBehindPanel(g, mouseX, mouseY, partialTick);
		for (SideTabButton customBtn : customSideTabs) {
			customBtn.renderBehindPanel(g, mouseX, mouseY, partialTick);
		}
		TrulySideTabExtension activeCustom = getActiveCustomTab();
		boolean inCustomTab = activeCustom != null;

		if (fullscreenMode) {
			g.blitSprite(PANEL_BG_SPRITE, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
			g.blitSprite(INSET_BG_SPRITE, gridFrameX, gridFrameY, gridFrameW, gridFrameH);
			// 顶部深色工具栏遮罩条带（与 empty.png 上部 #373737 条带一致），覆盖上方一排按钮。
			g.fill(gridFrameX + 1, gridFrameY + 1, gridFrameX + gridFrameW - 1, gridFrameY + 16, 0xFF373737);
			g.fill(fsScrollbarX, fsScrollbarY, fsScrollbarX + SCROLLBAR_WIDTH, fsScrollbarY + fsScrollbarH, 0xFF8B8B8B);
			if (inCustomTab) {
				g.blitSprite(INSET_BG_SPRITE, customTabAreaX, customTabAreaY, customTabAreaW, customTabAreaH);
			} else if (!squadMode) {
				g.blitSprite(PREVIEW_BG_SPRITE, previewBoxX, previewBoxY, previewBoxW, previewBoxH);
			} else {
				// 队伍模式左栏顶部：旗帜选择 + 3x3 编队网格 + 队伍名与人数 + 群体召唤按钮
				g.blitSprite(INSET_BG_SPRITE, leftPaneX, leftPaneY, leftPaneW, FULLSCREEN_SQUAD_HEADER_H);
				renderSquadGrid(g, mouseX, mouseY);
				int count = selectedTeamSlots().size();
				Component teamInfo = Component.literal(count + "/" + teamCapacity);
				int infoX = leftPaneX + 33 - font().width(teamInfo) / 2;
				RenderHelper.drawString(g, font(), teamInfo, infoX, leftPaneY + 80, 0xFFFFFF);
			}
		} else {
			g.blit(TEXTURE, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight);
			if (!inCustomTab) {
				if (!squadMode) {
					withBlend(() -> g.blit(PET_PREVIEW_BACKGROUND,
							this.leftPos + PET_PREVIEW_BACKGROUND_X,
							this.topPos + PET_PREVIEW_BACKGROUND_Y,
							0, 0,
							PET_PREVIEW_BACKGROUND_SIZE, PET_PREVIEW_BACKGROUND_SIZE,
							PET_PREVIEW_BACKGROUND_SIZE, PET_PREVIEW_BACKGROUND_SIZE));
				} else {
					renderSquadGrid(g, mouseX, mouseY);
				}
			}
		}

		if (summonToPlayerButton != null) {
			summonToPlayerButton.visible = hasSelection() && !squadMode && !inCustomTab && !isSelectedRecycledGolemInSpace();
		}
		if (fullscreenButton != null) {
			fullscreenButton.visible = fullscreenMode || isDetailsSidebarOpen();
		}

		List<PetEntry> entriesToRender = new ArrayList<>();
		PetEntry selectedEntry = null;
		renderDropdowns.clear();
		boolean deferTeamSelector = fullscreenMode && squadMode
				&& teamSelectorButton != null && teamSelectorButton.visible && teamSelectorButton.isExpanded();
		for (GuiEventListener listener : this.children()) {
			if (listener instanceof CompactDropdown<?>) {
				renderDropdowns.add((Renderable) listener);
			} else if (listener instanceof PetEntry entry) {
				if (entry.isSelected()) selectedEntry = entry;
				else entriesToRender.add(entry);
			} else if (listener instanceof DeleteButton) {
				// 在下方实体预览之上渲染，这样大型模型不会盖住 X。
			} else if (!fullscreenMode && listener == fullscreenButton) {
				// 紧凑模式下在村民侧边栏之后渲染，防止被覆盖。
			} else if (deferTeamSelector && listener == teamSelectorButton) {
				// 全屏队伍模式下展开的队伍选择器画在最顶层，防止被 3x3 槽位或详情框遮挡。
			} else if (topTabWidgets.contains(listener)) {
				// 顶部标签页放在侧边栏之后的更高深度渲染，覆盖组合面板上边界。
			} else if (listener instanceof Renderable renderable) {
				renderable.render(g, mouseX, mouseY, partialTick);
			}
		}

		// 严格裁剪右侧宠物网格，防止滚动时 3D 实体或文字穿出边框。
		if (!entriesToRender.isEmpty() || selectedEntry != null) {
			final PetEntry sel = selectedEntry;
			g.flush();
			withScissor(g, gridClipLeft(), gridClipTop(), gridClipRight(), gridClipBottom(), () -> {
				for (PetEntry entry : entriesToRender) {
					entry.render(g, mouseX, mouseY, partialTick);
				}
				if (sel != null) sel.render(g, mouseX, mouseY, partialTick);
				g.flush();
			});
		}

		if (sortNeeded && !net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
			sortNeeded = false;
			onShiftReleased();
		}

		renderScrollBar(g);

		if (fullscreenMode) {
			resetLocationInteractionState();
			tpDimKey = null;
			if (inCustomTab) {
				notifyCustomTabSelectionIfNeeded();
				TrulySideTabContext tabCtx = buildCustomTabContext();
				renderAtDepth(g, PET_INFO_OVERLAY_Z,
						() -> activeCustom.renderContent(tabCtx, g, mouseX, mouseY, partialTick));
			} else if (hasSelection() && !squadMode) {
				withScissor(g, previewBoxX + 1, previewBoxY + 1,
						previewBoxX + previewBoxW - 1, previewBoxY + previewBoxH - 1,
						() -> renderPetPreview(g));
				renderAtDepth(g, PET_INFO_OVERLAY_Z, () -> renderHealthBar(g));
			}
			UUID selUuid = getSelectedUuid();
			LivingEntity preview = selUuid != null ? getPreviewEntity(selUuid) : null;
			renderAtDepth(g, PET_INFO_OVERLAY_Z, () -> detailsSidebar.renderEmbedded(
					g, font(), minecraft, this,
					detailsBoxX, detailsBoxY, detailsBoxW, detailsBoxH,
					mouseX, mouseY, selUuid, getSelectedNbt(), preview));
		} else {
			if (inCustomTab) {
				resetLocationInteractionState();
				tpDimKey = null;
				notifyCustomTabSelectionIfNeeded();
				TrulySideTabContext tabCtx = buildCustomTabContext();
				renderAtDepth(g, PET_INFO_OVERLAY_Z,
						() -> activeCustom.renderContent(tabCtx, g, mouseX, mouseY, partialTick));
			} else if (hasSelection() && !squadMode) {
				renderPetPreview(g);
				renderAtDepth(g, PET_INFO_OVERLAY_Z, () -> {
					renderHealthBar(g);
					renderPetInfo(g);
					renderPetLocation(g, mouseX, mouseY);
				});
			} else {
				resetLocationInteractionState();
				tpDimKey = null;
			}
			if (isDetailsSidebarOpen()) {
				UUID selUuid = getSelectedUuid();
				LivingEntity preview = selUuid != null ? getPreviewEntity(selUuid) : null;
				renderAtDepth(g, PET_INFO_OVERLAY_Z, () -> detailsSidebar.render(
						g, font(), minecraft, this.leftPos, this.topPos, this.imageHeight,
						mouseX, mouseY, selUuid, getSelectedNbt(), preview, nbtCacheRevision));
			}
		}

		boolean renderTopTabs = !topTabWidgets.isEmpty();
		boolean renderDelete = deleteButton != null && deleteButton.visible;
		boolean renderCompactFullscreen = !fullscreenMode && fullscreenButton != null && fullscreenButton.visible;
		if (renderTopTabs || renderDelete || renderCompactFullscreen) {
			renderAtDepth(g, PET_INFO_OVERLAY_Z + 1, () -> {
				if (renderTopTabs) {
					for (Renderable tabWidget : topTabWidgets) {
						tabWidget.render(g, mouseX, mouseY, partialTick);
					}
				}
				if (renderDelete) {
					deleteButton.render(g, mouseX, mouseY, partialTick);
				}
				if (renderCompactFullscreen) {
					fullscreenButton.render(g, mouseX, mouseY, partialTick);
				}
			});
		}

		// 保持展开的下拉框/队伍选择器位于宠物条目、详情栏和滚动条之上。
		if (!renderDropdowns.isEmpty() || deferTeamSelector) {
			renderAtDepth(g, LIST_DROPDOWN_OVERLAY_Z, () -> {
				for (Renderable dropdown : renderDropdowns) {
					dropdown.render(g, mouseX, mouseY, partialTick);
				}
				if (deferTeamSelector) {
					teamSelectorButton.render(g, mouseX, mouseY, partialTick);
				}
			});
		}

		// L2Tabs 悬浮提示覆盖层（必须在子控件之后渲染）
		renderTabTooltips(g, mouseX, mouseY, tabManager);
		for (TabWidget widget : tooltipWidgets) {
			widget.renderTooltip(g, mouseX, mouseY);
		}
		if (squadDragging) {
			if (squadDragAreaRecall) {
				renderAtDepth(g, LIST_DROPDOWN_OVERLAY_Z + 1, () -> withBlend(() -> g.blit(
						ABSORPTION_BOTTLE_ICON, mouseX - 8, mouseY - 8, 0, 0, 16, 16, 16, 16)));
			} else if (squadDragUuid != null) {
				LivingEntity dragged = getPreviewEntity(squadDragUuid);
				if (dragged != null) {
					renderMiniPet(g, mouseX, mouseY + 8,
							BASE_SCALE * SQUAD_PET_SCALE_RATIO, dragged);
				}
			}
		}
		renderEmptySlotTooltip(g, mouseX, mouseY);
		renderOccupiedSlotTooltip(g, mouseX, mouseY);
		renderAreaRecallSlotTooltip(g, mouseX, mouseY);
		renderReviveCostSlotTooltip(g, mouseX, mouseY);
		if ((fullscreenMode || isDetailsSidebarOpen()) && !squadDragging) {
			detailsSidebar.renderTooltip(g, font(), mouseX, mouseY);
		}
		if (inCustomTab) {
			activeCustom.renderTooltip(buildCustomTabContext(), g, mouseX, mouseY);
		}
	}

	private static void renderAtDepth(GuiGraphics graphics, double depth, Runnable renderer) {
		graphics.pose().pushPose();
		graphics.pose().translate(0.0, 0.0, depth);
		try {
			renderer.run();
			graphics.flush();
		} finally {
			graphics.pose().popPose();
		}
	}

	/** 空编队槽位的悬停悬浮提示：添加提示，或红色的队伍已满警告。 */
	private void renderEmptySlotTooltip(GuiGraphics g, int mouseX, int mouseY) {
		Map<Integer, UUID> members = selectedTeamSlots();
		int areaRecallSlot = selectedTeamVisibleAreaRecallSlot();
		int slot = squadMode ? squadSlotAt(mouseX, mouseY) : -1;
		boolean empty = slot >= 0 && slot != areaRecallSlot && (members == null || !members.containsKey(slot));
		Integer hovered = empty ? slot : null;
		if (!emptySlotHoverDelay.isReady(hovered))
			return;

		int count = members != null ? members.size() : 0;
		if (count >= teamCapacity) {
			g.renderTooltip(font, Component.translatable("trulybestfriends.squad.slot_hint_full")
					.withStyle(net.minecraft.ChatFormatting.RED), mouseX, mouseY);
		} else if (hasSelection()) {
			List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
			lines.add(Component.translatable("trulybestfriends.squad.slot_hint_add").getVisualOrderText());
			lines.add(Component.translatable("trulybestfriends.squad.slot_hint_drag").getVisualOrderText());
			g.renderTooltip(font, lines, mouseX, mouseY);
		}
	}

	/** 群体收回槽位的延迟悬停提示。 */
	private void renderAreaRecallSlotTooltip(GuiGraphics g, int mouseX, int mouseY) {
		if (!squadMode || squadDragging)
			return;
		int areaRecallSlot = selectedTeamVisibleAreaRecallSlot();
		int slot = areaRecallSlot > 0 ? squadSlotAt(mouseX, mouseY) : -1;
		Integer hovered = slot == areaRecallSlot ? slot : null;
		if (!areaRecallSlotHoverDelay.isReady(hovered))
			return;
		g.renderComponentTooltip(font, List.of(
				Component.translatable("trulybestfriends.squad.area_recall_slot"),
				Component.translatable("trulybestfriends.squad.area_recall_hint").withStyle(ChatFormatting.GRAY)
		), mouseX, mouseY);
	}

	/** 存在宠物的队伍槽位悬停提示：ModularGolems 傀儡展示物品形态提示框，其余生物展示类 Jade 样式的名称、血量与来源模组。 */
	private void renderOccupiedSlotTooltip(GuiGraphics g, int mouseX, int mouseY) {
		if (!squadMode || squadDragging)
			return;
		int slot = squadSlotAt(mouseX, mouseY);
		if (slot < 0)
			return;
		Map<Integer, UUID> members = selectedTeamSlots();
		UUID uuid = members != null ? members.get(slot) : null;
		if (uuid == null)
			return;

		CompoundTag nbt = petNbtCache.get(uuid);
		LivingEntity previewEntity = getPreviewEntity(uuid);
		if (ModularGolemsCompat.isGolemEntity(previewEntity)) {
			CachedGolemTooltip cached = golemTooltipCache.get(uuid);
			if (cached == null || cached.nbtRef() != nbt) {
				ItemStack stack = ModularGolemsCompat.buildClientTooltipStack(previewEntity, nbt);
				cached = new CachedGolemTooltip(nbt, stack);
				golemTooltipCache.put(uuid, cached);
			}
			if (!cached.stack().isEmpty()) {
				g.renderTooltip(font, cached.stack(), mouseX, mouseY);
				return;
			}
		}

		JadeCompat.Content jadeContent = JadeCompat.getEntityContent(uuid, previewEntity, nbt);
		if (jadeContent != null) {
			PetHealthTooltip.renderJade(g, mouseX, mouseY, previewEntity, jadeContent);
			return;
		}

		float currentHealth = nbt != null && nbt.contains("Health")
				? Math.max(0f, nbt.getFloat("Health"))
				: (previewEntity != null ? Math.max(0f, previewEntity.getHealth()) : 0f);
		float maxHealth = PetIOUtil.rawMaxHealthFrom(nbt);
		if (maxHealth <= 0f && previewEntity != null)
			maxHealth = previewEntity.getMaxHealth();
		if (maxHealth <= 0f)
			maxHealth = PetIOUtil.DEFAULT_MAX_HEALTH;

		Component petName = Component.empty().append(getPetDisplayName(uuid)).withStyle(ChatFormatting.WHITE);
		Component modName = Component.literal(resolveModDisplayName(nbt, previewEntity))
				.withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC);
		PetHealthTooltip.renderFallback(g, font, mouseX, mouseY, previewEntity, petName, modName, currentHealth,
				maxHealth);
	}

	private static String resolveModDisplayName(CompoundTag nbt, LivingEntity previewEntity) {
		ResourceLocation id = nbt != null && nbt.contains("EntityType")
				? ResourceLocation.tryParse(nbt.getString("EntityType"))
				: null;
		if (id == null && previewEntity != null)
			id = BuiltInRegistries.ENTITY_TYPE.getKey(previewEntity.getType());
		String ns = id != null ? id.getNamespace() : "";
		if (ns.isEmpty() || "minecraft".equals(ns))
			return "Minecraft";
		return ModList.get().getModContainerById(ns)
				.map(container -> container.getModInfo().getDisplayName())
				.orElse(ns);
	}

	private void renderSquadGrid(GuiGraphics g, int mouseX, int mouseY) {
		int gridX = squadGridX();
		int gridY = squadGridY();
		Map<Integer, UUID> members = selectedTeamSlots();
		boolean teamFull = members != null && members.size() >= teamCapacity;
		boolean showPlus = hasSelection() && members != null;
		int areaRecallSlot = selectedTeamVisibleAreaRecallSlot();
		int hoveredSlot = squadSlotAt(mouseX, mouseY);
		for (int cell = 0; cell < SQUAD_CELL_SLOTS.length; cell++) {
			if (SQUAD_CELL_SLOTS[cell] < 0)
				continue;
			int column = cell % 3;
			int row = cell / 3;
			int x = gridX + column * SQUAD_GRID_STEP;
			int y = gridY + row * SQUAD_GRID_STEP;
			g.blit(SQUAD_SLOT,
					x, y,
					0, 0,
					SQUAD_GRID_SLOT_SIZE, SQUAD_GRID_SLOT_SIZE,
					SQUAD_GRID_SLOT_SIZE, SQUAD_GRID_SLOT_SIZE);
			if (members != null) {
				UUID uuid = members.get(SQUAD_CELL_SLOTS[cell]);
				if (uuid == null) {
					if (SQUAD_CELL_SLOTS[cell] == areaRecallSlot) {
						final int bx = x + (SQUAD_GRID_SLOT_SIZE - 16) / 2;
						final int by = y + (SQUAD_GRID_SLOT_SIZE - 16) / 2;
						withBlend(() -> g.blit(ABSORPTION_BOTTLE_ICON, bx, by, 0, 0, 16, 16, 16, 16));
					} else if (teamFull) {
						g.blit(PLACEHOLDER,
								x + 1, y + 1,
								16, 16,
								0, 0,
								18, 18,
								18, 18);
					} else if (showPlus && SQUAD_CELL_SLOTS[cell] == hoveredSlot) {
						g.blit(PLUS_SIGN,
								x + (SQUAD_GRID_SLOT_SIZE - 16) / 2,
								y + (SQUAD_GRID_SLOT_SIZE - 16) / 2,
								0, 0, 16, 16, 16, 16);
					}
				} else {
					LivingEntity pet = getPreviewEntity(uuid);
					if (pet != null) {
						renderMiniPet(g,
								x + SQUAD_GRID_SLOT_SIZE / 2,
								y + SQUAD_GRID_SLOT_SIZE - 4,
								BASE_SCALE * SQUAD_PET_SCALE_RATIO, pet);
					}
				}
			}
		}
	}

	private void resetLocationInteractionState() {
		coordsHovered = false;
		waypointHovered = false;
		convertToItemHovered = false;
		boundRecalledHovered = false;
		unbindBoundHovered = false;
		reviveCostSlotSize = 0;
		reviveCostSlotIcon = null;
	}

	private void renderScrollBar(GuiGraphics g) {
		renderVillagerScrollbar(g, scrollbarX(), scrollbarY(), scrollbarH(),
				scrollOffset, petUuids.size() > maxVisible ? Math.max(1, getMaxScrollOffset()) : 0);
	}

	private void renderPetPreview(GuiGraphics g) {
		tpDimKey = null;
		tpSubLevelId = null;
		resetLocationInteractionState();

		UUID uuid = getSelectedUuid();
		if (uuid == null)
			return;
		LivingEntity entity = getPreviewEntity(uuid);
		if (entity == null)
			return;

		int ex = fullscreenMode ? previewBoxX + previewBoxW / 2 : this.leftPos + ENTITY_PREVIEW_OFFSET_X;
		int ey = fullscreenMode ? previewBoxY + previewBoxH - 12 : this.topPos + ENTITY_PREVIEW_OFFSET_Y;

		// 对于多部件 / 已缩放实体（IaF 龙、末影龙……）
		// 其模型动画由 yBodyRot 驱动，需要完整转一圈
		// （360°）模型才会重新对齐 —— 这就是
		// “必须拖拽 720° 才看起来正常”的现象。Ice & Fire 自己的
		// GuiDragon 通过完全不触碰 yBodyRot / yHeadRot /
		// setYRot（将它们保持在默认的 0°）并仅依赖
		// 传给 renderEntityInInventory 的四元数来避免这一点。
		//
		// 我们复刻这一做法：对于多部件实体（通过 getParts()
		// 或 getScale() > 1 检测）我们将 yBodyRot 保持为 0°，并把用户的
		// 水平拖拽（rotX）经由 rotateY 折入四元数，使
		// 模型保持其规范姿态，而整个渲染出的实体
		// 仍随鼠标旋转。普通宠物保持原来的
		// 由 yBodyRot 驱动的行为。
		boolean multipart = isMultipartPreview(entity);
		Quaternionf quat;
		Quaternionf quatPitch;
		if (multipart) {
			// 从实体模型头部位置自动检测 Y 基准偏移。
			// 标准模型（头部在 -Z）需要 0；非标准模型（头部在 +Z，
			// 例如 Ice & Fire 龙）需要 PI 才能面向相机。
			float yBase = detectMultipartYBase(entity);
			float pitch = multipartPitchRadians(rotY);
			quat = buildMultipartPose(
					yBase - rotX * 20f * ((float) Math.PI / 180f), pitch);
			quatPitch = new Quaternionf().rotateX(pitch);
		} else {
			quat = new Quaternionf().rotateZ((float) Math.PI);
			quatPitch = new Quaternionf().rotateX(rotY * 20f * ((float) Math.PI / 180f));
			quat.mul(quatPitch);
		}

		applyPreviewRotation(entity, multipart, rotX, rotY, true);

		renderEntityInInventory(g, ex, ey, currentScale, quat, quatPitch, entity);
	}

	private void renderHealthBar(GuiGraphics g) {
		CompoundTag nbt = getSelectedNbt();
		if (nbt == null)
			return;
		float currentHealth = PetIOUtil.healthFrom(nbt);
		float healthRatio = PetIOUtil.healthRatioFrom(nbt);

		int hx = fullscreenMode ? healthBarX : this.leftPos + HEART_X;
		int hy = fullscreenMode ? healthBarY : this.topPos + HEART_Y;
		int midW = fullscreenMode ? healthBarMiddleW : BAR_MIDDLE_WIDTH;

		g.blitSprite(HEART_CONTAINER, hx, hy, 9, 9);
		if (currentHealth > 0)
			g.blitSprite(HEART_FULL, hx, hy, 9, 9);

		int bx = hx + 11;
		int by = hy + 2;
		int total = midW + 10;
		renderThreePartHealthBar(g, HEALTH_BAR_BACKGROUND, bx, by, total, midW);

		int filled = Math.max(0, (int) (total * healthRatio));
		renderThreePartHealthBar(g, HEALTH_BAR_PROGRESS, bx, by, filled, midW);
	}

	private static void renderThreePartHealthBar(GuiGraphics g, ResourceLocation sprite,
			int x, int y, int visibleWidth, int middleMaxWidth) {
		final int capWidth = 5;
		final int spriteWidth = 182;
		final int spriteHeight = 5;
		int width = Mth.clamp(visibleWidth, 0, middleMaxWidth + capWidth * 2);

		int leftWidth = Math.min(capWidth, width);
		if (leftWidth > 0) {
			g.blitSprite(sprite, spriteWidth, spriteHeight, 0, 0,
					x, y, leftWidth, spriteHeight);
		}

		int middleWidth = Math.min(middleMaxWidth, Math.max(0, width - capWidth));
		if (middleWidth > 0) {
			g.blitSprite(sprite, spriteWidth, spriteHeight, capWidth, 0,
					x + capWidth, y, middleWidth, spriteHeight);
		}

		int rightWidth = Math.max(0, width - capWidth - middleMaxWidth);
		if (rightWidth > 0) {
			g.blitSprite(sprite, spriteWidth, spriteHeight, spriteWidth - capWidth, 0,
					x + capWidth + middleMaxWidth, y, rightWidth, spriteHeight);
		}
	}

	private void renderPetInfo(GuiGraphics g) {
		int lx = this.leftPos + PET_INFO_OFFSET_X;
		UUID uuid = getSelectedUuid();
		int nameY = this.topPos + NAME_Y;
		drawClippedScrollingString(g, getPetDisplayName(uuid), lx, nameY,
				PET_NAME_MAX_WIDTH, 0x000000);
	}

	private void renderPetLocation(GuiGraphics g, int mouseX, int mouseY) {
		CompoundTag nbt = getSelectedNbt();
		if (nbt == null)
			return;

		int lx = this.leftPos + PET_INFO_OFFSET_X;
		int ly = this.topPos + LOCATION_Y;
		reviveCostSlotSize = 0;
		reviveCostSlotIcon = null;

		// 死亡宠物：显示带物品图标的复活信息
		if (isDeadNbt(nbt)) {
			resetLocationInteractionState();
			tpDimKey = null;
			tpSubLevelId = null;
			// 白名单或全局自然死亡下的实体无法复活：显示警告而非物品图标
			if (Config.isNoReviveEntity(nbt.getString("EntityType"))) {
				Component warning = Component.translatable("trulybestfriends.revive.not_revivable")
						.withStyle(ChatFormatting.RED);
				int infoRight = this.leftPos + this.imageWidth - 4;
				int maxW = Math.min(infoRight - lx, 82);
				drawClippedScrollingString(g, warning, lx, ly, maxW, 0xFF0000);
				return;
			}
			var cost = Config.resolveReviveCost(nbt);
			if (cost.isFree())
				return;
			var item = resolveReviveItem(cost);
			if (item != null) {
				int maxTextWidth = this.imageWidth - PET_INFO_OFFSET_X - 4;
				int slotY = ly - 2;
				int textY = slotY + 5;
				ItemStack icon = new ItemStack(item, 1);
				RenderHelper.ReviveCostStatus status = RenderHelper.checkReviveCostStatus(
						minecraft.player, nbt, item, cost.count());

				Component prefixText = Component.translatable("trulybestfriends.revive.prefix");
				Component suffixText = Component.translatable("trulybestfriends.revive.suffix");
				int prefixW = font().width(prefixText);
				int suffixW = font().width(suffixText);
				boolean fitPrefixSuffix = prefixW + 2 + RenderHelper.COST_SLOT_SIZE + 2 + suffixW <= maxTextWidth;

				final Component leftLabel = fitPrefixSuffix
						? prefixText
						: Component.translatable("trulybestfriends.sidebar.revive_cost").append(": ");
				final int slotX = lx + font().width(leftLabel) + 2;
				final boolean showSuffix = fitPrefixSuffix;

				reviveCostSlotX = slotX;
				reviveCostSlotY = slotY;
				reviveCostSlotSize = RenderHelper.COST_SLOT_SIZE;
				reviveCostSlotIcon = icon;
				reviveCostSlotOwned = status.owned();
				reviveCostSlotRequired = cost.count();
				reviveCostSlotEnough = status.enough();

				g.flush();
				withScissor(g, lx, slotY - 1, lx + maxTextWidth, slotY + RenderHelper.COST_SLOT_SIZE + 1, () -> {
					RenderHelper.drawString(g, font(), leftLabel, lx, textY, 0x000000);
					RenderHelper.renderCostSlot(g, font(), icon, cost.count(), slotX, slotY, status.enough());
					if (showSuffix) {
						RenderHelper.drawString(g, font(), suffixText, slotX + RenderHelper.COST_SLOT_SIZE + 2, textY, 0x000000);
					}
					g.flush();
				});
			}
			return;
		}

		if (!nbt.contains("Pos"))
			return;

		UUID uuid = getSelectedUuid();
		if (uuid != null && isPetOnShoulder(uuid)) {
			resetLocationInteractionState();
			tpDimKey = null;
			tpSubLevelId = null;
			int maxTextWidth = this.imageWidth - PET_INFO_OFFSET_X - 4;
			drawClippedScrollingString(g,
					Component.translatable("trulybestfriends.shoulder.on_shoulder"),
					lx, ly, maxTextWidth, 0x000000);
			return;
		}

		var pos = nbt.getList("Pos", 6);
		if (pos.size() < 3)
			return;

		int x = (int) Math.round(pos.getDouble(0));
		int y = (int) Math.round(pos.getDouble(1));
		int z = (int) Math.round(pos.getDouble(2));
		String dimKey = nbt.contains("Dimension") ? nbt.getString("Dimension") : "";
		boolean isItemForm = ModularGolemsCompat.isItemForm(nbt);
		boolean isRecalled = nbt.getBoolean("Recalled");
		boolean isRecycledInSpace = ModularGolemsCompat.isRecycleRevivable(nbt) && !isItemForm;
		boolean isBoundRecalled = isRecalled && !isItemForm && BoundRecallGroup.isBoundRecalled(nbt);
		boolean canConvertToItem = (isRecalled || isRecycledInSpace) && !isItemForm
				&& ModularGolemsCompat.isLoaded()
				&& ModularGolemsCompat.isGolemSnapshot(nbt);
		boolean hideCoords = isItemForm || isRecalled || isRecycledInSpace;
		int infoRight = this.leftPos + this.imageWidth - 4;
		int maxTextWidth = infoRight - lx;

		boolean compactThreeLines = isBoundRecalled && canConvertToItem;
		int statusY = compactThreeLines ? ly - 4 : ly;
		int unbindY = compactThreeLines ? ly + 4 : ly + 10;
		int convertY = compactThreeLines ? ly + 12 : ly + 10;
		int lineHitHeight = compactThreeLines ? 8 : 10;

		// 第 1 行：世界名称，对已收回 / 已绑定收回 / 收回为物品的宠物显示对应状态
		if (hideCoords) {
			coordsHovered = false;
			waypointHovered = false;
			tpDimKey = null;
			tpSubLevelId = null;
			String statusKey = isItemForm
					? "trulybestfriends.coords.recalled_as_item"
					: (isBoundRecalled ? "trulybestfriends.coords.bound_recalled" : "trulybestfriends.coords.recalled");
			Component statusText = Component.translatable(statusKey);
			int statusVisibleWidth = Math.min(font().width(statusText), maxTextWidth);
			boundRecalledHovered = isBoundRecalled
					&& mouseX >= lx && mouseX <= lx + statusVisibleWidth
					&& mouseY >= statusY && mouseY < statusY + lineHitHeight;
			drawClippedScrollingString(g, statusText, lx, statusY, maxTextWidth, 0xAA5555);
		} else {
			boundRecalledHovered = false;
			drawClippedScrollingString(g, dimensionDisplayName(dimKey), lx, ly, maxTextWidth, 0x000000);
		}

		// 第 2 行：限时警告或交互链接 / 坐标
		if (warningText != null && System.currentTimeMillis() < warningUntil
				&& warningUuid != null && warningUuid.equals(getSelectedUuid())) {
			// 警告占用了第二行：必须清掉悬停态，否则上一帧残留的 true 会让点击仍然生效。
			coordsHovered = false;
			waypointHovered = false;
			convertToItemHovered = false;
			unbindBoundHovered = false;
			int warnColor = hideCoords ? 0xFFFF55 : 0xFF5555;
			drawClippedScrollingString(g, warningText, lx, ly + 10, maxTextWidth, warnColor);
			if (boundRecalledHovered) {
				List<Component> names = getBoundGroupDisplayNames(BoundRecallGroup.getGroupId(nbt));
				if (!names.isEmpty())
					g.renderComponentTooltip(font(), names, mouseX, mouseY);
			}
			return;
		}

		if (hideCoords) {
			unbindBoundHovered = isBoundRecalled
					&& drawHoverLink(g, "trulybestfriends.coords.unbind_bound_recalled",
							lx, unbindY, maxTextWidth, lineHitHeight, mouseX, mouseY);
			convertToItemHovered = canConvertToItem
					&& drawHoverLink(g, "trulybestfriends.coords.convert_golem_to_item",
							lx, convertY, maxTextWidth, lineHitHeight, mouseX, mouseY);
			if (boundRecalledHovered) {
				List<Component> names = getBoundGroupDisplayNames(BoundRecallGroup.getGroupId(nbt));
				if (!names.isEmpty())
					g.renderComponentTooltip(font(), names, mouseX, mouseY);
			}
			return;
		}
		convertToItemHovered = false;
		unbindBoundHovered = false;

		String coordStr = x + " " + y + " " + z;
		int coordVisibleWidth = Math.min(font().width(coordStr), maxTextWidth);
		boolean coordAreaHovered = mouseX >= lx && mouseX <= lx + coordVisibleWidth
				&& mouseY >= ly + 10 && mouseY <= ly + 20;
		boolean canTp = !dimKey.isEmpty() && minecraft.player != null && minecraft.player.isCreative();
		// 没有传送能力（生存模式）时，若装了 Xaero's Minimap 且小地图里有宠物所在维度的容器，
		// 坐标这一行改成「创建临时路径点」的入口。跨维度也允许，只是落点建在宠物那个维度里。
		boolean canCreateWaypoint = coordAreaHovered && !canTp && !dimKey.isEmpty() && minecraft.player != null
				&& XaeroWaypointCompat.isAvailable()
				&& hasXaeroWorldCached(dimKey);
		coordsHovered = canTp && coordAreaHovered;
		waypointHovered = canCreateWaypoint && coordAreaHovered;
		int color = (coordsHovered || waypointHovered) ? 0xFFAA00 : 0x000000;
		drawClippedScrollingString(g, Component.literal(coordStr), lx, ly + 10,
				maxTextWidth, color);

		tpDimKey = dimKey;
		tpX = x;
		tpY = y;
		tpZ = z;
		tpSubLevelId = SableCompat.readSubLevelId(nbt);

		if (coordsHovered) {
			g.renderTooltip(font(), Component.translatable("trulybestfriends.teleport.hint"), mouseX, mouseY);
		} else if (waypointHovered) {
			g.renderTooltip(font(), Component.translatable("trulybestfriends.waypoint.hint"), mouseX, mouseY);
		}
	}

	private void renderReviveCostSlotTooltip(GuiGraphics g, int mouseX, int mouseY) {
		if (reviveCostSlotSize <= 0 || reviveCostSlotIcon == null || squadDragging) return;
		if (mouseX >= reviveCostSlotX && mouseX < reviveCostSlotX + reviveCostSlotSize
				&& mouseY >= reviveCostSlotY && mouseY < reviveCostSlotY + reviveCostSlotSize) {
			g.renderComponentTooltip(font(),
					RenderHelper.buildCostSlotTooltip(reviveCostSlotIcon,
							reviveCostSlotOwned, reviveCostSlotRequired, reviveCostSlotEnough),
					mouseX, mouseY);
		}
	}

	/** 在宠物最后已知位置创建临时路径点。同一只宠物重复创建时，旧点由 tracker 顶掉。 */
	private void createPetWaypoint() {
		UUID uuid = getSelectedUuid();
		if (uuid == null)
			return;
		String name = getPetDisplayName(uuid).getString();
		XaeroWaypointCompat.Handle handle = XaeroWaypointCompat.createTemporaryWaypoint(
				name, tpX, tpY, tpZ, tpDimKey);
		if (handle == null) {
			showWarning(Component.translatable("trulybestfriends.waypoint.failed"), uuid);
			return;
		}
		// 宠物在 Sable 子级里时坐标是子级本地坐标，与世界坐标不是同一空间，跳过 10 格判定。
		PetWaypointTracker.register(uuid, handle, tpSubLevelId == null);
		// 装了世界地图时顺手打开并把画面移到路径点；跨维度会连地图维度一起切过去。
		// 没装或版本不符时静默失败，路径点本身已经建好了。
		XaeroWorldMapCompat.openAt(handle.getDimension(), tpX, tpZ);
	}

	boolean isPetOnShoulder(UUID petUuid) {
		if (minecraft.player == null)
			return false;
		CompoundTag left = minecraft.player.getShoulderEntityLeft();
		if (left.contains("UUID") && left.getUUID("UUID").equals(petUuid))
			return true;
		CompoundTag right = minecraft.player.getShoulderEntityRight();
		return right.contains("UUID") && right.getUUID("UUID").equals(petUuid);
	}

	private boolean drawHoverLink(GuiGraphics g, String langKey, int lx, int y,
			int maxTextWidth, int lineHitHeight, int mouseX, int mouseY) {
		Component text = Component.translatable(langKey);
		int visibleWidth = Math.min(font().width(text), maxTextWidth);
		boolean hovered = mouseX >= lx && mouseX <= lx + visibleWidth
				&& mouseY >= y && mouseY < y + lineHitHeight;
		drawClippedScrollingString(g, text, lx, y, maxTextWidth, hovered ? 0xFFAA00 : 0x000000);
		return hovered;
	}

	boolean hasXaeroWorldCached(String dimKey) {
		long now = System.currentTimeMillis();
		if (!dimKey.equals(cachedXaeroDimKey) || (now - cachedXaeroCheckMs) >= 1000L) {
			cachedXaeroDimKey = dimKey;
			cachedXaeroCheckMs = now;
			cachedXaeroHasWorld = XaeroWaypointCompat.hasWorldForDimension(dimKey);
		}
		return cachedXaeroHasWorld;
	}

	void unbindSelectedBoundPet() {
		UUID selected = getSelectedUuid();
		if (selected == null) return;
		unbindBoundHovered = false;
		boundRecalledHovered = false;
		clearOptimisticBoundRecalled(selected, false);
		PacketDistributor.sendToServer(new UnbindRecalledGroupPacket(selected));
	}

	void convertSelectedGolemToItem() {
		UUID selected = getSelectedUuid();
		if (selected == null) return;
		convertToItemHovered = false;
		clearOptimisticBoundRecalled(selected, false);
		PacketDistributor.sendToServer(new ConvertRecalledGolemToItemPacket(selected));
	}

	void teleportToSelectedPet(String dimKey, int x, int y, int z, UUID subLevelId) {
		PacketDistributor.sendToServer(new TeleportToPetPacket(dimKey, x, y, z, subLevelId));
	}

	void createPetWaypointFor(String dimKey, int x, int y, int z, UUID subLevelId) {
		tpDimKey = dimKey;
		tpX = x;
		tpY = y;
		tpZ = z;
		tpSubLevelId = subLevelId;
		createPetWaypoint();
	}

	private void drawClippedScrollingString(GuiGraphics g, Component text,
			int x, int y, int maxWidth, int color) {
		if (maxWidth <= 0)
			return;
		if (font().width(text) <= maxWidth) {
			RenderHelper.drawString(g, font(), text, x, y, color);
			return;
		}
		g.flush();
		withScissor(g, x, y, x + maxWidth, y + 10, () -> {
			RenderHelper.drawScrollingString(g, font(), text, x, y, maxWidth, color);
			g.flush();
		});
	}

	// ============================
	// 鼠标输入
	// ============================

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double verticalDelta) {
		if (speciesFilterButton != null
				&& speciesFilterButton.mouseScrolled(mouseX, mouseY, horizontalDelta, verticalDelta)) {
			return true;
		}
		if (gridColsButton != null && gridColsButton.handleScroll(mouseX, mouseY, verticalDelta)) {
			return true;
		}
		if ((fullscreenMode || isDetailsSidebarOpen())
				&& detailsSidebar.mouseScrolled(mouseX, mouseY, verticalDelta)) {
			return true;
		}
		TrulySideTabExtension activeCustomScroll = getActiveCustomTab();
		if (activeCustomScroll != null
				&& activeCustomScroll.mouseScrolled(buildCustomTabContext(), mouseX, mouseY, verticalDelta)) {
			return true;
		}
		if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
			areaRecallRange = Mth.clamp(areaRecallRange + (verticalDelta > 0 ? 1 : -1), 1, 16);
			return true;
		}
		if (hasSelection() && isOverEntityPreview(mouseX, mouseY)) {
			// 按比例缩放：每一格都乘以/除以一个固定
			// 因子，因此每步的相对变化与
			// 当前缩放值无关且恒定。边界与当前
			// 实体自动计算的 referenceScale 成正比，所以巨型龙（较小的
			// referenceScale）和微小宠物（较大的 referenceScale）各自获得
			// 相同的相对缩放范围，而不是共用固定数值。
			float factor = verticalDelta > 0 ? 1.1f : (1f / 1.1f);
			currentScale = Mth.clamp(currentScale * factor, referenceScale * 0.5f, referenceScale * 2.0f);
			return true;
		}
		if (petUuids.size() > maxVisible && isOverList(mouseX, mouseY)) {
			if (verticalDelta > 0)
				scrollOffset = Math.max(0, scrollOffset - gridColumns);
			else {
				scrollOffset += gridColumns;
				snapScrollOffset();
			}
			rebuildPetWidgets();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalDelta, verticalDelta);
	}

	/**
	 * 光标事件入口：驱动队伍选择面板的「鼠标离开就收起」。
	 *
	 * <p>
	 * {@code Screen} 不会把 mouseMoved 转发给子控件（它继承的是
	 * {@code GuiEventListener} 的空实现），而收起判定又必须用光标事件自己的
	 * 坐标——原因见 {@link TeamSelectorButton#onMouseMoved}——所以在这里转发
	 * 一次，不要挪到渲染回调里做。
	 * </p>
	 */
	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		if (teamSelectorButton != null)
			teamSelectorButton.onMouseMoved(mouseX, mouseY);
		super.mouseMoved(mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (teamSelectorButton != null && teamSelectorButton.isExpanded()) {
			if (teamSelectorButton.mouseClicked(mx, my, button))
				return true;
			teamSelectorButton.collapse();
		}
		if (speciesFilterButton != null && speciesFilterButton.mouseClicked(mx, my, button)) {
			// 下拉框互斥展开，避免同时弹出多个列表。
			collapseToolbarDropdowns(speciesFilterButton);
			return true;
		}
		if (sortModeDropdown != null && sortModeDropdown.mouseClicked(mx, my, button)) {
			collapseToolbarDropdowns(sortModeDropdown);
			return true;
		}
		TrulySideTabExtension activeCustomClick = getActiveCustomTab();
		if (activeCustomClick != null
				&& activeCustomClick.mouseClicked(buildCustomTabContext(), mx, my, button)) {
			return true;
		}
		if (button == 0 && squadMode) {
			int slot = squadSlotAt(mx, my);
			if (slot >= 0) {
				UUID member = squadMemberAtSlot(slot);
				if (member != null) {
					startSquadDrag(true, true, member, slot, mx, my);
					return true;
				}
				if (slot == selectedTeamVisibleAreaRecallSlot()) {
					startSquadAreaRecallDrag(slot, mx, my);
					return true;
				}
				Map<Integer, UUID> slots = selectedTeamSlots();
				if (hasSelection() && slots != null && slots.size() < teamCapacity) {
					UUID uuid = getSelectedUuid();
					if (uuid != null) {
						assignSquadMemberLocally(selectedTeamColor(), slot, uuid);
						refreshAreaRecallSlotLocally(selectedTeamColor());
						PacketDistributor.sendToServer(
								SetTeamMemberPacket.assign(selectedTeamIndex, slot, uuid));
						return true;
					}
				}
			}
			PetEntry entry = squadPetEntryAt(mx, my);
			if (entry != null && entry.petUuid() != null) {
				startSquadDrag(false, false, entry.petUuid(), -1, mx, my);
			}
		}
		if (button == 0 && hasSelection() && isOverEntityPreview(mx, my)
				&& !(deleteButton != null && deleteButton.visible && deleteButton.isMouseOver(mx, my))) {
			isDraggingEntity = true;
			return true;
		}
		if (button == 0 && petUuids.size() > maxVisible && clickScrollbar(mx, my))
			return true;
		if ((fullscreenMode || isDetailsSidebarOpen()) && detailsSidebar.mouseClicked(mx, my, button)) {
			return true;
		}
		if (button == 0 && unbindBoundHovered) {
			UUID selected = getSelectedUuid();
			if (selected != null) {
				unbindBoundHovered = false;
				boundRecalledHovered = false;
				clearOptimisticBoundRecalled(selected, false);
				PacketDistributor.sendToServer(new UnbindRecalledGroupPacket(selected));
				return true;
			}
		}
		if (button == 0 && convertToItemHovered) {
			UUID selected = getSelectedUuid();
			if (selected != null) {
				convertToItemHovered = false;
				clearOptimisticBoundRecalled(selected, false);
				PacketDistributor.sendToServer(new ConvertRecalledGolemToItemPacket(selected));
				return true;
			}
		}
		if (button == 0 && waypointHovered && tpDimKey != null && !tpDimKey.isEmpty()) {
			createPetWaypoint();
			return true;
		}
		if (button == 0 && coordsHovered && tpDimKey != null && !tpDimKey.isEmpty()) {
			PacketDistributor.sendToServer(new TeleportToPetPacket(
					tpDimKey, tpX, tpY, tpZ, tpSubLevelId));
			return true;
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (squadDragging)
			return true;
		if (squadDragPending && button == 0) {
			double deltaX = mx - squadDragStartX;
			double deltaY = my - squadDragStartY;
			if (deltaX * deltaX + deltaY * deltaY > 16.0) {
				squadDragging = true;
				squadDragPending = false;
				squadDragConsumed = false;
				return true;
			}
		}
		if (speciesFilterButton != null && speciesFilterButton.mouseDragged(mx, my, button, dx, dy))
			return true;
		if (isDraggingScrollbar) {
			dragScrollbar(my);
			return true;
		}
		if ((fullscreenMode || isDetailsSidebarOpen()) && detailsSidebar.mouseDragged(my))
			return true;
		TrulySideTabExtension activeCustomDrag = getActiveCustomTab();
		if (activeCustomDrag != null
				&& activeCustomDrag.mouseDragged(buildCustomTabContext(), mx, my, button, dx, dy)) {
			return true;
		}
		if (isDraggingEntity) {
			float sens = -Mth.clamp(
					BASE_DRAG_SENSITIVITY * ((float) REFERENCE_WINDOW_WIDTH / this.minecraft.getWindow().getWidth()),
					0.25f, 0.5f);
			rotX += (float) dx * sens;
			rotY = Mth.clamp(rotY + (float) dy * sens, -75f, -71f);
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (button == 0) {
			if (squadDragging) {
				resolveSquadDrop(mx, my);
				return true;
			}
			if (squadDragPending) {
				squadDragPending = false;
				if (squadDragConsumed) {
					squadDragConsumed = false;
					clearSquadDrag();
					return true;
				}
			}
		}
		if (speciesFilterButton != null && speciesFilterButton.mouseReleased(mx, my, button))
			return true;
		if (button == 0) {
			if (detailsSidebar.mouseReleased(button))
				return true;
			TrulySideTabExtension activeCustomRel = getActiveCustomTab();
			if (activeCustomRel != null
					&& activeCustomRel.mouseReleased(buildCustomTabContext(), mx, my, button)) {
				return true;
			}
			if (isDraggingEntity) {
				isDraggingEntity = false;
				return true;
			}
			if (isDraggingScrollbar) {
				isDraggingScrollbar = false;
				return true;
			}
		}
		return super.mouseReleased(mx, my, button);
	}

	private boolean isOverEntityPreview(double mx, double my) {
		if (squadMode)
			return false;
		if (fullscreenMode) {
			return mx >= previewBoxX && mx < previewBoxX + previewBoxW
					&& my >= previewBoxY && my < previewBoxY + previewBoxH;
		}
		int ex = this.leftPos + ENTITY_PREVIEW_OFFSET_X;
		int ey = this.topPos + ENTITY_PREVIEW_OFFSET_Y;
		int s = 50;
		return mx >= ex - s / 2 && mx <= ex + s / 2 && my >= ey - s + 10 && my <= ey + 10;
	}

	private boolean isOverList(double mx, double my) {
		return mx >= gridClipLeft() && mx < gridClipRight()
				&& my >= gridClipTop() && my < gridClipBottom();
	}

	private boolean clickScrollbar(double mx, double my) {
		int barX = scrollbarX();
		int barY = scrollbarY();
		int barH = scrollbarH();
		if (mx < barX || mx >= barX + SCROLLBAR_WIDTH || my < barY || my >= barY + barH)
			return false;

		int thumbY = villagerThumbY(barY, barH, scrollOffset, Math.max(1, getMaxScrollOffset()));

		if (my >= thumbY && my < thumbY + SCROLLBAR_THUMB_HEIGHT) {
			isDraggingScrollbar = true;
			return true;
		}
		if (my < thumbY)
			scrollOffset = Math.max(0, scrollOffset - maxVisible);
		else
			scrollOffset += maxVisible;
		snapScrollOffset();
		rebuildPetWidgets();
		return true;
	}

	private void dragScrollbar(double my) {
		float progress = villagerDragProgress(my, scrollbarY(), scrollbarH());
		scrollOffset = Math.round(progress * getMaxScrollOffset());
		snapScrollOffset();
		rebuildPetWidgets();
	}

	// ============================
	// 杂项
	// ============================

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
