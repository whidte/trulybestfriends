package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.network.PetEntitySnapshot;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleFunction;

/**
 * L2 Library / L2Tabs 可选属性构成提示兼容层（Forge 1.20.1）：
 * 仅在 {@code l2tabs} 加载时启用，复刻数值页悬浮提示并兼容服务端快照与旧版 NBT。
 */
public final class L2AttributeTooltipCompat {
    public static final int OP_ADD = 0;
    public static final int OP_MULTIPLY_BASE = 1;
    public static final int OP_MULTIPLY_TOTAL = 2;

    private static final Comparator<ModifierEntry> MODIFIER_ORDER = Comparator
            .comparingInt(ModifierEntry::operation)
            .thenComparing(m -> m.name() != null ? m.name() : "")
            .thenComparingDouble(ModifierEntry::amount);

    private static final ThreadLocal<DecimalFormat> NUMBER_FORMAT = ThreadLocal.withInitial(() ->
            new DecimalFormat("#.##", DecimalFormatSymbols.getInstance(Locale.ROOT)));

    private L2AttributeTooltipCompat() {}

    public record ModifierEntry(String name, int operation, double amount) {}

    public record AttributeBreakdown(double base, List<ModifierEntry> modifiers) {
        public AttributeBreakdown {
            modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
        }
    }

    private static final boolean LOADED = CompatReflect.isModLoaded("l2tabs");

    public static boolean isLoaded() {
        return LOADED;
    }

    public static void writeDetail(LivingEntity living, CompoundTag details, String key, Attribute attr) {
        AttributeBreakdown breakdown = fromAttributeInstance(living.getAttribute(attr));
        if (breakdown != null) details.put(key, serializeBreakdown(breakdown));
    }

    @Nullable
    public static AttributeBreakdown resolve(CompoundTag nbt, @Nullable LivingEntity preview,
                                             String snapKey, Attribute attr,
                                             @Nullable Double fallbackTotal, String... nbtNames) {
        AttributeBreakdown details = readFromDetailsTag(nbt, snapKey);
        if (details != null) return details;
        if (preview != null && preview.getAttributes().hasAttribute(attr)) {
            AttributeBreakdown live = fromAttributeInstance(preview.getAttribute(attr));
            if (live != null) return live;
        }
        AttributeBreakdown vanilla = readFromVanillaNbt(nbt, nbtNames);
        if (vanilla != null) return vanilla;
        return fallbackTotal != null ? new AttributeBreakdown(fallbackTotal, List.of()) : null;
    }

    @Nullable
    public static AttributeBreakdown fromAttributeInstance(@Nullable AttributeInstance instance) {
        if (instance == null) return null;
        List<ModifierEntry> entries = new ArrayList<>();
        for (AttributeModifier mod : instance.getModifiers()) {
            int op;
            switch (mod.getOperation()) {
                case ADDITION:
                    op = OP_ADD;
                    break;
                case MULTIPLY_BASE:
                    op = OP_MULTIPLY_BASE;
                    break;
                case MULTIPLY_TOTAL:
                    op = OP_MULTIPLY_TOTAL;
                    break;
                default:
                    continue;
            }
            entries.add(new ModifierEntry(mod.getName(), op, mod.getAmount()));
        }
        return new AttributeBreakdown(instance.getBaseValue(), sorted(entries));
    }

    private static boolean isSorted(List<ModifierEntry> entries) {
        for (int i = 1; i < entries.size(); i++) {
            if (MODIFIER_ORDER.compare(entries.get(i - 1), entries.get(i)) > 0) return false;
        }
        return true;
    }

