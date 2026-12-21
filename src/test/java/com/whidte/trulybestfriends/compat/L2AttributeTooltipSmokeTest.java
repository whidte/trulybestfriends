package com.whidte.trulybestfriends.compat;

import com.whidte.trulybestfriends.compat.L2AttributeTooltipCompat.AttributeBreakdown;
import com.whidte.trulybestfriends.compat.L2AttributeTooltipCompat.ModifierEntry;
import com.whidte.trulybestfriends.network.PetEntitySnapshot;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.List;
import java.util.Objects;

/**
 * 裸 JVM 冒烟测试：验证 L2Tabs 风格属性构成快照的 NBT 序列化确定性、
 * 1.21.1/1.20.1 原版 NBT 回退解析，以及悬浮提示格式与 Shift 细节展开。
 */
public final class L2AttributeTooltipSmokeTest {
    private L2AttributeTooltipSmokeTest() {}

    public static void main(String[] args) {
        testDetailsNbtRoundTripAndDeterminism();
        testVanillaNbtFallbackBothVersions();
        testTooltipFormatAndShiftDetails();
        testNegativeZeroNormalization();
        System.out.println("L2AttributeTooltipSmokeTest: passed");
    }

    private static void testDetailsNbtRoundTripAndDeterminism() {
        List<ModifierEntry> orderA = List.of(
                new ModifierEntry("mod:b", L2AttributeTooltipCompat.OP_MULTIPLY_TOTAL, 0.25),
                new ModifierEntry("mod:a", L2AttributeTooltipCompat.OP_ADD, 4.0),
                new ModifierEntry("mod:c", L2AttributeTooltipCompat.OP_MULTIPLY_BASE, 0.2)
        );
        List<ModifierEntry> orderB = List.of(
                new ModifierEntry("mod:c", L2AttributeTooltipCompat.OP_MULTIPLY_BASE, 0.2),
                new ModifierEntry("mod:a", L2AttributeTooltipCompat.OP_ADD, 4.0),
                new ModifierEntry("mod:b", L2AttributeTooltipCompat.OP_MULTIPLY_TOTAL, 0.25)
        );

        CompoundTag tagA = L2AttributeTooltipCompat.serializeBreakdown(new AttributeBreakdown(20.0, orderA));
        CompoundTag tagB = L2AttributeTooltipCompat.serializeBreakdown(new AttributeBreakdown(20.0, orderB));
        require(tagA.equals(tagB), "serialized modifier order must be deterministic");

        CompoundTag petNbt = new CompoundTag();
        CompoundTag details = new CompoundTag();
        details.put("max_health", tagA);
        petNbt.put(PetEntitySnapshot.ATTRIBUTE_DETAILS_TAG, details);

        AttributeBreakdown parsed = L2AttributeTooltipCompat.readFromDetailsTag(petNbt, "max_health");
        require(parsed != null, "failed to read TBF_AttributeDetails");
        require(Math.abs(parsed.base() - 20.0) < 1e-9, "base mismatch");
        require(parsed.modifiers().size() == 3, "modifier count mismatch");
        require(parsed.modifiers().get(0).operation() == L2AttributeTooltipCompat.OP_ADD, "sorted op[0]");
        require("mod:a".equals(parsed.modifiers().get(0).name()), "sorted name[0]");
        require(parsed.modifiers().get(1).operation() == L2AttributeTooltipCompat.OP_MULTIPLY_BASE, "sorted op[1]");
        require(parsed.modifiers().get(2).operation() == L2AttributeTooltipCompat.OP_MULTIPLY_TOTAL, "sorted op[2]");
    }

