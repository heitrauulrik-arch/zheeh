package dev.obsidian.client.module;

import dev.obsidian.client.ObsidianClient;
import dev.obsidian.client.mixin.AbstractContainerScreenAccessor;
import dev.obsidian.client.render.Draw;
import dev.obsidian.client.render.Notifications;
import dev.obsidian.client.render.Ui;
import dev.obsidian.client.render.Theme;
import dev.obsidian.client.setting.ActionSetting;
import dev.obsidian.client.setting.BoolSetting;
import dev.obsidian.client.setting.InfoSetting;
import dev.obsidian.client.setting.IntSetting;
import dev.obsidian.client.setting.ModeSetting;
import dev.obsidian.client.setting.NameListSetting;
import dev.obsidian.client.setting.Section;
import dev.obsidian.client.setting.StringSetting;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * autortp – die Auto-RTP-Mod als Modul.
 *
 * Erst wenn der Schalter "Hugo" umgelegt ist, laeuft es: /rtp schicken, auf das Menue warten,
 * die Maus in die Mitte von Overworld fahren und echt klicken (druecken + loslassen), Menue schliessen,
 * nach dem Intervall wieder von vorn. Bei einer Base (Activity Inspector) oder einem Spieler in der
 * Naehe stoppt Hugo sofort und ein Alarm geht los (J quittiert). Laeuft auch ausgetabbt weiter.
 */
public class AutoRtp extends Module {
    private enum State { IDLE, WAITING_FOR_MENU, MOVING, RELEASE, CLICKED }

    private static final int MOVE_TICKS = 3;
    private static final int MENU_TIMEOUT = 100;
    private static final int CLOSE_AFTER = 20;
    /** Meldungen anderer Mods, die als Base/Spieler-Fund zaehlen (wie in der Mod-Config). */
    private static final List<String> ALARM_REQUIRED = List.of("activity inspector");
    private static final List<String> ALARM_TRIGGERS = List.of("base detected", "base erkannt", "base gefunden",
            "base found", "spieler erkannt", "spieler gefunden", "player detected", "player found", "erkannt", "detected");
    private static final String TITLE_BASE = "BASE ERKANNT", TITLE_PLAYER = "SPIELER ERKANNT";

    // ---------------- Hugo ----------------
    private final BoolSetting hugo = new BoolSetting("Hugo", false);

    // ---------------- RTP ----------------
    private final IntSetting interval = new IntSetting("Intervall", 10, 1, 120, 1, "Sekunde", "Sekunden");
    private final StringSetting command = new StringSetting("Befehl", "rtp", 32, "rtp").allowSpaces();
    private final StringSetting targetName = new StringSetting("Ziel im Menü", "overworld", 24, "overworld").allowSpaces();
    private final IntSetting clickDelay = new IntSetting("Klick-Verzögerung", 10, 0, 40, 1, "Tick", "Ticks");
    private final ModeSetting clickType = new ModeSetting("Klickart", 0, "Rechtsklick", "Linksklick");
    private final BoolSetting moveCursor = new BoolSetting("Maus sichtbar bewegen", true);
    /** Mit L gelernter Klickpunkt relativ zum Menue, "x,y" oder leer = automatisch. */
    private final StringSetting learned = new StringSetting("Klickpunkt-Daten", "", 32, "");

    // ---------------- Stopp & Alarm ----------------
    private final BoolSetting alarmOnBase = new BoolSetting("Bei Base: Stopp + Alarm", true);
    private final BoolSetting stopOnPlayer = new BoolSetting("Bei Spieler stoppen", true);
    private final BoolSetting alarmOnPlayer = new BoolSetting("Bei Spieler: Alarm", true);
    private final IntSetting alarmSeconds = new IntSetting("Alarm-Dauer", 30, 0, 600, 5, "Sekunde", "Sekunden");
    private final IntSetting alarmMuteSeconds = new IntSetting("Danach stumm", 60, 0, 3600, 10, "Sekunde", "Sekunden");

    // ---------------- Ignorierte Spieler ----------------
    /** Diese Spieler loesen weder Stopp noch Alarm aus (z. B. ein Teammitglied). */
    private final NameListSetting ignored = new NameListSetting("Liste");

