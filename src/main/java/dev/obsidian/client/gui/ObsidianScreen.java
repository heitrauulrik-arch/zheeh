package dev.obsidian.client.gui;

import dev.obsidian.client.ObsidianClient;
import dev.obsidian.client.module.Module;
import dev.obsidian.client.module.PlayerMemory;
import dev.obsidian.client.render.Draw;
import dev.obsidian.client.render.Ui;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.setting.ActionSetting;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.ColorToggleSetting;
import dev.obsidian.client.setting.HintSetting;
import dev.obsidian.client.setting.InfoSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.ModeSetting;
import dev.obsidian.client.setting.NameListSetting;
import dev.obsidian.client.setting.PickerSetting;
import dev.obsidian.client.setting.Section;
import dev.obsidian.client.setting.Setting;
import dev.obsidian.client.setting.StringSetting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Das Obsidian-GUI: 6 Kaestchen in der Mitte, Klick oeffnet die Einstellungen,
 * Rechtsklick schaltet ein Modul direkt an/aus. Alles weich gerundet und
 * kantengeglaettet, Schalter, Regler, Hover und Seitenwechsel sind animiert.
 */
public class ObsidianScreen extends Screen {
    private static final int PAD = 14;
    private static final int GAP = 7;
    private static final int TILE_H = 86;
    /** Breite Leiste fuer Module ab Nummer 7 (autortp). */
    private static final int WIDE_H = 44;
    private static final int ROW_H = 16;
    private static final int SLIDER_ROW_H = 27;
    private static final int MODE_ROW_H = 32;
    /** Auswahlliste (alle Bloecke/Items/Entities): Kopfzeile + Suchfeld + so viele Zeilen. */
    private static final int PICK_ROWS = 9;
    private static final int PICK_H = ROW_H + 18 + PICK_ROWS * ROW_H + 18;
    private static final int HEADER_H = 22 + 14;
    private static final int DETAIL_TOP = 34;
    private static final int FOOTER_H = 14;

    private static final float R_PANEL = 9f;
    private static final float R_CARD = 7f;
    private static final float R_SMALL = 5f;

    private static final float TOGGLE_W = 20f, TOGGLE_H = 11f;

    /** Klickflaeche. slider != null: Schieberegler zwischen sx und sx+sw. */
    private record Hit(int x, int y, int w, int h, Runnable action, Runnable rightAction, boolean clipped,
                       IntSetting slider, float sx, float sw) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** Schluessel fuer Animationswerte: Objekt + Art. */
    private record Key(Object o, int kind) {}

    private static final int K_ON = 0, K_HOVER = 1, K_SLIDE = 2, K_DRAG = 3, K_PAGE = 4;
    private static final Object BACK = new Object();
    private static final Object PANEL = new Object();
    private static final Object RESET = new Object();
    private static final Object SCROLL = new Object();

    private final List<Hit> hits = new ArrayList<>();
    /** Listen, die mit dem Mausrad selbst scrollen (statt der ganzen Seite). */
    private record PickArea(int x, int y, int w, int h, PickerSetting p) {}
    private final List<PickArea> pickAreas = new ArrayList<>();
    private final Map<Key, Float> anims = new HashMap<>();
    private Module detail = null;
    private double scroll = 0;
    private double scrollTarget = 0;
    private int maxScroll = 0;
    private int clipTop = 0, clipBottom = 0;
    private boolean clipping = false;

    private IntSetting dragging = null;
    /** Textfeld, in das gerade getippt wird (oder null). */
    private StringSetting editing = null;
    /** Welches Textfeld war beim letzten Klick offen? (erneuter Klick darauf schliesst es) */
    private StringSetting editingBeforeClick = null;
    private float dragX = 0, dragW = 1;
    private long resetArmedUntil = 0;
    /** "Alle entfernen" einer Namensliste: erst nach zweitem Klick. */
    private NameListSetting clearArmedFor = null;
    private long clearArmedUntil = 0;

    private long lastNanos = 0;
    private float dt = 0f;
    private float openT = 0f;
    private float pageT = 1f;
    private float panelH = -1f;

