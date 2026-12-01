package dev.obsidian.client.setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Liste von Spielernamen, z. B. "Ignorierte Spieler".
 *
 * Im GUI: Textfeld + "Hinzufügen", darunter die Namen als Chips (Klick = entfernen) und die Spieler,
 * die gerade online sind (Klick = auf die Liste / von der Liste). Gross-/Kleinschreibung ist egal.
 * Gespeichert wird mit Komma getrennt. "Zurücksetzen" auf der Modulseite laesst die Liste stehen –
 * dafuer gibt es "Alle entfernen".
 */
public class NameListSetting extends Setting {
    public static final int MAX_NAMES = 64;
    private static final int MAX_NAME_LENGTH = 32;

    private final List<String> names = new ArrayList<>();
    /** Eingabefeld fuer einen neuen Namen (wird nicht gespeichert). */
    public final StringSetting input;

    public NameListSetting(String name) {
        super(name);
        this.input = new StringSetting("Name", "", 16, "Spielername eintippen …");
        this.input.noSave = true;
    }

    public List<String> names() {
        return Collections.unmodifiableList(names);
    }

    public int size() {
        return names.size();
    }

    public boolean isEmpty() {
        return names.isEmpty();
    }

    /** Steht der Name auf der Liste? (Gross-/Kleinschreibung egal) */
    public boolean contains(String name) {
        if (name == null || names.isEmpty()) return false;
        String n = name.trim();
        for (String s : names) {
            if (s.equalsIgnoreCase(n)) return true;
        }
        return false;
    }

    /** Fuegt einen Namen hinzu; false, wenn leer, schon drauf oder die Liste voll ist. */
    public boolean add(String name) {
        String n = clean(name);
        if (n.isEmpty() || contains(n) || names.size() >= MAX_NAMES) return false;
        names.add(n);
        return true;
    }

    public boolean remove(String name) {
        if (name == null) return false;
        String n = name.trim();
        return names.removeIf(s -> s.equalsIgnoreCase(n));
    }

    public void toggle(String name) {
        if (!remove(name)) add(name);
    }

    /** Namen aus dem Eingabefeld uebernehmen und das Feld leeren. true = neu hinzugefuegt. */
    public boolean addFromInput() {
        String v = input.get();
        if (v.trim().isEmpty()) return false;
        boolean added = add(v);
        input.set("");
        return added;
    }

    public void clear() {
        names.clear();
    }

    /** Komma trennt in der Config; Leerzeichen und Farbcodes gibt es in Namen nicht. */
    private static String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        String t = s.trim();
        for (int i = 0; i < t.length() && b.length() < MAX_NAME_LENGTH; i++) {
            char c = t.charAt(i);
            if (c == ',' || c == '§' || Character.isWhitespace(c) || Character.isISOControl(c)) continue;
            b.append(c);
        }
        return b.toString();
    }

    /** Laden aus der Config: Namen mit Komma getrennt. */
    public void load(String csv) {
        names.clear();
        if (csv == null) return;
        for (String s : csv.split(",")) add(s);
    }

    public String save() {
        return String.join(",", names);
    }

    @Override
    public void reset() {
        // Absichtlich leer: die Liste ist eher "Daten" als eine Einstellung und soll beim
        // Zuruecksetzen des Moduls nicht verloren gehen. Leeren geht mit "Alle entfernen".
        input.reset();
    }
}