    // ---------------- Hintergrund ----------------
    private final BoolSetting background = new BoolSetting("Ausgetabbt weiterlaufen", true);

    // Makro-Zustand
    private boolean applied = false;
    private State state = State.IDLE;
    private int ticksSinceRtp = 0, stateTicks = 0, menuOpenTicks = 0;
    private double targetX, targetY;
    private boolean learnKeyWasDown = false, dumpedNames = false;
    private Boolean savedPauseOnLostFocus = null;

    // Alarm-Zustand
    private boolean alarmActive = false;
    private int alarmTicks = 0;
    private String lastInfo = "", lastTitle = TITLE_BASE;
    private long muteUntil = 0;
    private final Set<String> seen = new HashSet<>();
    private boolean posting = false;

    public AutoRtp() {
        super("autortp", "Schickt /rtp, klickt auf Overworld und stoppt mit Alarm bei Base oder Spieler.",
                Icon.RTP, true);
        hugo.noSave = true;
        learned.hidden = true;
        sections.add(new Section("Hugo", hugo, new InfoSetting("Status", this::statusLine, 0))
                .withNote("Hugo umlegen = Auto RTP startet. Taste J schaltet Hugo um bzw. beendet den Alarm. "
                        + "Nach jedem Spielstart ist Hugo aus.").asWide());
        sections.add(new Section("RTP", interval, command, targetName, clickDelay, clickType, moveCursor,
                new InfoSetting("Klickpunkt", () -> learnedPoint() != null ? "gelernt" : "automatisch", 0),
                new ActionSetting("Klickpunkt", "Zurücksetzen", this::resetLearnedPoint), learned)
                .withNote("Klickt das Feld, dessen Name das Ziel enthält (bzw. die Mitte des linken 3×3-Felds). "
                        + "Trifft es nicht: /rtp von Hand, Maus auf die Mitte von Overworld, L drücken."));
        sections.add(new Section("Ignorierte Spieler", ignored)
                .withNote("Spieler auf dieser Liste werden vom Anti-RTP nicht erkannt: kein Stopp, kein Alarm, "
                        + "auch nicht über Meldungen des Activity Inspectors. Groß-/Kleinschreibung ist egal."));
        sections.add(new Section("Stopp & Alarm", alarmOnBase, stopOnPlayer, alarmOnPlayer, alarmSeconds, alarmMuteSeconds,
                new ActionSetting("Alarm testen", "Test", this::testAlarm),
                new ActionSetting("Alarm stoppen", "Stopp", this::stopAlarm))
                .withNote("Base kommt direkt vom Activity Inspector (und aus Chat/Meldungen anderer Mods). "
                        + "Spieler = jeder andere Spieler, den der Server dir schickt – außer denen auf der "
                        + "Ignorier-Liste. Alarm-Dauer 0 = bis J."));
        sections.add(new Section("Hintergrund", background)
                .withNote("Kein Pausemenü, wenn du austabbst – Hugo läuft weiter."));
    }

    // ---------------- Status ----------------

    public boolean isRunning() {
        return isEnabled() && applied;
    }

    @Override
    public String status() {
        if (alarmActive) return "ALARM · " + lastTitle.toLowerCase(Locale.ROOT);
        if (!hugo.get()) return "Hugo aus";
        return "Hugo an · " + statusLine();
    }

    private String statusLine() {
        if (alarmActive) return "Alarm: " + lastTitle;
        if (!hugo.get()) return "Hugo ist aus";
        return switch (state) {
            case IDLE -> "nächstes /" + commandText() + " in " + Math.max(0, (interval.get() * 20 - ticksSinceRtp + 19) / 20) + " s";
            case WAITING_FOR_MENU -> "wartet auf Menü";
            case MOVING, RELEASE -> "klickt " + targetName.get().trim();
            case CLICKED -> "schließt Menü";
        };
    }

    private String commandText() {
        String c = command.get().trim();
        while (c.startsWith("/")) c = c.substring(1).trim();
        return c.isEmpty() ? "rtp" : c;
    }

    // ---------------- Hugo an / aus ----------------

