package dev.obsidian.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Schrift des Clients: Inter (assets/obsidianclient/font/inter.json).
 *
 * Gilt nur fuer Text, den der Obsidian Client selbst zeichnet (Menue, Meldungen, Panels, Beschriftungen).
 * Minecraft selbst – Hauptmenue, Optionen, Chat, Inventar, Schilder, F3 – behaelt seine normale Schrift,
 * weil die Standardschrift nicht mehr ueberschrieben wird.
 */
public final class Ui {
    /** Stil mit der Inter-Schrift; jeder Client-Text bekommt ihn. */
    public static final Style STYLE = Style.EMPTY.withFont(
            new FontDescription.Resource(Identifier.fromNamespaceAndPath("obsidianclient", "inter")));

    private Ui() {}

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    /** Text in der Client-Schrift. */
    public static Component text(String s) {
        return Component.literal(s == null ? "" : s).setStyle(STYLE);
    }

    /** Breite in der Client-Schrift (immer diese nehmen, sonst passt das Layout nicht). */
    public static int width(String s) {
        if (s == null || s.isEmpty()) return 0;
        return font().width(text(s));
    }

    /** Laengster Anfang von s, der in die Breite passt (wie plainSubstrByWidth, nur mit Inter). */
    public static String cut(String s, int width) {
        if (s == null || s.isEmpty() || width <= 0) return "";
        if (width(s) <= width) return s;
        return font().substrByWidth(text(s), width).getString();
    }

    /** Bricht einen Text auf die Breite um (Zeilen behalten die Client-Schrift). */
    public static List<FormattedCharSequence> split(String s, int width) {
        return font().split(text(s), Math.max(1, width));
    }

    public static void draw(GuiGraphics g, String s, int x, int y, int color) {
        draw(g, s, x, y, color, false);
    }

    public static void draw(GuiGraphics g, String s, int x, int y, int color, boolean shadow) {
        if (s == null || s.isEmpty()) return;
        g.drawString(font(), text(s), x, y, color, shadow);
    }

    /** Fuer Zeilen aus {@link #split} – die tragen die Schrift schon in sich. */
    public static void draw(GuiGraphics g, FormattedCharSequence s, int x, int y, int color, boolean shadow) {
        g.drawString(font(), s, x, y, color, shadow);
    }
}
