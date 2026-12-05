package com.kasper.orbitalarsenal.bukkit.ui;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Unified Adventure chat card and 54-slot GUI typography helpers for OrbitalArsenal.
 */
public final class ChatUi {

    public static final TextColor GOLD = TextColor.color(0xFFE082);
    public static final TextColor GUI_TITLE = TextColor.color(0xD97706);
    public static final TextColor AMBER = TextColor.color(0xE08A1E);
    public static final TextColor SAND = TextColor.color(0xDCD5CB);
    public static final TextColor MUTED = TextColor.color(0x9E9589);
    public static final TextColor RAIL = NamedTextColor.DARK_GRAY;
    public static final TextColor MINT = TextColor.color(0x6EE7B7);
    public static final TextColor CYAN = TextColor.color(0xA9DFFF);
    public static final TextColor CORAL = TextColor.color(0xFF8080);
    public static final TextColor VIOLET = TextColor.color(0xD8B4F8);

    private ChatUi() {
    }

    public static TextColor parseColor(String hex, TextColor fallback) {
        if (hex == null || hex.isBlank()) {
            return fallback != null ? fallback : GOLD;
        }
        TextColor parsed = TextColor.fromHexString(hex.trim());
        return parsed != null ? parsed : (fallback != null ? fallback : GOLD);
    }

    public static Component header(String icon, String title, String subtitle) {
        Component sub = (subtitle != null && !subtitle.isBlank())
                ? Component.text(subtitle, SAND)
                : null;
        return header(icon, title, sub);
    }

    public static Component header(String icon, String title, Component subtitle) {
        String prefix = (icon != null && !icon.isBlank()) ? icon + " " : "▋ ";
        Component comp = Component.text(prefix, GOLD)
                .append(Component.text(title != null ? title : "", GOLD));
        if (subtitle != null) {
            comp = comp.append(Component.text(" · ", RAIL))
                    .append(subtitle.decoration(TextDecoration.BOLD, TextDecoration.State.FALSE));
        }
        return comp;
    }

    public static Component rail(String label, Component value) {
        return Component.text("│ ", RAIL)
                .append(Component.text(label + " ", SAND))
                .append(Component.text("· ", RAIL))
                .append(value.decoration(TextDecoration.BOLD, TextDecoration.State.FALSE));
    }

    public static Component rail(String label, String value, TextColor valueColor) {
        return rail(label, Component.text(value != null ? value : "", valueColor));
    }

    public static Component railText(Component body) {
        return Component.text("│ ", RAIL).append(body);
    }

    public static Component railText(String text, TextColor color) {
        return Component.text("│ ", RAIL).append(Component.text(text != null ? text : "", color));
    }

    public static Component pill(String label, TextColor color, ClickEvent click, Component hover) {
        Component comp = Component.text("[" + label + "]", color);
        if (click != null) {
            comp = comp.clickEvent(click);
        }
        if (hover != null) {
            comp = comp.hoverEvent(HoverEvent.showText(hover));
        }
        return comp;
    }

    public static Component pillRun(String label, TextColor color, String command, String hoverText) {
        return pill(label, color, ClickEvent.runCommand(command), Component.text(hoverText, SAND));
    }

    public static Component pillSuggest(String label, TextColor color, String command, String hoverText) {
        return pill(label, color, ClickEvent.suggestCommand(command), Component.text(hoverText, SAND));
    }

    public static Component pillUrl(String label, TextColor color, String url, String hoverText) {
        return pill(label, color, ClickEvent.openUrl(url), Component.text(hoverText, SAND));
    }

    public static Component pillCopy(String label, TextColor color, String textToCopy, String hoverText) {
        return pill(label, color, ClickEvent.copyToClipboard(textToCopy), Component.text(hoverText, SAND));
    }

    public static Component actions(Component... pills) {
        Component row = Component.text("│ ", RAIL);
        boolean first = true;
        for (Component pill : pills) {
            if (pill == null) {
                continue;
            }
            if (!first) {
                row = row.append(Component.text("  "));
            }
            row = row.append(pill);
            first = false;
        }
        return row;
    }

    public static Component helpLine(String cmd, String desc) {
        String base = cmd.split(" ")[0];
        return helpLine(cmd, desc, "Click to insert " + base);
    }

    public static Component helpLine(String cmd, String desc, String hoverHint) {
        String base = cmd.split(" ")[0];
        return Component.text("│ ", RAIL)
                .append(Component.text(cmd, CYAN)
                        .clickEvent(ClickEvent.suggestCommand(base + " "))
                        .hoverEvent(HoverEvent.showText(Component.text(hoverHint, SAND))))
                .append(Component.text(" · ", RAIL))
                .append(Component.text(desc, SAND));
    }

    public static Component clean(Component c) {
        return c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static List<Component> cleanLore(List<Component> raw) {
        List<Component> out = new ArrayList<>(raw.size());
        for (Component c : raw) {
            out.add(clean(c));
        }
        return out;
    }

    public static Component guiTitle(String title, TextColor color) {
        TextColor c = color != null ? color : GUI_TITLE;
        return clean(Component.text("▸ ", NamedTextColor.DARK_GRAY)
                .append(Component.text(title != null ? title : "", c)));
    }

    public static Component loreRail(String label, String value, TextColor valueColor) {
        return Component.text("│ ", RAIL)
                .append(Component.text(label + " ", SAND))
                .append(Component.text("· ", RAIL))
                .append(Component.text(value != null ? value : "", valueColor));
    }

    public static Component loreAction(String key, String desc) {
        return Component.text("▶ ", GOLD)
                .append(Component.text(key + " ", SAND))
                .append(Component.text("· ", RAIL))
                .append(Component.text(desc, NamedTextColor.WHITE));
    }

    public static Component loreSecondaryAction(String key, String desc) {
        return Component.text("▶ ", CYAN)
                .append(Component.text(key + " ", SAND))
                .append(Component.text("· ", RAIL))
                .append(Component.text(desc, NamedTextColor.WHITE));
    }

    public static ItemStack blankPane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(clean(Component.text(" ")));
            meta.setHideTooltip(true);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    public static void fillOrangeGray54(Inventory inv) {
        ItemStack border = blankPane(Material.ORANGE_STAINED_GLASS_PANE);
        ItemStack inner = blankPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 54; i++) {
            inv.setItem(i, border);
        }
        for (int i = 10; i <= 43; i++) {
            int col = i % 9;
            if (col >= 1 && col <= 7) {
                inv.setItem(i, inner);
            }
        }
    }

    public static ItemStack guiButton(Material mat, Component name, List<Component> lore, boolean glint) {
        ItemStack stack = new ItemStack(mat != null ? mat : Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(clean(name));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(cleanLore(lore));
            }
            if (glint) {
                meta.setEnchantmentGlintOverride(Boolean.TRUE);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