    /** Taste J (Modul-Taste): Alarm quittieren oder Hugo umschalten. */
    public void onKey(Minecraft mc) {
        if (alarmActive) {
            stopAlarm();
            return;
        }
        hugo.toggle();
        applyHugo(mc, hugo.get());
        Notifications.push("autortp", hugo.get() ? "Hugo an – Auto RTP läuft" : "Hugo aus",
                hugo.get() ? Theme.ACCENT : Theme.FAINT);
    }

    /** Von aussen stoppen (z. B. wenn der Activity Inspector sein eigenes RTP startet). */
    public void stopHugo(String reason) {
        if (!hugo.get() && !applied) return;
        hugo.set(false);
        applyHugo(Minecraft.getInstance(), false);
        if (reason != null) Notifications.push("autortp", "Hugo aus – " + reason, Theme.FAINT);
    }

    private void applyHugo(Minecraft mc, boolean on) {
        if (on && !isEnabled()) {
            hugo.set(false);
            on = false;
        }
        applied = on;
        applyBackgroundMode(mc, on && background.get());
        state = State.IDLE;
        ticksSinceRtp = on ? Integer.MAX_VALUE / 2 : 0; // beim Einschalten sofort das erste /rtp
        if (mc.gui != null) {
            mc.gui.setOverlayMessage(Component.literal("Auto RTP: ").append(on
                    ? Component.literal("AN").withStyle(ChatFormatting.GREEN)
                    : Component.literal("AUS").withStyle(ChatFormatting.RED)), false);
        }
        // Nicht gleichzeitig mit der RTP-Schleife des Activity Inspectors
        if (on && ObsidianClient.inspector().isRtpRunning()) ObsidianClient.inspector().stopRtp();
    }

    private void applyBackgroundMode(Minecraft mc, boolean on) {
        if (mc.options == null) return;
        if (on) {
            if (savedPauseOnLostFocus == null) savedPauseOnLostFocus = mc.options.pauseOnLostFocus;
            mc.options.pauseOnLostFocus = false;
        } else if (savedPauseOnLostFocus != null) {
            mc.options.pauseOnLostFocus = savedPauseOnLostFocus;
            savedPauseOnLostFocus = null;
        }
    }

    /** Wie in der Mod: Makro aus, Menue zu – der Alarm kommt danach. */
    private void stopForAlarm(Minecraft mc) {
        hugo.set(false);
        applied = false;
        applyBackgroundMode(mc, false);
        state = State.IDLE;
        ticksSinceRtp = 0;
        if (mc.player != null && mc.screen instanceof AbstractContainerScreen<?>) mc.player.closeContainer();
    }

    @Override
    protected void onDisable(Minecraft mc) {
        if (hugo.get() || applied) {
            hugo.set(false);
            applied = false;
            applyBackgroundMode(mc, false);
            state = State.IDLE;
        }
        if (alarmActive) stopAlarm();
    }

    @Override
    protected void onSettingsReset() {
        if (applied) applyHugo(Minecraft.getInstance(), false);
    }

    // ---------------- Jeder Client-Tick (auch ohne Welt) ----------------

    public void clientTick(Minecraft mc) {
        if (alarmActive) {
            if (!isEnabled()) stopAlarm();
            else alarmTick(mc);
        }
        // Hugo im GUI umgelegt?
        if (hugo.get() != applied) applyHugo(mc, hugo.get());
    }

    // ---------------- Makro (nur in einer Welt) ----------------

