package dev.obsidian.client.setting;

/** Basis fuer alle Einstellungen eines Moduls. */
public abstract class Setting {
    public final String name;
    /** Nicht im GUI zeigen (z. B. intern gespeicherte Werte). */
    public boolean hidden = false;
    /** Nicht speichern – nach jedem Spielstart wieder Standardwert. */
    public boolean noSave = false;

    protected Setting(String name) {
        this.name = name;
    }

    /** Zurueck auf den Standardwert (Knopf "Zuruecksetzen" im GUI). */
    public void reset() {}
}