    private static void testVanillaNbtFallbackBothVersions() {
        // 1.21.1 format: attributes[{id, base, modifiers:[{id, amount, operation}]}]
        CompoundTag nbt121 = new CompoundTag();
        ListTag attrs121 = new ListTag();
        CompoundTag entry121 = new CompoundTag();
        entry121.putString("id", "minecraft:generic.armor");
        entry121.putDouble("base", 2.0);
        ListTag mods121 = new ListTag();
        CompoundTag mod121a = new CompoundTag();
        mod121a.putString("id", "minecraft:armor.chestplate");
        mod121a.putDouble("amount", 8.0);
        mod121a.putString("operation", "add_value");
        mods121.add(mod121a);
        CompoundTag mod121b = new CompoundTag();
        mod121b.putString("id", "mod:scale");
        mod121b.putDouble("amount", 0.5);
        mod121b.putString("operation", "add_multiplied_total");
        mods121.add(mod121b);
        entry121.put("modifiers", mods121);
        attrs121.add(entry121);
        nbt121.put("attributes", attrs121);

        AttributeBreakdown parsed121 = L2AttributeTooltipCompat.readFromVanillaNbt(nbt121, "generic.armor");
        require(parsed121 != null, "failed to parse 1.21.1 attributes");
        require(Math.abs(parsed121.base() - 2.0) < 1e-9, "1.21.1 base mismatch");
        require(parsed121.modifiers().size() == 2, "1.21.1 modifier count mismatch");
        require(parsed121.modifiers().get(0).operation() == L2AttributeTooltipCompat.OP_ADD, "1.21.1 op 0");
        require(parsed121.modifiers().get(1).operation() == L2AttributeTooltipCompat.OP_MULTIPLY_TOTAL, "1.21.1 op 2");

        // 1.20.1 format: Attributes[{Name, Base, Modifiers:[{Name, Amount, Operation}]}]
        CompoundTag nbt120 = new CompoundTag();
        ListTag attrs120 = new ListTag();
        CompoundTag entry120 = new CompoundTag();
        entry120.putString("Name", "minecraft:generic.attack_damage");
        entry120.putDouble("Base", 4.0);
        ListTag mods120 = new ListTag();
        CompoundTag mod120 = new CompoundTag();
        mod120.putString("Name", "Strength");
        mod120.putDouble("Amount", 0.25);
        mod120.putInt("Operation", 1);
        mods120.add(mod120);
        entry120.put("Modifiers", mods120);
        attrs120.add(entry120);
        nbt120.put("Attributes", attrs120);

        AttributeBreakdown parsed120 = L2AttributeTooltipCompat.readFromVanillaNbt(nbt120, "generic.attack_damage");
        require(parsed120 != null, "failed to parse 1.20.1 Attributes");
        require(Math.abs(parsed120.base() - 4.0) < 1e-9, "1.20.1 base mismatch");
        require(parsed120.modifiers().size() == 1, "1.20.1 modifier count mismatch");
        require("Strength".equals(parsed120.modifiers().get(0).name()), "1.20.1 mod name mismatch");
        require(parsed120.modifiers().get(0).operation() == L2AttributeTooltipCompat.OP_MULTIPLY_BASE, "1.20.1 op 1");
    }