    @Override
    public void onTick(Minecraft mc) {
        ClientPacketListener conn = mc.getConnection();
        if (mc.player == null || mc.gameMode == null || conn == null) {
            state = State.IDLE;
            return;
        }
        handleLearnKey(mc);
        if (!applied) return;

        ticksSinceRtp++;
        stateTicks++;
        if (stopOnPlayer.get() && checkForPlayers(mc)) return;
        // Ausgetabbt: Pausemenue sofort wieder zu
        if (background.get() && !mc.isWindowActive() && mc.screen instanceof PauseScreen) mc.setScreen(null);

        switch (state) {
            case IDLE -> {
                if (mc.screen != null) return;
                if (ticksSinceRtp >= interval.get() * 20) {
                    conn.sendCommand(commandText());
                    ticksSinceRtp = 0;
                    menuOpenTicks = 0;
                    enter(State.WAITING_FOR_MENU);
                }
            }
            case WAITING_FOR_MENU -> {
                if (mc.screen instanceof AbstractContainerScreen<?> screen) {
                    menuOpenTicks++;
                    if (menuOpenTicks < clickDelay.get()) return; // Items laden lassen
                    double[] p = findTargetPoint(screen);
                    if (p != null) {
                        targetX = p[0];
                        targetY = p[1];
                        if (moveCursor.get()) moveCursorTo(mc, targetX, targetY);
                        enter(State.MOVING);
                        return;
                    }
                }
                if (stateTicks > MENU_TIMEOUT) {
                    if (mc.screen instanceof AbstractContainerScreen<?> screen) dumpSlotNames(mc, screen.getMenu());
                    enter(State.IDLE);
                }
            }
            case MOVING -> {
                if (!(mc.screen instanceof AbstractContainerScreen<?> screen)) {
                    enter(State.IDLE);
                    return;
                }
                if (moveCursor.get()) moveCursorTo(mc, targetX, targetY);
                if (stateTicks >= MOVE_TICKS) {
                    screen.mouseClicked(new MouseButtonEvent(targetX, targetY, new MouseButtonInfo(mouseButton(), 0)), false);
                    enter(State.RELEASE);
                }
            }
            case RELEASE -> {
                if (mc.screen instanceof AbstractContainerScreen<?> screen) {
                    screen.mouseReleased(new MouseButtonEvent(targetX, targetY, new MouseButtonInfo(mouseButton(), 0)));
                }
                enter(State.CLICKED);
            }
            case CLICKED -> {
                if (mc.screen instanceof AbstractContainerScreen<?>) {
                    // Menue bleibt offen (z. B. Bestaetigung) → nach einer Sekunde selbst schliessen
                    if (stateTicks >= CLOSE_AFTER) {
                        mc.player.closeContainer();
                        enter(State.IDLE);
                    }
                } else {
                    enter(State.IDLE);
                }
            }
        }
    }

    private void enter(State s) {
        state = s;
        stateTicks = 0;
    }

    private int mouseButton() {
        return clickType.index() == 0 ? 1 : 0;
    }