    public ObsidianScreen() {
        super(Component.literal("Obsidian Client"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (detail != null) {
            openPage(null);
        } else {
            super.onClose();
        }
    }

    @Override
    public void removed() {
        ObsidianClient.saveConfig();
        super.removed();
    }

    private void openPage(Module m) {
        detail = m;
        scroll = 0;
        scrollTarget = 0;
        dragging = null;
        editing = null;
        resetArmedUntil = 0;
        pageT = 0f;
    }

    // ---------------- Animation ----------------

    private void tickTime() {
        long now = System.nanoTime();
        dt = lastNanos == 0 ? 0f : Math.min(0.1f, (now - lastNanos) / 1_000_000_000f);
        lastNanos = now;
        openT = Math.min(1f, openT + dt / 0.14f);
        pageT = Math.min(1f, pageT + dt / 0.16f);
        scroll += (scrollTarget - scroll) * Math.min(1f, dt * 18f);
        if (Math.abs(scrollTarget - scroll) < 0.25) scroll = scrollTarget;
    }

    /** Laeuft linear mit "speed" pro Sekunde auf das Ziel zu; beim ersten Mal sofort am Ziel. */
    private float approach(Object o, int kind, float target, float speed) {
        Key k = new Key(o, kind);
        Float cur = anims.get(k);
        float c = cur == null ? target : cur;
        float step = dt * speed;
        c += Math.max(-step, Math.min(step, target - c));
        anims.put(k, c);
        return c;
    }

    /** Weiches Nachziehen (exponentiell), z. B. fuer Positionen. */
    private float smooth(Object o, int kind, float target, float rate) {
        Key k = new Key(o, kind);
        Float cur = anims.get(k);
        float c = cur == null ? target : cur;
        c += (target - c) * Math.min(1f, dt * rate);
        if (Math.abs(target - c) < 0.01f) c = target;
        anims.put(k, c);
        return c;
    }

    private static float ease(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    private static float easeOut(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    private float onAnim(Object o, boolean on) {
        return ease(approach(o, K_ON, on ? 1f : 0f, 11f));
    }

    private float hoverAnim(Object o, boolean hover) {
        return ease(approach(o, K_HOVER, hover ? 1f : 0f, 16f));
    }

    private static boolean inside(int mx, int my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ---------------- Rahmen ----------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        float e = easeOut(openT);
        g.fill(0, 0, width, height, Theme.mulAlpha(Theme.OVERLAY, e));
    }

    private void addHit(int x, int y, int w, int h, Runnable action) {
        addHit(x, y, w, h, action, null);
    }

    private void addHit(int x, int y, int w, int h, Runnable action, Runnable right) {
        if (clipping && (y + h < clipTop || y > clipBottom)) return;
        hits.add(new Hit(x, y, w, h, action, right, clipping, null, 0, 0));
    }

    private void addSlider(int x, int y, int w, int h, IntSetting s, float sx, float sw) {
        if (clipping && (y + h < clipTop || y > clipBottom)) return;
        hits.add(new Hit(x, y, w, h, null, null, clipping, s, sx, sw));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        tickTime();
        super.render(g, mouseX, mouseY, delta);
        hits.clear();
        pickAreas.clear();

        if (dragging != null) dragging.setFraction((mouseX - dragX) / dragW);

        int pw = Math.min(476, width - 16);
        int inner = pw - PAD * 2;
        int contentH = detail == null ? gridHeight() : detailHeight(inner);
        int targetH = Math.min(PAD + HEADER_H + contentH + PAD + (detail == null ? FOOTER_H : 0), height - 16);
        if (panelH < 0) panelH = targetH;
        panelH = smooth(PANEL, K_SLIDE, targetH, 26f);
        int ph = Math.round(panelH);
        int px = (width - pw) / 2;
        int py = Math.max(8, (height - ph) / 2);

        // Oeffnen: leicht reinzoomen
        float e = easeOut(openT);
        float k = 0.965f + 0.035f * e;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        float cx = px + pw / 2f, cy = py + ph / 2f;
        pose.translate(cx, cy);
        pose.scale(k, k);
        pose.translate(-cx, -cy - (1f - e) * 4f);

        Draw.shadow(g, px, py + 3, pw, ph, R_PANEL, 18f, Theme.lerp(Theme.SHADOW, Theme.ACCENT_2, 0.14f), 0.6f);
        Draw.card(g, px, py, pw, ph, R_PANEL, Theme.PANEL, Theme.PANEL_BORDER);
        Draw.accentLine(g, px + R_PANEL, py, pw - R_PANEL * 2, Theme.ACCENT, Theme.ACCENT_2);

        drawHeader(g, px, py, pw, mouseX, mouseY);
        int top = py + PAD + HEADER_H;
        int footer = detail == null ? FOOTER_H : 0;
        int visible = ph - PAD - HEADER_H - PAD - footer;
        int targetVisible = targetH - PAD - HEADER_H - PAD - footer;
        maxScroll = Math.max(0, contentH - targetVisible);
        scrollTarget = Math.max(0, Math.min(scrollTarget, maxScroll));
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        clipTop = top - 4;
        clipBottom = top + visible + 4;
        clipping = true;
        g.enableScissor(px + 1, clipTop, px + pw - 1, Math.min(py + ph - 2, clipBottom));
        // Seitenwechsel: kurz von rechts hereingleiten
        float pe = easeOut(pageT);
        int slideX = Math.round((1f - pe) * 10f);
        if (detail == null) {
            drawGrid(g, px + PAD + slideX, top - (int) Math.round(scroll), inner, mouseX, mouseY);
        } else {
            drawDetail(g, px + PAD + slideX, top - (int) Math.round(scroll), inner, mouseX, mouseY);
        }
        g.disableScissor();
        clipping = false;

        if (detail == null) {
            String hint = "Klick: Einstellungen   ·   Rechtsklick: an/aus";
            Ui.draw(g, hint, px + (pw - Ui.width(hint)) / 2, py + ph - PAD - 6, Theme.FAINT, false);
        }

        if (maxScroll > 0) {
            int barH = Math.max(18, visible * visible / Math.max(1, contentH));
            int barY = top + (int) ((visible - barH) * (scroll / maxScroll));
            float hb = hoverAnim(SCROLL, inside(mouseX, mouseY, px + pw - 10, top, 10, visible));
            Draw.pill(g, px + pw - 6.5f, barY, 3f, barH, Theme.withAlpha(Theme.ACCENT, 0.45f + 0.35f * hb));
        }
        pose.popMatrix();
    }

    // ---------------- Kopfzeile ----------------

    private void drawHeader(GuiGraphics g, int px, int py, int pw, int mx, int my) {
        int x = px + PAD;
        int y = py + PAD;
        Draw.card(g, x, y, 22, 22, R_SMALL + 1, 0xFF1A1426, 0xFF3A2F4D);
        drawShard(g, x + 11, y + 4);

        Ui.draw(g, "Obsidian", x + 30, y + 3, Theme.TEXT, false);
        Ui.draw(g, "Client", x + 30 + Ui.width("Obsidian "), y + 3, Theme.ACCENT, false);
        int active = 0;
        for (Module m : ObsidianClient.MODULES) if (m.isEnabled()) active++;
        Ui.draw(g, "v" + ObsidianClient.VERSION + " · 1.21.11 · " + active + "/" + ObsidianClient.MODULES.size() + " aktiv", x + 30, y + 13, Theme.FAINT, false);

        String hint = "zum Öffnen";
        KeyMapping open = ObsidianClient.openKey();
        String key = open != null ? open.getTranslatedKeyMessage().getString() : "Rechte Shift";
        int hx = px + pw - PAD - Ui.width(hint);
        Ui.draw(g, hint, hx, y + 7, Theme.FAINT, false);
        int kw = Ui.width(key) + 10;
        Draw.card(g, hx - kw - 6, y + 3, kw, 14, 4f, Theme.CARD, Theme.PANEL_BORDER);
        Ui.draw(g, key, hx - kw - 1, y + 6, Theme.TEXT, false);

        Draw.hairline(g, px + PAD, y + 22 + 7, pw - PAD * 2, Theme.withAlpha(Theme.PANEL_BORDER, 0.9f));
    }

    private void drawShard(GuiGraphics g, float cx, float top) {
        float t = 1.1f;
        int c2 = Theme.ACCENT_2, c1 = Theme.ACCENT;
        Draw.stroke(g, cx, top, cx + 6, top + 5, t, c2);
        Draw.stroke(g, cx + 6, top + 5, cx + 4, top + 14, t, c2);
        Draw.stroke(g, cx + 4, top + 14, cx - 4, top + 14, t, c2);
        Draw.stroke(g, cx - 4, top + 14, cx - 6, top + 5, t, c2);
        Draw.stroke(g, cx - 6, top + 5, cx, top, t, c2);
        Draw.stroke(g, cx, top, cx - 1, top + 8, 0.8f, c1);
        Draw.stroke(g, cx - 1, top + 8, cx + 1, top + 14, 0.8f, c1);
        Draw.stroke(g, cx - 6, top + 5, cx - 1, top + 8, 0.8f, c1);
        Draw.stroke(g, cx - 1, top + 8, cx + 6, top + 5, 0.8f, c1);
    }

    // ---------------- Uebersicht ----------------

    private int gridHeight() {
        int extra = Math.max(0, ObsidianClient.MODULES.size() - 6);
        return TILE_H * 2 + GAP + extra * (WIDE_H + GAP);
    }

    private void drawGrid(GuiGraphics g, int x, int y, int w, int mx, int my) {
        int tw = (w - GAP * 2) / 3;
        List<Module> modules = ObsidianClient.MODULES;
        for (int i = 0; i < modules.size() && i < 6; i++) {
            int tx = x + (i % 3) * (tw + GAP);
            int ty = y + (i / 3) * (TILE_H + GAP);
            drawTile(g, modules.get(i), tx, ty, tw, mx, my);
        }
        for (int i = 6; i < modules.size(); i++) {
            int ty = y + 2 * (TILE_H + GAP) + (i - 6) * (WIDE_H + GAP);
            drawWideTile(g, modules.get(i), x, ty, w, mx, my);
        }
    }

    /** Breite Leiste: Icon, Name + Beschreibung, Live-Status, Taste, Schalter. */
    private void drawWideTile(GuiGraphics g, Module m, int x, int y, int w, int mx, int my) {
        float hT = hoverAnim(m, inside(mx, my, x, y, w, WIDE_H));
        float onT = onAnim(m, m.isEnabled());
        float yy = y - hT * 1.5f;
        Draw.shadow(g, x, yy + 2, w, WIDE_H, R_CARD, 6f, Theme.ACCENT, 0.22f * onT + 0.08f * hT);
        int fill = Theme.lerp(Theme.CARD, Theme.CARD_HOVER, hT);
        int border = Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, onT * 0.85f);
        Draw.card(g, x, yy, w, WIDE_H, R_CARD, fill, border);
        if (onT > 0.01f) Draw.accentLine(g, x + R_CARD, yy, w - R_CARD * 2, Theme.withAlpha(Theme.ACCENT, onT), Theme.withAlpha(Theme.ACCENT_2, onT));

        int chip = Theme.lerp(Theme.CHIP, 0xFF2B1B22, onT);
        Draw.rrect(g, x + 10, yy + 12, 20, 20, R_SMALL, chip);
        drawIcon(g, m.icon, x + 11, yy + 13);

        float tx = x + w - 10 - TOGGLE_W, ty = yy + (WIDE_H - TOGGLE_H) / 2f;
        Draw.toggle(g, tx, ty, TOGGLE_W, TOGGLE_H, onT);
        addHit((int) tx - 3, (int) ty - 3, (int) TOGGLE_W + 6, (int) TOGGLE_H + 6, () -> toggleModule(m), () -> toggleModule(m));

        int keyW = 0;
        KeyMapping key = m.key();
        if (key != null && !key.isUnbound()) {
            String kt = Ui.cut(key.getTranslatedKeyMessage().getString(), 40);
            keyW = Math.max(14, Ui.width(kt) + 8);
            Draw.keycap(g, (int) tx - 10 - keyW, Math.round(yy) + (WIDE_H - 14) / 2, kt, m.isEnabled());
        }

        int iy = Math.round(yy);
        int textX = x + 38, textW = (int) tx - 16 - keyW - textX;
        Ui.draw(g, m.name, textX, iy + 10, Theme.TEXT, false);
        String desc = fit(m.description, textW - Ui.width(m.name) - 10);
        Ui.draw(g, desc, textX + Ui.width(m.name) + 8, iy + 10, Theme.MUTED, false);
        String status = m.isEnabled() ? safeStatus(m) : "aus";
        if (status == null) status = "aktiv";
        Draw.circle(g, textX + 3, iy + 28.5f, 3.5f, m.isEnabled() ? Theme.ACCENT : Theme.TRACK_OFF);
        Ui.draw(g, fit(status, textW - 10), textX + 10, iy + 25,
                m.isEnabled() ? Theme.lerp(Theme.MUTED, Theme.TEXT, 0.4f) : Theme.FAINT, false);

        addHit(x, y, w, WIDE_H, () -> openPage(m), () -> toggleModule(m));
    }

    private void drawTile(GuiGraphics g, Module m, int x, int y, int w, int mx, int my) {
        float hT = hoverAnim(m, inside(mx, my, x, y, w, TILE_H));
        float onT = onAnim(m, m.isEnabled());
        float lift = hT * 1.5f;
        float yy = y - lift;

        Draw.shadow(g, x, yy + 2, w, TILE_H, R_CARD, 6f, Theme.ACCENT, 0.22f * onT + 0.08f * hT);
        int fill = Theme.lerp(Theme.CARD, Theme.CARD_HOVER, hT);
        int border = Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, onT * 0.85f);
        Draw.card(g, x, yy, w, TILE_H, R_CARD, fill, border);
        if (onT > 0.01f) Draw.accentLine(g, x + R_CARD, yy, w - R_CARD * 2, Theme.withAlpha(Theme.ACCENT, onT), Theme.withAlpha(Theme.ACCENT_2, onT));

        // Icon-Chip
        int chip = Theme.lerp(Theme.CHIP, 0xFF2B1B22, onT);
        Draw.rrect(g, x + 8, yy + 8, 20, 20, R_SMALL, chip);
        drawIcon(g, m.icon, x + 9, yy + 9);

        // Schalter direkt auf der Kachel
        float tx = x + w - 8 - TOGGLE_W, ty = yy + 12.5f;
        Draw.toggle(g, tx, ty, TOGGLE_W, TOGGLE_H, onT);
        addHit((int) tx - 3, (int) ty - 3, (int) TOGGLE_W + 6, (int) TOGGLE_H + 6, () -> toggleModule(m), () -> toggleModule(m));

        int iy = Math.round(yy);
        Ui.draw(g, m.name, x + 9, iy + 35, Theme.TEXT, false);
        List<String> lines = wrap(m.description, w - 18, 2);
        for (int i = 0; i < lines.size(); i++) {
            Ui.draw(g, lines.get(i), x + 9, iy + 47 + i * 10, Theme.MUTED, false);
        }

        // Fusszeile: Live-Status + Taste
        Draw.hairline(g, x + 8, iy + TILE_H - 17, w - 16, Theme.withAlpha(Theme.PANEL_BORDER, 0.8f));
        String status = m.isEnabled() ? safeStatus(m) : "aus";
        if (status == null) status = "aktiv";
        int dot = m.isEnabled() ? Theme.lerp(Theme.ACCENT, Theme.GOOD, 0.0f) : Theme.TRACK_OFF;
        Draw.circle(g, x + 12, iy + TILE_H - 8.5f, 4f, dot);
        int keyW = 0;
        KeyMapping key = m.key();
        if (key != null && !key.isUnbound()) {
            String kt = Ui.cut(key.getTranslatedKeyMessage().getString(), 40);
            keyW = Math.max(14, Ui.width(kt) + 8);
            Draw.keycap(g, x + w - 8 - keyW, iy + TILE_H - 14, kt, m.isEnabled());
        }
        String st = fit(status, w - 30 - keyW);
        Ui.draw(g, st, x + 18, iy + TILE_H - 12, m.isEnabled() ? Theme.lerp(Theme.MUTED, Theme.TEXT, 0.4f) : Theme.FAINT, false);

        if (hT > 0.05f) {
            float ax = x + w - 11 + (1f - hT) * -3f;
            float ay = iy + 38;
            int ac = Theme.lerp(fill, Theme.ACCENT, hT);
            Draw.stroke(g, ax, ay, ax + 3, ay + 3, 1f, ac);
            Draw.stroke(g, ax + 3, ay + 3, ax, ay + 6, 1f, ac);
        }

        addHit(x, y, w, TILE_H, () -> openPage(m), () -> toggleModule(m));
    }

    /** Kuerzt einen Text auf die Breite und haengt "…" an, wenn etwas fehlt. */
    private String fit(String s, int width) {
        if (s == null) return "";
        if (Ui.width(s) <= width) return s;
        String dots = "…";
        String cut = Ui.cut(s, Math.max(0, width - Ui.width(dots)));
        return cut.stripTrailing() + dots;
    }

    /** Bricht an Leerzeichen um (hoechstens maxLines Zeilen, die letzte bei Bedarf mit "…"). */
    private List<String> wrap(String text, int width, int maxLines) {
        List<String> out = new ArrayList<>();
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        int i = 0;
        while (i < words.length && out.size() < maxLines) {
            String test = line.isEmpty() ? words[i] : line + " " + words[i];
            if (Ui.width(test) <= width || line.isEmpty()) {
                line.setLength(0);
                line.append(test);
                i++;
            } else {
                out.add(line.toString());
                line.setLength(0);
            }
        }
        if (out.size() < maxLines && !line.isEmpty()) {
            out.add(line.toString());
            line.setLength(0);
        }
        if (i < words.length || !line.isEmpty()) {
            // Rest passt nicht mehr: letzte Zeile mit "…" abschliessen
            int last = out.size() - 1;
            StringBuilder rest = new StringBuilder(out.get(last));
            for (int k = i; k < words.length; k++) rest.append(' ').append(words[k]);
            out.set(last, fit(rest.toString(), width));
        }
        for (int k = 0; k < out.size(); k++) out.set(k, fit(out.get(k), width));
        return out;
    }

    private static String safeStatus(Module m) {
        try {
            return m.status();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void toggleModule(Module m) {
        m.toggle();
    }

    private void drawIcon(GuiGraphics g, Module.Icon icon, float x, float y) {
        int c = Theme.ACCENT;
        float t = 1f;
        switch (icon) {
            case EYE -> {
                Draw.stroke(g, x + 2, y + 9, x + 9, y + 4.5f, t, c);
                Draw.stroke(g, x + 9, y + 4.5f, x + 16, y + 9, t, c);
                Draw.stroke(g, x + 2, y + 9, x + 9, y + 13.5f, t, c);
                Draw.stroke(g, x + 9, y + 13.5f, x + 16, y + 9, t, c);
                Draw.circle(g, x + 9, y + 9, 4.5f, c);
            }
            case ESP -> {
                Draw.outline(g, x + 5, y + 2.5f, 8, 13, 2f, c);
                Draw.circle(g, x + 9, y + 6.5f, 2.6f, c);
                Draw.stroke(g, x + 5, y + 15, x + 1.5f, y + 17, t, c);
            }
            case CHUNK -> {
                Draw.outline(g, x + 2, y + 2, 14, 14, 2.5f, c);
                Draw.stroke(g, x + 6.7f, y + 2.5f, x + 6.7f, y + 15.5f, 0.7f, c);
                Draw.stroke(g, x + 11.3f, y + 2.5f, x + 11.3f, y + 15.5f, 0.7f, c);
                Draw.stroke(g, x + 2.5f, y + 6.7f, x + 15.5f, y + 6.7f, 0.7f, c);
                Draw.stroke(g, x + 2.5f, y + 11.3f, x + 15.5f, y + 11.3f, 0.7f, c);
                Draw.rrect(g, x + 7.4f, y + 7.4f, 3.2f, 3.2f, 1f, Theme.CHUNK_CYAN);
            }
            case CAMERA -> {
                Draw.outline(g, x + 1.5f, y + 5, 10.5f, 8.5f, 2f, c);
                Draw.stroke(g, x + 12, y + 8.5f, x + 16.5f, y + 5.5f, t, c);
                Draw.stroke(g, x + 12, y + 10, x + 16.5f, y + 13, t, c);
                Draw.stroke(g, x + 16.5f, y + 5.5f, x + 16.5f, y + 13, t, c);
            }
            case BLOCK -> {
                Draw.stroke(g, x + 9, y + 2, x + 15.5f, y + 5.5f, t, c);
                Draw.stroke(g, x + 15.5f, y + 5.5f, x + 9, y + 9, t, c);
                Draw.stroke(g, x + 9, y + 9, x + 2.5f, y + 5.5f, t, c);
                Draw.stroke(g, x + 2.5f, y + 5.5f, x + 9, y + 2, t, c);
                Draw.stroke(g, x + 2.5f, y + 5.5f, x + 2.5f, y + 12.5f, t, c);
                Draw.stroke(g, x + 15.5f, y + 5.5f, x + 15.5f, y + 12.5f, t, c);
                Draw.stroke(g, x + 9, y + 9, x + 9, y + 16, t, c);
                Draw.stroke(g, x + 2.5f, y + 12.5f, x + 9, y + 16, t, c);
                Draw.stroke(g, x + 9, y + 16, x + 15.5f, y + 12.5f, t, c);
                Draw.circle(g, x + 9, y + 5.5f, 2.6f, Theme.SKY);
            }
            case RTP -> {
                // Pfeil im Kreis (neu teleportieren) mit Ziel-Punkt in der Mitte
                double r = 6.2;
                double px = 0, py = 0;
                for (int k = 0; k <= 10; k++) {
                    double a = Math.toRadians(-60 + k * 30);
                    double qx = x + 9 + Math.cos(a) * r, qy = y + 9 + Math.sin(a) * r;
                    if (k > 0) Draw.stroke(g, (float) px, (float) py, (float) qx, (float) qy, t, c);
                    px = qx;
                    py = qy;
                }
                float ex = (float) px, ey = (float) py;
                Draw.stroke(g, ex, ey, ex + 3.2f, ey - 0.6f, t, c);
                Draw.stroke(g, ex, ey, ex + 0.9f, ey + 3.1f, t, c);
                Draw.circle(g, x + 9, y + 9, 2f, Theme.LILAC);
            }
            case TAG -> {
                Draw.outline(g, x + 1.5f, y + 4.5f, 15, 9, 2.5f, c);
                Draw.stroke(g, x + 4.5f, y + 7.8f, x + 13.5f, y + 7.8f, t, c);
                Draw.stroke(g, x + 4.5f, y + 10.4f, x + 10.5f, y + 10.4f, t, Theme.withAlpha(c, 0.6f));
                Draw.circle(g, x + 9, y + 2.2f, 2.6f, Theme.LILAC);
            }
        }
    }

    // ---------------- Einstellungsseite: Layout ----------------

    private int colWidth(int inner) {
        return (inner - GAP) / 2;
    }

    private int detailHeight(int inner) {
        int h = DETAIL_TOP;
        for (Section s : detail.sections()) {
            if (s.wide()) h += sectionHeight(s, inner) + GAP;
        }
        int[] cols = new int[2];
        int colW = colWidth(inner);
        for (Section s : detail.sections()) {
            if (s.wide()) continue;
            int col = cols[0] <= cols[1] ? 0 : 1;
            cols[col] += sectionHeight(s, colW) + GAP;
        }
        return h + Math.max(cols[0], cols[1]);
    }

    private int rowHeight(Setting st, int w) {
        if (st.hidden) return 0;
        if (st instanceof NameListSetting nl) return nameListHeight(nl, w);
        if (st instanceof ModeSetting) return MODE_ROW_H;
        if (st instanceof PickerSetting) return PICK_H;
        if (st instanceof IntSetting) return SLIDER_ROW_H;
        return ROW_H;
    }

    private int sectionHeight(Section s, int w) {
        int h = 10 + 14;
        for (Setting st : s.settings()) h += rowHeight(st, w);
        if (s.note() != null) h += Ui.split(s.note(), w - 20).size() * 10 + 4;
        return h + 6;
    }

    // ---------------- Einstellungsseite: Zeichnen ----------------

    private void drawDetail(GuiGraphics g, int x, int y, int w, int mx, int my) {
        Module m = detail;
        float hb = hoverAnim(BACK, inside(mx, my, x, y, 22, 22));
        Draw.card(g, x, y, 22, 22, R_SMALL + 1, Theme.lerp(Theme.CARD, Theme.CARD_HOVER, hb),
                Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hb));
        float ox = -hb * 0.8f;
        Draw.stroke(g, x + 13 + ox, y + 6.5f, x + 8.5f + ox, y + 11, 1.1f, Theme.TEXT);
        Draw.stroke(g, x + 8.5f + ox, y + 11, x + 13 + ox, y + 15.5f, 1.1f, Theme.TEXT);
        addHit(x, y, 22, 22, () -> openPage(null));

        // Rechts: Schalter, Zuruecksetzen, Taste
        float bw = 26f, bh = 14f;
        float tx = x + w - bw, ty = y + 4;
        Draw.toggle(g, tx, ty, bw, bh, onAnim(m, m.isEnabled()));
        addHit((int) tx - 3, (int) ty - 3, (int) bw + 6, (int) bh + 6, () -> toggleModule(m));

        boolean armed = System.currentTimeMillis() < resetArmedUntil;
        String rl = armed ? "Wirklich?" : "Zurücksetzen";
        int rw = Ui.width(rl) + 14;
        int rx = (int) tx - 8 - rw;
        float hr = hoverAnim(RESET, inside(mx, my, rx, y + 4, rw, 14));
        int rc = armed ? Theme.BAD : Theme.MUTED;
        Draw.card(g, rx, y + 4, rw, 14, 7f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hr),
                Theme.lerp(Theme.PANEL_BORDER, rc, armed ? 0.8f : hr * 0.6f));
        Ui.draw(g, rl, rx + 7, y + 7, Theme.lerp(rc, Theme.TEXT, hr * 0.5f), false);
        addHit(rx, y + 4, rw, 14, () -> {
            if (System.currentTimeMillis() < resetArmedUntil) {
                m.resetSettings();
                resetArmedUntil = 0;
            } else {
                resetArmedUntil = System.currentTimeMillis() + 3000;
            }
        });

        int left = rx - 8;
        KeyMapping key = m.key();
        if (key != null) {
            String kt = key.isUnbound() ? "–" : Ui.cut(key.getTranslatedKeyMessage().getString(), 50);
            int kw = Math.max(14, Ui.width(kt) + 8);
            String label = "Taste";
            int kx = left - kw;
            Draw.keycap(g, kx, y + 5, kt, !key.isUnbound());
            Ui.draw(g, label, kx - 4 - Ui.width(label), y + 7, Theme.FAINT, false);
            left = kx - 8 - Ui.width(label);
        }

        int textW = Math.max(40, left - (x + 30) - 4);
        Ui.draw(g, fit(m.name, textW), x + 30, y + 3, Theme.TEXT, false);
        Ui.draw(g, fit(m.description, textW), x + 30, y + 13, Theme.MUTED, false);

        int cy = y + DETAIL_TOP;
        for (Section s : m.sections()) {
            if (!s.wide()) continue;
            int h = sectionHeight(s, w);
            drawSection(g, s, x, cy, w, h, mx, my);
            cy += h + GAP;
        }
        int colW = colWidth(w);
        int[] colY = { cy, cy };
        for (Section s : m.sections()) {
            if (s.wide()) continue;
            int col = colY[0] <= colY[1] ? 0 : 1;
            int sx = x + col * (colW + GAP);
            int h = sectionHeight(s, colW);
            drawSection(g, s, sx, colY[col], colW, h, mx, my);
            colY[col] += h + GAP;
        }
    }

    private void drawSection(GuiGraphics g, Section s, int x, int y, int w, int h, int mx, int my) {
        // Ausserhalb des sichtbaren Bereichs nichts zeichnen (spart viel bei langen Seiten)
        if (y > clipBottom || y + h < clipTop) return;
        Draw.card(g, x, y, w, h, R_CARD, Theme.CARD, Theme.PANEL_BORDER);
        Draw.circle(g, x + 11.5f, y + 13.5f, 4f, Theme.ACCENT);
        Ui.draw(g, s.title().toUpperCase(), x + 18, y + 10, Theme.ACCENT, false);
        if (s.wide() && !s.settings().isEmpty() && s.settings().get(0) instanceof HintSetting) {
            String head = "GEWICHTUNG";
            Ui.draw(g, head, x + w - 10 - stepperWidth() / 2 - Ui.width(head) / 2, y + 10, Theme.FAINT, false);
        }
        int ry = y + 24;
        for (Setting st : s.settings()) {
            if (st.hidden) continue;
            drawRow(g, st, x, ry, w, mx, my);
            ry += rowHeight(st, w);
        }
        if (s.note() != null) {
            ry += 4;
            for (FormattedCharSequence line : Ui.split(s.note(), w - 20)) {
                Ui.draw(g, line, x + 10, ry, Theme.FAINT, false);
                ry += 10;
            }
        }
    }

    private int stepperWidth() {
        return 12 + 4 + 40 + 4 + 12;
    }

    /** Minus/Wert/Plus als Pille; registriert die Klicks. */
    private void drawStepper(GuiGraphics g, int right, int ry, String val, Runnable dec, Runnable inc, int mx, int my) {
        int vw = Math.max(Ui.width(val), 40);
        int plusX = right - 12;
        int valX = plusX - 4 - vw;
        int minusX = valX - 4 - 12;
        Draw.card(g, minusX - 2, ry + 0.5f, right - minusX + 2, 14, 7f, Theme.CARD_DARK, Theme.PANEL_BORDER);
        drawStepButton(g, dec, minusX, ry + 1.5f, false, mx, my);
        drawStepButton(g, inc, plusX, ry + 1.5f, true, mx, my);
        Ui.draw(g, val, valX + (vw - Ui.width(val)) / 2, ry + 4, Theme.TEXT, false);
        addHit(minusX - 2, ry, 14, 15, dec);
        addHit(plusX, ry, 14, 15, inc);
    }

    private void drawStepButton(GuiGraphics g, Object owner, float x, float y, boolean plus, int mx, int my) {
        float hT = hoverAnim(owner, inside(mx, my, x, y, 12, 12));
        if (hT > 0.01f) Draw.circle(g, x + 6, y + 6, 11, Theme.mulAlpha(Theme.BORDER_HOVER, hT));
        int c = Theme.lerp(Theme.MUTED, Theme.TEXT, hT);
        Draw.stroke(g, x + 3.5f, y + 6, x + 8.5f, y + 6, 1f, c);
        if (plus) Draw.stroke(g, x + 6, y + 3.5f, x + 6, y + 8.5f, 1f, c);
    }

    private void rowHover(GuiGraphics g, Object key, int x, int ry, int w, int h, int mx, int my) {
        float hT = hoverAnim(key, inside(mx, my, x + 3, ry, w - 6, h));
        if (hT > 0.01f) Draw.rrect(g, x + 4, ry, w - 8, h, 4f, Theme.withAlpha(0xFFFFFFFF, 0.035f * hT));
    }

    private void drawRow(GuiGraphics g, Setting st, int x, int ry, int w, int mx, int my) {
        int right = x + w - 10;
        float toggleY = ry + (ROW_H - TOGGLE_H) / 2f;
        int labelW = w - 20 - (int) TOGGLE_W - 6;
        if (st instanceof BoolSetting b) {
            rowHover(g, b, x, ry, w, ROW_H, mx, my);
            Ui.draw(g, fit(b.name, labelW), x + 10, ry + 4, Theme.TEXT, false);
            Draw.toggle(g, right - TOGGLE_W, toggleY, TOGGLE_W, TOGGLE_H, onAnim(b, b.get()));
            addHit(x + 4, ry, w - 8, ROW_H, b::toggle);
        } else if (st instanceof ColorToggleSetting ct) {
            rowHover(g, ct, x, ry, w, ROW_H, mx, my);
            float onT = onAnim(ct, ct.enabled());
            Draw.circle(g, x + 13.5f, ry + ROW_H / 2f, 7f, Theme.lerp(Theme.withAlpha(ct.color, 0.3f), ct.color, onT));
            Ui.draw(g, fit(ct.name, labelW - 11), x + 21, ry + 4, Theme.lerp(Theme.FAINT, Theme.TEXT, onT), false);
            Draw.toggle(g, right - TOGGLE_W, toggleY, TOGGLE_W, TOGGLE_H, onT);
            addHit(x + 4, ry, w - 8, ROW_H, ct::toggle);
        } else if (st instanceof HintSetting hs) {
            float onT = onAnim(hs, hs.enabled());
            Draw.toggle(g, x + 10, toggleY, TOGGLE_W, TOGGLE_H, onT);
            addHit(x + 6, ry, (int) TOGGLE_W + 8, ROW_H, hs::toggle);
            Ui.draw(g, hs.name, x + 36, ry + 4, Theme.lerp(Theme.FAINT, Theme.TEXT, onT), false);
            int dx = x + 36 + Ui.width(hs.name) + 8;
            int maxDetail = right - stepperWidth() - 10 - dx;
            if (maxDetail > 30) {
                String d = fit(hs.detail, maxDetail);
                Ui.draw(g, d, dx, ry + 4, Theme.FAINT, false);
            }
            String val = hs.weight() == 1 ? "1 Punkt" : hs.weight() + " Punkte";
            drawStepper(g, right, ry, val, hs::decrease, hs::increase, mx, my);
        } else if (st instanceof IntSetting n) {
            drawSliderRow(g, n, x, ry, w, mx, my);
        } else if (st instanceof StringSetting ts) {
            drawTextRow(g, ts, x, ry, w, mx, my);
        } else if (st instanceof ModeSetting mode) {
            Ui.draw(g, mode.name, x + 10, ry + 4, Theme.TEXT, false);
            int sy = ry + ROW_H;
            int bx = x + 10;
            int bw = w - 20;
            float bh = 14f;
            Draw.card(g, bx, sy, bw, bh, bh / 2f, Theme.CARD_DARK, Theme.PANEL_BORDER);
            int count = mode.options.size();
            float segW = (bw - 4f) / count;
            float pos = smooth(mode, K_SLIDE, mode.index(), 30f);
            Draw.card(g, bx + 2 + pos * segW, sy + 2, segW, bh - 4, (bh - 4) / 2f, Theme.SEGMENT, Theme.BORDER_HOVER);
            for (int i = 0; i < count; i++) {
                float sx = bx + 2 + i * segW;
                float near = Math.max(0f, 1f - Math.abs(pos - i));
                String opt = fit(mode.options.get(i), (int) segW - 4);
                boolean hov = inside(mx, my, sx, sy, segW, bh);
                int col = Theme.lerp(hov ? Theme.lerp(Theme.MUTED, Theme.TEXT, 0.5f) : Theme.MUTED, Theme.TEXT, near);
                Ui.draw(g, opt, (int) (sx + (segW - Ui.width(opt)) / 2f), sy + 3, col, false);
                final int idx = i;
                addHit((int) sx, sy, (int) segW, (int) bh, () -> mode.select(idx));
            }
        } else if (st instanceof InfoSetting info) {
            String value = info.value();
            int vw = Ui.width(value);
            int vx = right - vw;
            Ui.draw(g, fit(info.name, Math.max(20, vx - x - 30)), x + 10, ry + 4, Theme.TEXT, false);
            if (info.swatch != 0) {
                Draw.circle(g, vx - 7.5f, ry + ROW_H / 2f, 7f, info.swatch);
                Ui.draw(g, value, vx, ry + 4, Theme.MUTED, false);
            } else {
                Draw.pill(g, vx - 12, ry + 2, vw + 12, 12, Theme.CHIP);
                Ui.draw(g, value, vx - 6, ry + 4, Theme.MUTED, false);
            }
        } else if (st instanceof PickerSetting pk) {
            drawPicker(g, pk, x, ry, w, mx, my);
        } else if (st instanceof NameListSetting nl) {
            drawNameList(g, nl, x, ry, w, mx, my);
        } else if (st instanceof ActionSetting a) {
            int bw = Ui.width(a.button) + 14;
            int bx = right - bw;
            Ui.draw(g, fit(a.name, Math.max(20, bx - x - 16)), x + 10, ry + 4, Theme.TEXT, false);
            float hT = hoverAnim(a, inside(mx, my, bx, ry + 1, bw, 14));
            Draw.card(g, bx, ry + 1, bw, 14, 7f, Theme.lerp(Theme.CARD_DARK, 0xFF2A1A14, hT),
                    Theme.lerp(Theme.withAlpha(Theme.ACCENT, 0.7f), Theme.ACCENT, hT));
            Ui.draw(g, a.button, bx + 7, ry + 4, Theme.lerp(Theme.ACCENT, Theme.ACCENT_LIGHT, hT), false);
            addHit(bx, ry + 1, bw, 14, a.action);
        }
    }

    /** Kleiner Knopf als Pille; aktiv = orange umrandet. */
    private int drawChipButton(GuiGraphics g, Object key, String label, int rightX, int y, boolean active, int mx, int my,
                               Runnable action) {
        int bw = Ui.width(label) + 12;
        int bx = rightX - bw;
        float hT = hoverAnim(key, inside(mx, my, bx, y, bw, 13));
        int border = active ? Theme.ACCENT : Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT);
        Draw.card(g, bx, y, bw, 13, 6.5f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT), border);
        Ui.draw(g, label, bx + 6, y + 3, active ? Theme.ACCENT_LIGHT : Theme.lerp(Theme.MUTED, Theme.TEXT, hT), false);
        addHit(bx, y, bw, 13, action);
        return bx;
    }