    private static void testTooltipFormatAndShiftDetails() {
        AttributeBreakdown breakdown = new AttributeBreakdown(10.0, List.of(
                new ModifierEntry("bonus", L2AttributeTooltipCompat.OP_ADD, 5.0),
                new ModifierEntry("", L2AttributeTooltipCompat.OP_ADD, -1.0),
                new ModifierEntry("tamed_scale", L2AttributeTooltipCompat.OP_MULTIPLY_BASE, 0.2),
                new ModifierEntry("weakness", L2AttributeTooltipCompat.OP_MULTIPLY_TOTAL, -0.5)
        ));
        // (10 + 4) * (1 + 0.2) * 0.5 = 8.4

        List<Component> compact = L2AttributeTooltipCompat.buildTooltip(
                "attribute.name.generic.max_health", breakdown, false);
        require(compact.size() == 7, "compact tooltip expected 7 lines, got " + compact.size());
        requireColor(compact.get(0), ChatFormatting.GOLD, "title color");
        requireTranslatable(compact.get(0), "attribute.name.generic.max_health");
        requireColor(compact.get(1), ChatFormatting.BLUE, "base line color");
        requireTranslatableArgText(compact.get(1), "menu.tabs.attribute.base", 0, "10", ChatFormatting.GREEN);
        requireTranslatableArgText(compact.get(2), "menu.tabs.attribute.add", 0, "+4", ChatFormatting.GREEN);
        requireTranslatableArgText(compact.get(3), "menu.tabs.attribute.mult_base", 0, "+20%", ChatFormatting.GREEN);
        requireTranslatableArgText(compact.get(4), "menu.tabs.attribute.mult_all", 0, "x0.5", ChatFormatting.GREEN);

        TranslatableContents fmt = requireTranslatable(compact.get(5), "menu.tabs.attribute.format");
        require(fmt.getArgs().length == 5, "format args length");
        requireArgText((Component) fmt.getArgs()[0], "10", ChatFormatting.GREEN);
        requireArgText((Component) fmt.getArgs()[1], "+4", ChatFormatting.GREEN);
        requireArgText((Component) fmt.getArgs()[2], "+0.2", ChatFormatting.GREEN);
        requireArgText((Component) fmt.getArgs()[3], "0.5", ChatFormatting.GREEN);
        requireArgText((Component) fmt.getArgs()[4], "8.4", ChatFormatting.GREEN);

        requireTranslatable(compact.get(6), "menu.tabs.attribute.detail");
        requireColor(compact.get(6), ChatFormatting.GRAY, "detail hint color");

        List<Component> expanded = L2AttributeTooltipCompat.buildTooltip(
                "attribute.name.generic.max_health", breakdown, true);
        // 6 base lines + 4 modifier lines (no detail prompt)
        require(expanded.size() == 10, "expanded tooltip expected 10 lines, got " + expanded.size());
        require("+5  (bonus)".equals(expanded.get(3).getString()), "add mod 1: " + expanded.get(3).getString());
        requireColor(expanded.get(3), ChatFormatting.GREEN, "add mod 1 color");
        requireColor(expanded.get(3).getSiblings().get(0), ChatFormatting.DARK_GRAY, "add mod 1 name color");
        require("-1".equals(expanded.get(4).getString()), "empty name omits parens: " + expanded.get(4).getString());
        requireColor(expanded.get(4), ChatFormatting.RED, "negative add mod color");
        require("+20%  (tamed_scale)".equals(expanded.get(6).getString()),
                "mult_base mod: " + expanded.get(6).getString());
        require("x0.5  (weakness)".equals(expanded.get(8).getString()),
                "mult_total mod: " + expanded.get(8).getString());
        requireTranslatable(expanded.get(9), "menu.tabs.attribute.format");
    }

    private static void testNegativeZeroNormalization() {
        AttributeBreakdown negZero = new AttributeBreakdown(-0.0, List.of(
                new ModifierEntry("cancel_a", L2AttributeTooltipCompat.OP_ADD, 1.0),
                new ModifierEntry("cancel_b", L2AttributeTooltipCompat.OP_ADD, -1.0)
        ));
        List<Component> lines = L2AttributeTooltipCompat.buildTooltip("attr.test", negZero, false);
        requireTranslatableArgText(lines.get(1), "menu.tabs.attribute.base", 0, "0", ChatFormatting.GREEN);
        requireTranslatableArgText(lines.get(2), "menu.tabs.attribute.add", 0, "+0", ChatFormatting.GREEN);
    }

    private static TranslatableContents requireTranslatable(Component component, String key) {
        require(component.getContents() instanceof TranslatableContents tc,
                "expected TranslatableContents for key " + key);
        TranslatableContents tc = (TranslatableContents) component.getContents();
        require(key.equals(tc.getKey()), "expected key " + key + " but was " + tc.getKey());
        return tc;
    }

    private static void requireTranslatableArgText(Component component, String key, int argIdx,
                                                   String expectedText, ChatFormatting expectedColor) {
        TranslatableContents tc = requireTranslatable(component, key);
        require(argIdx < tc.getArgs().length && tc.getArgs()[argIdx] instanceof Component,
                "missing arg " + argIdx + " on " + key);
        requireArgText((Component) tc.getArgs()[argIdx], expectedText, expectedColor);
    }

    private static void requireArgText(Component arg, String expectedText, ChatFormatting expectedColor) {
        require(expectedText.equals(arg.getString()),
                "expected '" + expectedText + "' but got '" + arg.getString() + "'");
        requireColor(arg, expectedColor, "arg '" + expectedText + "'");
    }

    private static void requireColor(Component component, ChatFormatting expected, String label) {
        TextColor expectedColor = TextColor.fromLegacyFormat(expected);
        require(Objects.equals(component.getStyle().getColor(), expectedColor),
                label + " color expected " + expected + " but was " + component.getStyle().getColor());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