    private boolean checkForPlayers(Minecraft mc) {
        if (mc.level == null || mc.player == null) return false;
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player || p.getUUID().equals(mc.player.getUUID())) continue;
            if (!p.isAlive()) continue;
            if (isIgnored(p.getName().getString())) continue;
            int dist = (int) Math.round(Math.sqrt(p.distanceToSqr(mc.player)));
            triggerPlayer(p.getName().getString() + " bei " + p.getBlockX() + ", " + p.getBlockY() + ", "
                    + p.getBlockZ() + " (" + dist + " Blöcke)");
            return true;
        }
        return false;
    }

    /** Steht der Spieler auf der Ignorier-Liste? */
    public boolean isIgnored(String name) {
        return ignored.contains(name);
    }

    /** Kommt in einer Meldung ein ignorierter Name als ganzes Wort vor? */
    private boolean mentionsIgnored(String text) {
        if (ignored.isEmpty() || text == null) return false;
        for (String w : text.split("[^A-Za-z0-9_]+")) {
            if (!w.isEmpty() && ignored.contains(w)) return true;
        }
        return false;
    }

    // ---------------- Klickpunkt ----------------

    private double[] learnedPoint() {
        String v = learned.get();
        if (v == null || v.isEmpty()) return null;
        try {
            String[] p = v.split(",");
            double x = Double.parseDouble(p[0].trim()), y = Double.parseDouble(p[1].trim());
            return x >= 0 && y >= 0 ? new double[] { x, y } : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void resetLearnedPoint() {
        learned.set("");
        ObsidianClient.saveSoon();
        Notifications.push("autortp", "Klickpunkt zurückgesetzt – wieder automatisch", Theme.FAINT);
    }

    /** Wohin klicken: gelernter Punkt, sonst Mitte aller Felder mit dem Zielnamen, sonst Mitte des linken 3×3-Felds. */
    private double[] findTargetPoint(AbstractContainerScreen<?> screen) {
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) screen;
        AbstractContainerMenu menu = screen.getMenu();
        double[] lp = learnedPoint();
        if (lp != null) return new double[] { acc.obsidian$leftPos() + lp[0], acc.obsidian$topPos() + lp[1] };

        String target = targetName.get().trim().toLowerCase(Locale.ROOT);
        double sx = 0, sy = 0;
        int n = 0;
        if (!target.isEmpty()) {
            for (Slot slot : menu.slots) {
                if (slot.container instanceof Inventory) continue;
                ItemStack stack = slot.getItem();
                if (stack.isEmpty()) continue;
                if (stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(target)) {
                    sx += slot.x + 8;
                    sy += slot.y + 8;
                    n++;
                }
            }
        }
        if (n > 0) return new double[] { acc.obsidian$leftPos() + sx / n, acc.obsidian$topPos() + sy / n };

        int menuSlots = 0;
        for (Slot slot : menu.slots) if (!(slot.container instanceof Inventory)) menuSlots++;
        if (menuSlots >= 27) {
            Slot mid = menu.slots.get(10);
            return new double[] { acc.obsidian$leftPos() + mid.x + 8, acc.obsidian$topPos() + mid.y + 8 };
        }
        return null;
    }

    private static void moveCursorTo(Minecraft mc, double x, double y) {
        if (!mc.isWindowActive()) return;
        try {
            Window w = mc.getWindow();
            double px = x * w.getScreenWidth() / w.getGuiScaledWidth();
            double py = y * w.getScreenHeight() / w.getGuiScaledHeight();
            GLFW.glfwSetCursorPos(w.handle(), px, py);
        } catch (Throwable ignored) {
            // Cursor konnte nicht bewegt werden – der Klick geht trotzdem an die richtige Stelle
        }
    }

    /** L im Menue: Mausposition als Klickpunkt fuer Overworld merken. */
    private void handleLearnKey(Minecraft mc) {
        boolean down;
        try {
            down = GLFW.glfwGetKey(mc.getWindow().handle(), GLFW.GLFW_KEY_L) == GLFW.GLFW_PRESS;
        } catch (Throwable t) {
            return;
        }
        boolean pressed = down && !learnKeyWasDown;
        learnKeyWasDown = down;
        if (!pressed || !(mc.screen instanceof AbstractContainerScreen<?> screen)) return;
        Window w = mc.getWindow();
        double gx = mc.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth();
        double gy = mc.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight();
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) screen;
        double lx = gx - acc.obsidian$leftPos(), ly = gy - acc.obsidian$topPos();
        learned.set(String.format(Locale.ROOT, "%.1f,%.1f", lx, ly));
        ObsidianClient.saveSoon();
        if (mc.player != null) {
            say(mc, Component.literal("[Auto RTP] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("Klickpunkt gespeichert – hier wird ab jetzt geklickt.").withStyle(ChatFormatting.GREEN)));
        }
    }

    private void dumpSlotNames(Minecraft mc, AbstractContainerMenu menu) {
        if (dumpedNames || mc.player == null) return;
        dumpedNames = true;
        StringBuilder sb = new StringBuilder("[Auto RTP] " + targetName.get().trim()
                + " nicht gefunden. Halte die Maus im Menü auf die Mitte von Overworld und drück L. Slots: ");
        for (Slot slot : menu.slots) {
            if (slot.container instanceof Inventory) continue;
            if (slot.getItem().isEmpty()) continue;
            sb.append(slot.index).append('=').append(slot.getItem().getHoverName().getString()).append("  ");
        }
        say(mc, Component.literal(sb.toString()).withStyle(ChatFormatting.YELLOW));
    }

    // ---------------- Alarm: Ausloeser ----------------

    /** Direkt vom Activity Inspector: neuer Base-Chunk. */
    public void onBaseSpotted(String info) {
        if (!isEnabled() || !alarmOnBase.get()) return;
        trigger(info, TITLE_BASE, info, true);
    }

    /** Aus dem Chat, der Actionbar oder einer Meldung (Toast) – wie in der Mod. */
    public void checkText(String text) {
        if (text == null || text.isEmpty() || !isEnabled() || !alarmOnBase.get() || posting) return;
        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains("[auto rtp]")) return;
        for (String r : ALARM_REQUIRED) if (!low.contains(r)) return;
        boolean hit = false;
        for (String t : ALARM_TRIGGERS) {
            if (low.contains(t)) {
                hit = true;
                break;
            }
        }
        if (!hit) return;
        boolean player = low.contains("spieler") || low.contains("player");
        String info = text.replaceAll("§.", "").trim();
        if (player && mentionsIgnored(info)) return;
        trigger(info, player ? TITLE_PLAYER : TITLE_BASE, info, true);
    }

    public void checkToast(Toast toast) {
        if (toast == null || !isEnabled()) return;
        StringBuilder sb = new StringBuilder();
        for (Class<?> c = toast.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    appendValue(sb, f.get(toast));
                } catch (Throwable ignored) {
                    // Feld nicht lesbar – egal
                }
            }
        }
        checkText(sb.toString());
    }

    private static void appendValue(StringBuilder sb, Object v) {
        if (v instanceof Component c) {
            sb.append(c.getString()).append(' ');
        } else if (v instanceof String s) {
            sb.append(s).append(' ');
        } else if (v instanceof FormattedCharSequence seq) {
            seq.accept((index, style, codepoint) -> {
                sb.appendCodePoint(codepoint);
                return true;
            });
            sb.append(' ');
        } else if (v instanceof Collection<?> col) {
            for (Object o : col) {
                if (o instanceof Component || o instanceof String || o instanceof FormattedCharSequence) appendValue(sb, o);
            }
        }
    }

    private void triggerPlayer(String info) {
        trigger(null, TITLE_PLAYER, info, alarmOnPlayer.get());
    }

    private void testAlarm() {
        muteUntil = 0;
        String info = "Test-Alarm " + System.currentTimeMillis();
        trigger(info, TITLE_BASE, info, true);
    }

    private void trigger(String dedupeKey, String title, String info, boolean withSound) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            boolean wasRunning = applied;
            stopForAlarm(mc);
            if (alarmActive) return;
            boolean muted = System.currentTimeMillis() < muteUntil;
            boolean duplicate = dedupeKey != null && !seen.add(dedupeKey);
            if (!withSound || muted || duplicate) {
                if (wasRunning && mc.player != null) {
                    say(mc, Component.literal("[Auto RTP] ").withStyle(ChatFormatting.GOLD)
                            .append(Component.literal(title + " – Makro gestoppt").withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
                            .append(Component.literal("\n" + info).withStyle(ChatFormatting.GRAY)));
                }
                return;
            }
            lastInfo = info;
            lastTitle = title;
            alarmActive = true;
            alarmTicks = 0;
            if (mc.player != null) {
                int secs = alarmSeconds.get();
                say(mc, Component.literal("[Auto RTP] ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal(title + " – Makro gestoppt" + (wasRunning ? "" : " (war schon aus)"))
                                .withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
                        .append(Component.literal("\n" + info).withStyle(ChatFormatting.GRAY))
                        .append(Component.literal("\nDrück J, um den Alarm zu beenden"
                                + (secs > 0 ? " (endet sonst nach " + secs + " s)." : ".")).withStyle(ChatFormatting.DARK_GRAY)));
            }
            if (mc.gui != null) {
                mc.gui.setTimes(0, 60, 10);
                mc.gui.setTitle(Component.literal(title).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
                mc.gui.setSubtitle(Component.literal("Auto RTP gestoppt – J zum Quittieren").withStyle(ChatFormatting.GOLD));
            }
            Notifications.push("autortp: " + title.toLowerCase(Locale.ROOT), info, Theme.BAD);
        });
    }

    private void say(Minecraft mc, Component c) {
        if (mc.player == null) return;
        posting = true;
        try {
            mc.player.displayClientMessage(c, false);
        } finally {
            posting = false;
        }
    }

    // ---------------- Alarm: Ton, Titel, Quittieren ----------------

    public boolean isAlarmActive() {
        return alarmActive;
    }

    public void stopAlarm() {
        if (!alarmActive) return;
        alarmActive = false;
        muteUntil = System.currentTimeMillis() + alarmMuteSeconds.get() * 1000L;
        Minecraft mc = Minecraft.getInstance();
        // Nur die eigenen Alarm-Toene stoppen (stopAll gibt es in den Mojang-Mappings von 1.21.11 nicht)
        for (SimpleSoundInstance si : alarmSounds) mc.getSoundManager().stop(si);
        alarmSounds.clear();
        if (mc.gui != null) {
            mc.gui.clearTitles();
            mc.gui.setOverlayMessage(Component.literal("Alarm beendet").withStyle(ChatFormatting.GREEN), false);
        }
    }

    private void alarmTick(Minecraft mc) {
        alarmTicks++;
        int limit = alarmSeconds.get() * 20;
        // J in einem geoeffneten Menue (dort kommen Tastenbelegungen nicht an)
        boolean jDown;
        try {
            jDown = GLFW.glfwGetKey(mc.getWindow().handle(), GLFW.GLFW_KEY_J) == GLFW.GLFW_PRESS;
        } catch (Throwable t) {
            jDown = false;
        }
        if (mc.screen != null && jDown && alarmTicks > 10) {
            stopAlarm();
            return;
        }
        if (limit > 0 && alarmTicks > limit) {
            stopAlarm();
            return;
        }
        float vol = 1f;
        if (alarmTicks % 4 == 0) {
            boolean high = (alarmTicks / 4) % 2 == 0;
            play(mc, SoundEvents.NOTE_BLOCK_PLING.value(), high ? 2f : 1.4f, vol);
            play(mc, SoundEvents.NOTE_BLOCK_BIT.value(), high ? 2f : 1.4f, vol);
        }
        if (alarmTicks % 20 == 1) {
            if (!mc.isWindowActive()) {
                try {
                    GLFW.glfwRequestWindowAttention(mc.getWindow().handle());
                } catch (Throwable ignored) {
                    // Taskleiste blinkt nicht – egal
                }
            }
            play(mc, SoundEvents.BELL_BLOCK, 1f, vol);
            play(mc, SoundEvents.ANVIL_LAND, 1.6f, 0.6f);
        }
        if (alarmTicks % 60 == 0 && mc.gui != null) {
            mc.gui.setTimes(0, 70, 10);
            mc.gui.setTitle(Component.literal(lastTitle).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
            mc.gui.setSubtitle(Component.literal(lastInfo).withStyle(ChatFormatting.GOLD));
        }
    }

    /** Gespielte Alarm-Toene, damit "Alarm beenden" sie sofort stoppen kann. */
    private final List<SimpleSoundInstance> alarmSounds = new ArrayList<>();

    private void play(Minecraft mc, SoundEvent sound, float pitch, float volume) {
        SimpleSoundInstance si = SimpleSoundInstance.forUI(sound, pitch, volume);
        alarmSounds.add(si);
        if (alarmSounds.size() > 64) alarmSounds.remove(0);
        mc.getSoundManager().play(si);
    }

    // ---------------- Anzeige oben ----------------

    @Override
    public void renderOverlay(Minecraft mc, GuiGraphics g, DeltaTracker delta) {
        if (!applied && !alarmActive) return;
        String a = "AUTO RTP";
        String b = alarmActive ? "Alarm · J zum Quittieren" : "Hugo · " + statusLine();
        int accent = alarmActive ? Theme.BAD : Theme.ACCENT;
        int w = Ui.width(a) + Ui.width(b) + 12 * 2 + 10;
        int x = (g.guiWidth() - w) / 2;
        int y = ObsidianClient.freecam().isActive() ? 26 : 6;
        if (ObsidianClient.inspector().isRtpRunning()) y += 20;
        Draw.card(g, x, y, w, 16, 8f, Theme.withAlpha(Theme.CARD_DARK, 0.9f), Theme.withAlpha(accent, 0.7f));
        Ui.draw(g, a, x + 12, y + 4, accent, false);
        Draw.circle(g, x + 12 + Ui.width(a) + 5, y + 8, 2.5f, Theme.FAINT);
        Ui.draw(g, b, x + 12 + Ui.width(a) + 10, y + 4, Theme.TEXT, false);
    }
}