    public static CompoundTag serializeBreakdown(AttributeBreakdown breakdown) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("base", breakdown.base());
        List<ModifierEntry> mods = isSorted(breakdown.modifiers())
                ? breakdown.modifiers() : sorted(breakdown.modifiers());
        if (!mods.isEmpty()) {
            ListTag list = new ListTag();
            for (ModifierEntry m : mods) {
                CompoundTag entry = new CompoundTag();
                entry.putString("name", m.name() != null ? m.name() : "");
                entry.putByte("op", (byte) m.operation());
                entry.putDouble("amount", m.amount());
                list.add(entry);
            }
            tag.put("modifiers", list);
        }
        return tag;
    }

    @Nullable
    public static AttributeBreakdown readFromDetailsTag(@Nullable CompoundTag nbt, String snapKey) {
        if (nbt == null || snapKey == null
                || !nbt.contains(PetEntitySnapshot.ATTRIBUTE_DETAILS_TAG, Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag details = nbt.getCompound(PetEntitySnapshot.ATTRIBUTE_DETAILS_TAG);
        if (!details.contains(snapKey, Tag.TAG_COMPOUND)) return null;
        CompoundTag entry = details.getCompound(snapKey);
        if (!entry.contains("base", Tag.TAG_ANY_NUMERIC)) return null;

        List<ModifierEntry> mods = new ArrayList<>();
        if (entry.contains("modifiers", Tag.TAG_LIST)) {
            for (Tag raw : entry.getList("modifiers", Tag.TAG_COMPOUND)) {
                CompoundTag mod = (CompoundTag) raw;
                int op = mod.getByte("op");
                if (op >= OP_ADD && op <= OP_MULTIPLY_TOTAL) {
                    mods.add(new ModifierEntry(mod.getString("name"), op, mod.getDouble("amount")));
                }
            }
        }
        return new AttributeBreakdown(entry.getDouble("base"), sorted(mods));
    }

    @Nullable
    public static AttributeBreakdown readFromVanillaNbt(@Nullable CompoundTag nbt, String... nbtNames) {
        if (nbt == null || nbtNames == null || nbtNames.length == 0) return null;
        AttributeBreakdown v = readVanillaList(nbt, "attributes", "id", "base", "modifiers", "id", "amount", true, nbtNames);
        return v != null ? v : readVanillaList(nbt, "Attributes", "Name", "Base", "Modifiers", "Name", "Amount", false, nbtNames);
    }

    @Nullable
    private static AttributeBreakdown readVanillaList(
            CompoundTag nbt, String listKey, String idKey, String baseKey,
            String modsKey, String modNameKey, String modAmtKey, boolean stringOp, String[] nbtNames) {
        if (!nbt.contains(listKey, Tag.TAG_LIST)) return null;
        for (Tag raw : nbt.getList(listKey, Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) raw;
            if (!matchesAttrName(tag.getString(idKey), nbtNames)) continue;
            List<ModifierEntry> mods = new ArrayList<>();
            if (tag.contains(modsKey, Tag.TAG_LIST)) {
                for (Tag rawMod : tag.getList(modsKey, Tag.TAG_COMPOUND)) {
                    CompoundTag mod = (CompoundTag) rawMod;
                    int op = stringOp ? parseStringOperation(mod.getString("operation")) : mod.getInt("Operation");
                    if (op >= OP_ADD && op <= OP_MULTIPLY_TOTAL) {
                        mods.add(new ModifierEntry(mod.getString(modNameKey), op, mod.getDouble(modAmtKey)));
                    }
                }
            }
            return new AttributeBreakdown(tag.getDouble(baseKey), sorted(mods));
        }
        return null;
    }

    public static List<Component> buildTooltip(String attrDescriptionId, AttributeBreakdown breakdown, boolean shiftDown) {
        double addv = 0.0, mbase = 0.0, mtotal = 1.0;
        for (ModifierEntry m : breakdown.modifiers()) {
            if (m.operation() == OP_ADD) addv += m.amount();
            else if (m.operation() == OP_MULTIPLY_BASE) mbase += m.amount();
            else if (m.operation() == OP_MULTIPLY_TOTAL) mtotal *= 1.0 + m.amount();
        }
        double base = breakdown.base();
        double total = (base + addv) * (1.0 + mbase) * mtotal;

        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(attrDescriptionId).withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("menu.tabs.attribute.base", number("", base)).withStyle(ChatFormatting.BLUE));
        appendSection(lines, "menu.tabs.attribute.add", numberSigned("", addv),
                breakdown.modifiers(), OP_ADD, shiftDown, v -> numberSigned("", v));
        appendSection(lines, "menu.tabs.attribute.mult_base", numberSigned("%", mbase * 100.0),
                breakdown.modifiers(), OP_MULTIPLY_BASE, shiftDown, v -> numberSigned("%", v * 100.0));
        appendSection(lines, "menu.tabs.attribute.mult_all", number("x", mtotal),
                breakdown.modifiers(), OP_MULTIPLY_TOTAL, shiftDown, v -> number("x", 1.0 + v));
        lines.add(Component.translatable("menu.tabs.attribute.format",
                number("", base), numberSigned("", addv), numberSigned("", mbase),
                number("", mtotal), number("", total)));
        if (!shiftDown) {
            lines.add(Component.translatable("menu.tabs.attribute.detail").withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    private static void appendSection(List<Component> lines, String langKey, Component summary,
                                      List<ModifierEntry> mods, int op, boolean shiftDown,
                                      DoubleFunction<MutableComponent> fmt) {
        lines.add(Component.translatable(langKey, summary).withStyle(ChatFormatting.BLUE));
        if (!shiftDown) return;
        for (ModifierEntry m : mods) {
            if (m.operation() != op) continue;
            MutableComponent line = fmt.apply(m.amount());
            if (m.name() != null && !m.name().isEmpty()) {
                line.append(Component.literal("  (" + m.name() + ")").withStyle(ChatFormatting.DARK_GRAY));
            }
            lines.add(line);
        }
    }

    private static MutableComponent number(String prefix, double val) {
        return Component.literal(prefix + formatNumber(val)).withStyle(ChatFormatting.GREEN);
    }

    private static MutableComponent numberSigned(String suffix, double val) {
        double safe = sanitize(val);
        return safe >= 0.0
                ? Component.literal("+" + formatNumber(safe) + suffix).withStyle(ChatFormatting.GREEN)
                : Component.literal("-" + formatNumber(-safe) + suffix).withStyle(ChatFormatting.RED);
    }

    private static String formatNumber(double val) {
        String formatted = NUMBER_FORMAT.get().format(sanitize(val));
        return "-0".equals(formatted) ? "0" : formatted;
    }

    private static List<ModifierEntry> sorted(List<ModifierEntry> mods) {
        return mods.isEmpty() ? List.of() : mods.stream().sorted(MODIFIER_ORDER).toList();
    }

    private static double sanitize(double val) {
        return (!Double.isFinite(val) || val == 0.0) ? 0.0 : val;
    }

    private static int parseStringOperation(String op) {
        switch (op) {
            case "add_value":
                return OP_ADD;
            case "add_multiplied_base":
                return OP_MULTIPLY_BASE;
            case "add_multiplied_total":
                return OP_MULTIPLY_TOTAL;
            default:
                return -1;
        }
    }

    private static boolean matchesAttrName(String id, String... names) {
        for (String name : names) {
            if (name.equals(id) || ("minecraft:" + name).equals(id)) return true;
        }
        return false;
    }
}