    /**
     * Auswahlliste: oben Name, Anzahl, "Nur Auswahl" und "Alle aus"; darunter das Suchfeld;
     * dann die Liste mit Schaltern (Mausrad scrollt die Liste).
     */
    private void drawPicker(GuiGraphics g, PickerSetting pk, int x, int ry, int w, int mx, int my) {
        int right = x + w - 10;
        int n = pk.selected().size();
        // 1. Kopfzeile
        int bx = drawChipButton(g, new Key(pk, 10), "Alle aus", right, ry + 1, false, mx, my, pk::clear);
        bx = drawChipButton(g, new Key(pk, 11), "Nur Auswahl", bx - 5, ry + 1, pk.onlySelected, mx, my, () -> {
            pk.onlySelected = !pk.onlySelected;
            pk.scroll = 0;
        });
        String cnt = n + " an";
        int cw = Ui.width(cnt) + 12;
        Draw.pill(g, bx - 5 - cw, ry + 1, cw, 13, Theme.CHIP);
        Ui.draw(g, cnt, bx - 5 - cw + 6, ry + 4, n > 0 ? Theme.ACCENT_LIGHT : Theme.MUTED, false);
        Ui.draw(g, fit(pk.name, Math.max(20, bx - 10 - cw - x - 10)), x + 10, ry + 4, Theme.TEXT, false);

        // 2. Suchfeld ueber die volle Breite
        StringSetting ts = pk.search;
        int fy = ry + ROW_H + 1, fx = x + 10, fw = w - 20;
        boolean active = editing == ts;
        float hT = hoverAnim(ts, inside(mx, my, fx, fy, fw, 14));
        float aT = approach(ts, K_ON, active ? 1f : 0f, 12f);
        Draw.card(g, fx, fy, fw, 14, 4f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT * 0.6f),
                Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, aT));
        // Lupe
        Draw.circle(g, fx + 8, fy + 6.5f, 6f, Theme.FAINT);
        Draw.circle(g, fx + 8, fy + 6.5f, 3.6f, Theme.CARD_DARK);
        Draw.stroke(g, fx + 10, fy + 8.5f, fx + 12.5f, fy + 11f, 1f, Theme.FAINT);
        String v = ts.get();
        boolean empty = v.isEmpty();
        String shown = empty && !active ? ts.placeholder : v;
        int maxW = fw - 28;
        while (Ui.width(shown) > maxW && shown.length() > 1) shown = shown.substring(1);
        Ui.draw(g, shown, fx + 18, fy + 3, empty && !active ? Theme.FAINT : Theme.TEXT, false);
        if (active && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = fx + 18 + Ui.width(empty ? "" : shown) + 1;
            g.fill(cx, fy + 2, cx + 1, fy + 12, Theme.ACCENT);
        }
        if (!empty) {
            int xx = fx + fw - 11;
            Draw.stroke(g, xx - 2.5f, fy + 4.5f, xx + 2.5f, fy + 9.5f, 1f, Theme.MUTED);
            Draw.stroke(g, xx - 2.5f, fy + 9.5f, xx + 2.5f, fy + 4.5f, 1f, Theme.MUTED);
            addHit(xx - 6, fy, 12, 14, () -> {
                ts.set("");
                pk.scroll = 0;
            });
        }
        addHit(fx, fy, fw - (empty ? 0 : 14), 14, () -> editing = editingBeforeClick == ts ? null : ts);

        // 3. Liste
        List<PickerSetting.Option> list = pk.filtered();
        pk.setScroll(pk.scroll, PICK_ROWS);
        int ly = ry + ROW_H + 18, lh = PICK_ROWS * ROW_H + 4;
        Draw.card(g, fx, ly, fw, lh, 5f, Theme.CARD_DARK, Theme.PANEL_BORDER);
        pickAreas.add(new PickArea(fx, ly, fw, lh, pk));
        if (list.isEmpty()) {
            String msg = pk.options().isEmpty() ? "Liste lädt, sobald du in einer Welt bist …"
                    : pk.onlySelected ? "Noch nichts ausgewählt." : "Nichts gefunden.";
            Ui.draw(g, msg, fx + (fw - Ui.width(msg)) / 2, ly + lh / 2 - 4, Theme.FAINT, false);
            return;
        }
        int rowW = fw - 8;
        for (int i = 0; i < PICK_ROWS && pk.scroll + i < list.size(); i++) {
            PickerSetting.Option o = list.get(pk.scroll + i);
            int rowY = ly + 2 + i * ROW_H;
            boolean on = pk.isSelected(o.id());
            Object key = new Key(pk, 1000 + pk.scroll + i);
            float rh = hoverAnim(key, inside(mx, my, fx + 2, rowY, rowW, ROW_H));
            if (rh > 0.01f) Draw.rrect(g, fx + 2, rowY, rowW, ROW_H, 4f, Theme.withAlpha(0xFFFFFFFF, 0.05f * rh));
            int col = PickerSetting.colorFor(o.id());
            Draw.circle(g, fx + 9.5f, rowY + ROW_H / 2f, 6f, on ? col : Theme.withAlpha(col, 0.25f));
            String path = o.id().startsWith("minecraft:") ? o.id().substring(10) : o.id();
            int toggleX = fx + rowW - (int) TOGGLE_W - 2;
            int nameMax = toggleX - (fx + 17) - 6;
            String nm = fit(o.name(), nameMax);
            Ui.draw(g, nm, fx + 17, rowY + 4, on ? Theme.TEXT : Theme.lerp(Theme.MUTED, Theme.TEXT, rh * 0.5f), false);
            int idX = fx + 17 + Ui.width(nm) + 6;
            int idMax = toggleX - 6 - idX;
            if (idMax > 30 && !path.equalsIgnoreCase(o.name().replace(' ', '_'))) {
                Ui.draw(g, fit(path, idMax), idX, rowY + 4, Theme.withAlpha(Theme.FAINT, 0.8f), false);
            }
            Draw.toggle(g, toggleX, rowY + (ROW_H - TOGGLE_H) / 2f, TOGGLE_W, TOGGLE_H,
                    onAnim(new Key(pk, o.id().hashCode()), on));
            addHit(fx + 2, rowY, rowW, ROW_H, () -> pk.toggle(o.id()));
        }
        // Scrollbalken der Liste
        if (list.size() > PICK_ROWS) {
            int trackH = lh - 6;
            int barH = Math.max(12, trackH * PICK_ROWS / list.size());
            int maxS = list.size() - PICK_ROWS;
            int barY = ly + 3 + (int) ((trackH - barH) * (pk.scroll / (float) maxS));
            Draw.pill(g, fx + fw - 4.5f, barY, 2.5f, barH, Theme.withAlpha(Theme.ACCENT, 0.55f));
            String pos = (pk.scroll + 1) + "–" + Math.min(list.size(), pk.scroll + PICK_ROWS) + " von " + list.size();
            Ui.draw(g, pos, fx + fw - 8 - Ui.width(pos), ly + lh + 1, Theme.FAINT, false);
        }
    }

    // ---------------- Namensliste (ignorierte Spieler) ----------------

    private static final int CHIP_H = 13, CHIP_GAP = 4, CHIP_PITCH = 16;
    private static final int NL_INPUT_H = 18, NL_EMPTY_H = 14, NL_LABEL_H = 15;
    /** Hoechstens so viele Zeilen Online-Spieler, der Rest wird nur gezaehlt. */
    private static final int ONLINE_MAX_LINES = 3;
    private static final String ADD_LABEL = "Hinzufügen";

    private static int nameChipWidth(String n, int maxW) {
        return Math.min(maxW, Ui.width(n) + 30);
    }

    private static int onlineChipWidth(String n, int maxW) {
        return Math.min(maxW, Ui.width(n) + 21);
    }

    /**
     * Legt Chips zeilenweise an. Ergebnis je Chip: {x relativ zum Anfang, Zeile}; Zeile = -1, wenn er
     * nach maxLines Zeilen nicht mehr passt.
     */
    private static int[][] layoutChips(int[] widths, int maxW, int maxLines) {
        int[][] out = new int[widths.length][2];
        int line = 0, lx = 0;
        for (int i = 0; i < widths.length; i++) {
            if (lx > 0 && lx + widths[i] > maxW) {
                line++;
                lx = 0;
            }
            if (line >= maxLines) {
                out[i][1] = -1;
                continue;
            }
            out[i][0] = lx;
            out[i][1] = line;
            lx += widths[i] + CHIP_GAP;
        }
        return out;
    }

    private static int linesUsed(int[][] layout) {
        int max = -1;
        for (int[] c : layout) max = Math.max(max, c[1]);
        return max + 1;
    }

    private static int hiddenChips(int[][] layout) {
        int n = 0;
        for (int[] c : layout) if (c[1] < 0) n++;
        return n;
    }

    private int[][] nameLayout(NameListSetting nl, int inner) {
        List<String> names = nl.names();
        int[] w = new int[names.size()];
        for (int i = 0; i < w.length; i++) w[i] = nameChipWidth(names.get(i), inner);
        return layoutChips(w, inner, Integer.MAX_VALUE);
    }

    private int[][] onlineLayout(List<String> online, int inner) {
        int[] w = new int[online.size()];
        for (int i = 0; i < w.length; i++) w[i] = onlineChipWidth(online.get(i), inner);
        return layoutChips(w, inner, ONLINE_MAX_LINES);
    }

    /** Muss genau zu drawNameList passen. */
    private int nameListHeight(NameListSetting nl, int w) {
        int inner = w - 20;
        int h = ROW_H + NL_INPUT_H;
        int nameLines = nl.isEmpty() ? 0 : linesUsed(nameLayout(nl, inner));
        h += nameLines == 0 ? NL_EMPTY_H : nameLines * CHIP_PITCH;
        h += 4 + NL_LABEL_H;
        List<String> online = PlayerMemory.onlineNames();
        if (online.isEmpty()) {
            h += NL_EMPTY_H;
        } else {
            int[][] lay = onlineLayout(online, inner);
            h += linesUsed(lay) * CHIP_PITCH;
            if (hiddenChips(lay) > 0) h += 12;
        }
        return h + 2;
    }

    /**
     * Kopfzeile (Anzahl, "Alle entfernen"), Textfeld + "Hinzufügen", die Namen als Chips
     * (Klick = entfernen) und die Spieler, die gerade online sind (Klick = an/aus).
     */
    private void drawNameList(GuiGraphics g, NameListSetting nl, int x, int ry, int w, int mx, int my) {
        int right = x + w - 10;
        int inner = w - 20;
        int lx = x + 10;

        // 1. Kopfzeile
        int n = nl.size();
        int left = right;
        if (n > 0) {
            boolean armed = clearArmedFor == nl && System.currentTimeMillis() < clearArmedUntil;
            left = drawChipButton(g, new Key(nl, 10), armed ? "Wirklich?" : "Alle entfernen", right, ry + 1, armed,
                    mx, my, () -> {
                        if (clearArmedFor == nl && System.currentTimeMillis() < clearArmedUntil) {
                            nl.clear();
                            clearArmedFor = null;
                        } else {
                            clearArmedFor = nl;
                            clearArmedUntil = System.currentTimeMillis() + 3000;
                        }
                    }) - 5;
        }
        String cnt = n == 0 ? "leer" : n == 1 ? "1 Name" : n + " Namen";
        int cw = Ui.width(cnt) + 12;
        Draw.pill(g, left - cw, ry + 1, cw, 13, Theme.CHIP);
        Ui.draw(g, cnt, left - cw + 6, ry + 4, n > 0 ? Theme.ACCENT_LIGHT : Theme.MUTED, false);
        Ui.draw(g, fit(nl.name, Math.max(20, left - cw - 6 - lx)), lx, ry + 4, Theme.TEXT, false);

        // 2. Textfeld + Hinzufuegen
        StringSetting ts = nl.input;
        int fy = ry + ROW_H + 1;
        int addW = Ui.width(ADD_LABEL) + 22;
        int fw = inner - addW - 5;
        boolean active = editing == ts;
        float hT = hoverAnim(ts, inside(mx, my, lx, fy, fw, 14));
        float aT = approach(ts, K_ON, active ? 1f : 0f, 12f);
        Draw.card(g, lx, fy, fw, 14, 4f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT * 0.6f),
                Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, aT));
        String v = ts.get();
        boolean empty = v.isEmpty();
        String shown = empty && !active ? ts.placeholder : v;
        int maxW = fw - 10;
        if (empty && !active) shown = fit(shown, maxW);
        else while (Ui.width(shown) > maxW && shown.length() > 1) shown = shown.substring(1);
        Ui.draw(g, shown, lx + 5, fy + 3, empty && !active ? Theme.FAINT : Theme.TEXT, false);
        if (active && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = lx + 5 + Ui.width(empty ? "" : shown) + 1;
            g.fill(cx, fy + 2, cx + 1, fy + 12, Theme.ACCENT);
        }
        addHit(lx, fy, fw, 14, () -> editing = editingBeforeClick == ts ? null : ts);

        int bx = lx + fw + 5;
        float hb = hoverAnim(new Key(nl, 11), inside(mx, my, bx, fy, addW, 14));
        Draw.card(g, bx, fy, addW, 14, 7f, Theme.lerp(Theme.CARD_DARK, 0xFF2A1A14, hb),
                Theme.lerp(Theme.withAlpha(Theme.ACCENT, 0.7f), Theme.ACCENT, hb));
        int bc = Theme.lerp(Theme.ACCENT, Theme.ACCENT_LIGHT, hb);
        Draw.stroke(g, bx + 6.5f, fy + 7f, bx + 11.5f, fy + 7f, 1.1f, bc);
        Draw.stroke(g, bx + 9f, fy + 4.5f, bx + 9f, fy + 9.5f, 1.1f, bc);
        Ui.draw(g, ADD_LABEL, bx + 15, fy + 3, bc, false);
        addHit(bx, fy, addW, 14, () -> {
            nl.addFromInput();
            editing = ts; // gleich den naechsten Namen tippen
        });

        // 3. Namen auf der Liste
        int cy = ry + ROW_H + NL_INPUT_H;
        List<String> names = nl.names();
        if (names.isEmpty()) {
            Ui.draw(g, fit("Noch niemand – Namen eintippen oder unten antippen.", inner), lx, cy + 3, Theme.FAINT, false);
            cy += NL_EMPTY_H;
        } else {
            int[][] lay = nameLayout(nl, inner);
            for (int i = 0; i < names.size(); i++) {
                String name = names.get(i);
                drawNameChip(g, nl, name, lx + lay[i][0], cy + lay[i][1] * CHIP_PITCH + 1, nameChipWidth(name, inner), mx, my);
            }
            cy += linesUsed(lay) * CHIP_PITCH;
        }

        // 4. Gerade online
        cy += 4;
        List<String> online = PlayerMemory.onlineNames();
        Draw.hairline(g, lx, cy, inner, Theme.withAlpha(Theme.PANEL_BORDER, 0.8f));
        String head = online.isEmpty() ? "GERADE ONLINE" : "GERADE ONLINE · " + online.size();
        Ui.draw(g, head, lx, cy + 4, Theme.FAINT, false);
        String tip = "antippen = auf die Liste";
        if (Ui.width(head) + 10 + Ui.width(tip) <= inner) {
            Ui.draw(g, tip, right - Ui.width(tip), cy + 4, Theme.withAlpha(Theme.FAINT, 0.75f), false);
        }
        cy += NL_LABEL_H;
        if (online.isEmpty()) {
            boolean inWorld = Minecraft.getInstance().getConnection() != null;
            Ui.draw(g, fit(inWorld ? "Sonst ist gerade niemand online." : "Erscheint, sobald du auf einem Server bist.", inner),
                    lx, cy + 3, Theme.FAINT, false);
            return;
        }
        int[][] lay = onlineLayout(online, inner);
        for (int i = 0; i < online.size(); i++) {
            if (lay[i][1] < 0) continue;
            String name = online.get(i);
            drawOnlineChip(g, nl, name, lx + lay[i][0], cy + lay[i][1] * CHIP_PITCH + 1, onlineChipWidth(name, inner), mx, my);
        }
        int hidden = hiddenChips(lay);
        if (hidden > 0) {
            int ty = cy + linesUsed(lay) * CHIP_PITCH + 1;
            Ui.draw(g, fit("+" + hidden + " weitere – Namen oben eintippen", inner), lx, ty, Theme.FAINT, false);
        }
    }

    /** Name auf der Liste: farbiger Punkt, Name, Kreuz. Klick = entfernen. */
    private void drawNameChip(GuiGraphics g, NameListSetting nl, String name, int bx, int by, int cw, int mx, int my) {
        String low = name.toLowerCase(Locale.ROOT);
        float hT = hoverAnim(new Key(nl, 2000 + low.hashCode()), inside(mx, my, bx, by, cw, CHIP_H));
        Draw.card(g, bx, by, cw, CHIP_H, CHIP_H / 2f, Theme.lerp(Theme.CHIP, Theme.CARD_HOVER, hT),
                Theme.lerp(Theme.withAlpha(Theme.ACCENT, 0.5f), Theme.BAD, hT * 0.8f));
        Draw.circle(g, bx + 8.5f, by + CHIP_H / 2f, 6f, Theme.fromName(low));
        Ui.draw(g, fit(name, cw - 30), bx + 15, by + 3, Theme.TEXT, false);
        float cx = bx + cw - 8.5f, cy = by + CHIP_H / 2f;
        int xc = Theme.lerp(Theme.MUTED, Theme.BAD, hT);
        Draw.stroke(g, cx - 2.2f, cy - 2.2f, cx + 2.2f, cy + 2.2f, 1f, xc);
        Draw.stroke(g, cx - 2.2f, cy + 2.2f, cx + 2.2f, cy - 2.2f, 1f, xc);
        addHit(bx, by, cw, CHIP_H, () -> nl.remove(name));
    }

    /** Spieler aus der Tabliste. Orange = steht auf der Liste. Klick = drauf / runter. */
    private void drawOnlineChip(GuiGraphics g, NameListSetting nl, String name, int bx, int by, int cw, int mx, int my) {
        String low = name.toLowerCase(Locale.ROOT);
        boolean listed = nl.contains(name);
        float hT = hoverAnim(new Key(nl, 3000 + low.hashCode()), inside(mx, my, bx, by, cw, CHIP_H));
        float onT = onAnim(new Key(nl, 4000 + low.hashCode()), listed);
        Draw.card(g, bx, by, cw, CHIP_H, CHIP_H / 2f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT),
                Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, onT));
        Draw.circle(g, bx + 8f, by + CHIP_H / 2f, 5f, Theme.lerp(Theme.TRACK_OFF, Theme.ACCENT, onT));
        int tc = Theme.lerp(Theme.lerp(Theme.MUTED, Theme.TEXT, hT * 0.6f), Theme.ACCENT_LIGHT, onT);
        Ui.draw(g, fit(name, cw - 21), bx + 14, by + 3, tc, false);
        addHit(bx, by, cw, CHIP_H, () -> nl.toggle(name));
    }

    /** Gehoert das Textfeld zu einer Namensliste auf der offenen Seite? */
    private NameListSetting nameListFor(StringSetting ts) {
        if (detail == null || ts == null) return null;
        for (Section s : detail.sections()) {
            for (Setting st : s.settings()) {
                if (st instanceof NameListSetting nl && nl.input == ts) return nl;
            }
        }
        return null;
    }

    /** Zeile mit Name links und Textfeld rechts. Klick = tippen, Enter/Esc = fertig. */
    private void drawTextRow(GuiGraphics g, StringSetting ts, int x, int ry, int w, int mx, int my) {
        int right = x + w - 10;
        int fw = Math.max(70, Math.min(110, w / 2 - 6));
        int fx = right - fw;
        Ui.draw(g, fit(ts.name, fx - x - 16), x + 10, ry + 4, Theme.TEXT, false);
        boolean active = editing == ts;
        float hT = hoverAnim(ts, inside(mx, my, fx, ry + 1, fw, 14));
        float aT = approach(ts, K_ON, active ? 1f : 0f, 12f);
        Draw.card(g, fx, ry + 1, fw, 14, 4f, Theme.lerp(Theme.CARD_DARK, Theme.CARD_HOVER, hT * 0.6f),
                Theme.lerp(Theme.lerp(Theme.PANEL_BORDER, Theme.BORDER_HOVER, hT), Theme.ACCENT, aT));
        String v = ts.get();
        boolean empty = v.isEmpty();
        String shown = empty && !active ? ts.placeholder : v;
        // Bei langem Text das Ende zeigen (dort wird getippt)
        int maxW = fw - 10;
        while (Ui.width(shown) > maxW && shown.length() > 1) shown = shown.substring(1);
        Ui.draw(g, shown, fx + 5, ry + 4, empty && !active ? Theme.FAINT : Theme.TEXT, false);
        if (active && (System.currentTimeMillis() / 500) % 2 == 0) {
            int cx = fx + 5 + Ui.width(empty ? "" : shown) + 1;
            g.fill(cx, ry + 3, cx + 1, ry + 13, Theme.ACCENT);
        }
        addHit(fx, ry + 1, fw, 14, () -> editing = editingBeforeClick == ts ? null : ts);
    }

    /** Zeile mit Name + Wert oben und Schieberegler darunter. */
    private void drawSliderRow(GuiGraphics g, IntSetting n, int x, int ry, int w, int mx, int my) {
        rowHover(g, n, x, ry, w, SLIDER_ROW_H, mx, my);
        String val = n.display();
        int vw = Ui.width(val);
        int right = x + w - 10;
        Ui.draw(g, fit(n.name, w - 32 - vw), x + 10, ry + 3, Theme.TEXT, false);
        // Wert als kleine Pille
        Draw.pill(g, right - vw - 8, ry + 1, vw + 8, 12, Theme.CHIP);
        Ui.draw(g, val, right - vw - 4, ry + 3, dragging == n ? Theme.ACCENT_LIGHT : Theme.MUTED, false);

        float sx = x + 14, sw = w - 28;
        float sy = ry + 19;
        boolean hov = inside(mx, my, x + 4, ry + 12, w - 8, SLIDER_ROW_H - 12);
        float hT = approach(n, K_HOVER, hov ? 1f : 0f, 14f);
        float dT = approach(n, K_DRAG, dragging == n ? 1f : 0f, 14f);
        float pos = smooth(n, K_SLIDE, n.fraction(), dragging == n ? 60f : 22f);
        Draw.slider(g, sx, sy, sw, pos, hT, dT);
        addSlider(x + 4, ry + 11, w - 8, SLIDER_ROW_H - 11, n, sx, sw);
    }

    // ---------------- Maus ----------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int button = event.button();
        StringSetting wasEditing = editing;
        editing = null;
        if (button == 0 || button == 1) {
            for (Hit h : new ArrayList<>(hits)) {
                if (h.clipped && (event.y() < clipTop || event.y() > clipBottom)) continue;
                if (!h.contains(event.x(), event.y())) continue;
                if (h.slider != null) {
                    if (button != 0) continue;
                    dragging = h.slider;
                    dragX = h.sx;
                    dragW = Math.max(1f, h.sw);
                    dragging.setFraction((float) ((event.x() - dragX) / dragW));
                    return true;
                }
                Runnable r = button == 0 ? h.action : h.rightAction;
                if (r == null) continue;
                editingBeforeClick = wasEditing;
                r.run();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX0, double dragY0) {
        if (dragging != null) {
            dragging.setFraction((float) ((event.x() - dragX) / dragW));
            return true;
        }
        return super.mouseDragged(event, dragX0, dragY0);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging != null) {
            dragging = null;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (editing != null) {
            int key = event.key();
            if (key == 259) { // Rueckschritt
                editing.backspace();
                resetPickScroll(editing);
                return true;
            }
            if (key == 257 || key == 335) { // Enter, Ziffernblock-Enter
                // Namensliste: Enter fuegt den Namen hinzu und bleibt im Feld (fuer den naechsten)
                NameListSetting nl = nameListFor(editing);
                if (nl != null && !nl.input.get().trim().isEmpty()) {
                    nl.addFromInput();
                    return true;
                }
                editing = null;
                return true;
            }
            if (key == 256) { // Esc
                editing = null;
                return true;
            }
            return true; // waehrend des Tippens keine anderen Tasten (z. B. kein Schliessen mit "E")
        }
        return super.keyPressed(event);
    }

    /** Nach dem Tippen in ein Suchfeld die Liste wieder oben anfangen. */
    private void resetPickScroll(StringSetting ts) {
        if (detail == null) return;
        for (Section s : detail.sections()) {
            for (Setting st : s.settings()) {
                if (st instanceof PickerSetting pk && pk.search == ts) pk.scroll = 0;
            }
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (editing != null) {
            editing.type(event.codepoint());
            resetPickScroll(editing);
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        for (PickArea a : pickAreas) {
            if (mouseX >= a.x() && mouseX < a.x() + a.w() && mouseY >= a.y() && mouseY < a.y() + a.h()
                    && mouseY >= clipTop && mouseY <= clipBottom) {
                int steps = (int) Math.signum(scrollY) * (Math.abs(scrollY) >= 1 ? (int) Math.round(Math.abs(scrollY)) : 1);
                a.p().setScroll(a.p().scroll - steps * 3, PICK_ROWS);
                return true;
            }
        }
        if (maxScroll > 0) {
            scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget - scrollY * 24));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
