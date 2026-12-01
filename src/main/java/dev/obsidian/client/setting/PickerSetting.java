package dev.obsidian.client.setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Auswahl aus einer langen Liste (alle Bloecke, alle Items oder alle Entities von Minecraft).
 * Im GUI: Suchfeld + scrollbare Liste mit Schaltern. Gespeichert werden die IDs ("minecraft:diamond_ore").
 */
public class PickerSetting extends Setting {
    /** Ein Eintrag der Liste: ID und angezeigter Name. */
    public record Option(String id, String name) {}

    private final Supplier<List<Option>> source;
    private List<Option> options;
    private final Set<String> def;
    private final Set<String> selected = new LinkedHashSet<>();
    /** Zaehlt jede Aenderung hoch – so merken Module, dass sie neu suchen muessen. */
    private int version = 0;

    /** Suchfeld (gehoert zur Liste, wird nicht gespeichert). */
    public final StringSetting search;
    /** Nur die ausgewaehlten Eintraege zeigen. */
    public boolean onlySelected = false;
    /** Erste sichtbare Zeile der Liste. */
    public int scroll = 0;

    public PickerSetting(String name, Supplier<List<Option>> source, String... defaults) {
        super(name);
        this.source = source;
        this.def = new LinkedHashSet<>(List.of(defaults));
        this.selected.addAll(def);
        this.search = new StringSetting("Suche", "", 32, "Name oder ID suchen …").allowSpaces().allowAnyLetter();
        this.search.noSave = true;
    }

    /** Alle Eintraege (wird beim ersten Aufruf geladen und dann behalten). */
    public List<Option> options() {
        if (options == null) {
            List<Option> o;
            try {
                o = source.get();
            } catch (RuntimeException e) {
                o = null;
            }
            if (o == null) return List.of(); // noch nicht bereit – spaeter erneut versuchen
            List<Option> sorted = new ArrayList<>(o);
            sorted.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
            options = Collections.unmodifiableList(sorted);
        }
        return options;
    }

    /** Gefilterte Liste fuer das GUI (Suche in Name und ID, optional nur Ausgewaehlte). */
    private String cacheKey = null;
    private List<Option> cache = List.of();

    public List<Option> filtered() {
        String q = search.get().trim().toLowerCase(Locale.ROOT);
        String key = q + "|" + onlySelected + "|" + version + "|" + options().size();
        if (key.equals(cacheKey)) return cache;
        List<Option> out = new ArrayList<>();
        for (Option o : options()) {
            if (onlySelected && !selected.contains(o.id())) continue;
            if (!q.isEmpty() && !matches(o, q)) continue;
            out.add(o);
        }
        cacheKey = key;
        cache = out;
        return out;
    }

    static boolean matches(Option o, String q) {
        String name = o.name().toLowerCase(Locale.ROOT), id = o.id().toLowerCase(Locale.ROOT);
        String idNice = id.replace('_', ' ');
        for (String part : q.split("\\s+")) {
            if (part.isEmpty()) continue;
            if (!name.contains(part) && !id.contains(part) && !idNice.contains(part)) return false;
        }
        return true;
    }

    public boolean isSelected(String id) {
        return selected.contains(id);
    }

    public Set<String> selected() {
        return Collections.unmodifiableSet(selected);
    }

    public void toggle(String id) {
        if (!selected.remove(id)) selected.add(id);
        version++;
    }

    public void clear() {
        if (selected.isEmpty()) return;
        selected.clear();
        version++;
    }

    public int version() {
        return version;
    }

    /** Laden aus der Config: IDs mit Komma getrennt. */
    public void load(String csv) {
        selected.clear();
        if (csv != null) {
            for (String s : csv.split(",")) {
                String t = s.trim();
                if (!t.isEmpty()) selected.add(t.contains(":") ? t : "minecraft:" + t);
            }
        }
        version++;
    }

    public String save() {
        return String.join(",", selected);
    }

    public void setScroll(int s, int visibleRows) {
        int max = Math.max(0, filtered().size() - visibleRows);
        scroll = Math.max(0, Math.min(max, s));
    }

    /** Feste, gut unterscheidbare Farbe je ID (gleiche ID = immer gleiche Farbe). */
    public static int colorFor(String id) {
        int h = id.hashCode();
        float hue = ((h >>> 8) & 0xFFFF) / 65535f;
        float sat = 0.62f + ((h & 0xF) / 15f) * 0.25f;
        return 0xFF000000 | hsv(hue, sat, 1f);
    }

    private static int hsv(float h, float s, float v) {
        float r, g, b;
        int i = (int) Math.floor(h * 6);
        float f = h * 6 - i, p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        switch (((i % 6) + 6) % 6) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }

    @Override
    public void reset() {
        selected.clear();
        selected.addAll(def);
        search.reset();
        onlySelected = false;
        scroll = 0;
        version++;
    }
}
