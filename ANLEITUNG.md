# Obsidian Client – Version 0.16.0

Fabric-Mod für Minecraft **1.21.11** (Mojang-Mappings).
Module: Activity Inspector, ESP, Chunk Finder, Freecam, Block ESP, Nametags, autortp.
GUI öffnen mit **Rechte Shift**, Freecam mit **F6**. Jedes Modul hat zusätzlich eine eigene
Umschalt-Taste (Optionen → Steuerung → Sonstiges, standardmäßig frei).

## Am einfachsten: GitHub baut die .jar für dich

1. Auf github.com einloggen → oben rechts **+** → **New repository** → Name z. B. `obsidian-client`,
   **Private** auswählen → **Create repository**.
2. Auf der leeren Repo-Seite **„uploading an existing file“** anklicken.
3. Den **Inhalt** des Ordners `obsidian-client` (nicht den Ordner selbst) ins Fenster ziehen –
   also `src`, `.github`, `build.gradle`, `settings.gradle`, `gradle.properties`, `ANLEITUNG.md`.
   Wichtig: Der versteckte Ordner `.github` muss mit. Unter Windows im Explorer
   „Ansicht → Ausgeblendete Elemente“ anhaken, falls du ihn nicht siehst.
4. **Commit changes** klicken.
5. Oben auf den Reiter **Actions** → der Build läuft automatisch (ca. 3–5 Minuten).
6. Grüner Haken → den Lauf anklicken → unten bei **Artifacts** auf **obsidian-client** klicken.
   Du bekommst eine ZIP mit der fertigen `.jar`.
7. Roter Haken → den Lauf öffnen, den Schritt **„Mod bauen“** aufklappen und mir die
   Fehlermeldung schicken (Screenshot reicht).

## Alternativ: selbst bauen (einmalig ca. 10 Minuten)

Du brauchst **Java 21** (z. B. Temurin 21 von adoptium.net).

**Weg A – am einfachsten (empfohlen):**
1. Geh auf https://fabricmc.net/develop/template
2. Mod Name: `Obsidian Client`, Mod ID: `obsidianclient`, Package: `dev.obsidian.client`,
   Minecraft-Version **1.21.11**, Mappings **Mojang**. Keine Split-Sources, kein Kotlin, kein Data-Generation.
3. ZIP herunterladen und entpacken.
4. Im entpackten Projekt den Ordner `src` **löschen** und den `src`-Ordner aus diesem Paket hineinkopieren.
5. In dem Ordner ein Terminal öffnen und `gradlew build` ausführen (Windows: `.\gradlew.bat build`).
6. Die fertige Datei liegt in `build/libs/obsidian-client-0.16.0.jar`
   (nimm die ohne `-sources`).

**Weg B – direkt dieses Paket:** Öffne den Ordner in IntelliJ IDEA (kostenlose Community-Version)
als Gradle-Projekt und starte den Gradle-Task `build`. Falls die Versionen in
`gradle.properties` nicht mehr passen, trag die von https://fabricmc.net/develop ein.

## Installieren

1. Fabric Loader für 1.21.11 installieren (https://fabricmc.net/use/installer).
2. In den `mods`-Ordner: **Fabric API** für 1.21.11 + `obsidian-client-0.16.0.jar`.
3. Starten, auf den Server, **Rechte Shift** drücken.

## Update auf GitHub einspielen

Im Repo auf **Add file → Upload files**, den Ordner `src` und die Datei `gradle.properties`
hineinziehen und **Commit changes** klicken. Gleichnamige Dateien werden überschrieben,
der Build startet automatisch.

## Neu in 0.16.0 – Ignorier-Liste & Schrift nur noch im Client

**Ignorierte Spieler (autortp und ESP)**

- Auf der Seite von **autortp** und von **ESP** gibt es jetzt den Kasten **„Ignorierte Spieler“**.
  Die beiden Listen sind getrennt – du kannst also z. B. jemanden im ESP sehen, ohne dass er Hugo stoppt.
- Namen hinzufügen: ins Feld tippen → **Enter** oder **Hinzufügen**. Du bleibst im Feld und kannst gleich
  den nächsten Namen tippen. Groß-/Kleinschreibung ist egal.
- Noch schneller: Unter **„Gerade online“** stehen alle Spieler aus der Tabliste. Antippen = auf die Liste
  (wird orange), nochmal antippen = runter.
- Entfernen: auf das **×** am Namen klicken. **„Alle entfernen“** braucht einen zweiten Klick („Wirklich?“).
- **autortp:** Spieler auf der Liste lösen weder Stopp noch Alarm aus – auch nicht über Meldungen des
  Activity Inspectors, in denen ihr Name steht.
- **ESP:** Spieler auf der Liste werden gar nicht angezeigt: keine Box, kein Tracer, kein Leuchten, keine
  letzte Position, und sie zählen nicht bei „in Sicht“. Geräusche (Schritte, Abbau …) haben keinen Namen
  und werden weiter gezeigt.
- Die Listen werden gespeichert. „Zurücksetzen“ auf der Modulseite lässt sie stehen.

**Schrift**

- Die klare Schrift (Inter) gilt jetzt **nur noch für den Client selbst**: das Obsidian-Menü, die Meldungen
  oben rechts, die Panels (autortp, Freecam, Chunk Finder …) und die Beschriftungen von ESP, Block ESP,
  Nametags usw.
- Minecraft selbst – Hauptmenü, Optionen, Chat, Inventar, Schilder, F3 – hat wieder die normale Pixelschrift.
- Das Ressourcenpaket „Obsidian: klare Schrift“ gibt es deshalb nicht mehr. Die Schrift liegt jetzt unter
  `src/main/resources/assets/obsidianclient/font/` (`inter.json`: `size` und `shift` anpassbar).
- Beim Update auf GitHub: Den alten Ordner `src/main/resources/resourcepacks` kannst du im Repo löschen
  (Ordner öffnen → Datei → „…“ → Delete file). Er stört aber nicht, wenn er bleibt – er wird nicht mehr benutzt.

## Neu in 0.15.0 – Block ESP: alles selbst auswählen

Im Block ESP gibt es jetzt drei neue Listen mit **allen** Blöcken, Items und Entities von Minecraft:

- **Eigene Blöcke:** Jeder Block, z. B. Amethyst, Bienennester, Schilder oder Shulker. Er leuchtet durch Wände wie die festen Einträge.
- **Items am Boden:** Jedes Item. Liegt es gedroppt irgendwo herum, wird es eingerahmt und beschriftet („Diamant ×3“).
- **Entities:** Jede Entity, also Tiere, Monster, Dorfbewohner, Item-Frames, Rüstungsständer, Minecarts usw. Sie werden eingerahmt und mit Namen beschriftet.

So geht's:
- Oben ins **Suchfeld** klicken und tippen. Gesucht wird im deutschen Namen und in der ID, also findet „diamant“ dasselbe wie „diamond“.
- Auf eine Zeile klicken, um sie an- oder auszuschalten. Jeder Eintrag bekommt eine eigene Farbe (der Punkt links).
- Mit dem **Mausrad über der Liste** scrollst du die Liste, daneben die ganze Seite.
- **„Nur Auswahl“** zeigt nur, was du angeschaltet hast. **„Alle aus“** leert die Liste.
- Die festen Einträge (Diamanterz, Spawner, Kisten …) gibt es weiter darunter.
- Sehr häufige Blöcke wie Stein oder Erde werden je Chunk auf 8.192 Stellen begrenzt, damit nichts hängt.
- Unter „Darstellung“ schaltet „Namen über Items & Entities“ die Beschriftung aus. Reichweite und Tracers gelten auch für Items und Entities.

## Neu in 0.14.1 – Entity-Finder ist jetzt Teil vom Activity Inspector

- Den Entity-Finder gibt es nicht mehr als eigenes Modul. Er steckt jetzt im **Activity Inspector**, ganz unten in den Abschnitten **„Entity-Finder“** und **„Entity-Funde“**. Er ist automatisch an, sobald der Activity Inspector an ist. Ausschalten kannst du ihn mit „Basen über Entities suchen“.
- Ein Fund über Entities läuft genauso ab wie ein Licht-Fund:
  - autortp (Hugo) stoppt und gibt Alarm.
  - Du bekommst eine Chat-Meldung („Base über Entities: x y z · 3 Item-Frames … · 9 Punkte“) und eine Meldung oben rechts. Beide richten sich nach den Einstellungen unter „Allgemein“.
  - RTP stoppt sofort, danach geht es mit dem Crown-Account weiter oder die Verbindung wird getrennt.
- Die Kachel zählt beide Arten von Funden zusammen.
- Punkte und Anzeige sind wie in 0.14.0 (siehe unten).

## Neu in 0.14.0 – Modul „Entity-Finder“

Findet Basen über **Entities** statt über Blöcke. Damit klappt es auch auf Servern, deren Anti-Cheat Blöcke und Licht fälscht (Fake-Basen) und echte Basen erst ab etwa 20 Blöcken zeigt. Entities schickt der Server normalerweise aus 48–128 Blöcken Entfernung, und eine Fake-Base hat keine.

- **Punkte je Chunk:**
  - Item-Frame, Rüstungsständer, Bild, Leinenknoten, Minecart, Endkristall sowie gezähmte, angeleinte oder gesattelte Tiere = **3** Punkte
  - Boot, Tier mit Namensschild = **2** Punkte
  - Items oder XP am Boden = **1** Punkt, höchstens 2
  - ab 10 Tieren einer Art (Gehege), 5 Dorfbewohnern (Handelshalle) oder 3 Eisengolems (Eisenfarm) in einem Chunk = **3** Punkte
- Ab **3 Punkten** (einstellbar) gilt der Chunk als Fund. Gemeldet wird er per Chat mit Koordinaten und Grund, per Meldung oben rechts, und auf Wunsch stoppt er autortp (Hugo) und den RTP des Activity Inspectors.
- **Nicht gezählt** werden Truhen-Minecarts (stehen in jeder Mine), Item-Frames und Endkristalle im End (Endstädte) sowie Namen von Mob-Stacker-Plugins wie „x5“.
- **Anzeige:** gelbe Rahmen um die Entities, ein Schild über dem Fund („Base? · 9 P · 84 m“ plus Grund) und eine Liste rechts mit den 5 nächsten Funden.
- **Ignorieren:** „Spawn ignorieren bis“ für die Gegend um 0, 0 und „Funde direkt bei dir ignorieren“ für deine eigene Base.

## Neu in 0.13.1 – kein Ruckeln mehr bei Activity-Inspector-Markierungen

- Vorher wurde jede markierte Fläche Zeile für Zeile aus einzelnen Rechtecken gemalt. Schaute man auf große Markierungen in der Nähe, waren das tausende Zeichenbefehle pro Bild, deshalb sank die Bildrate auf etwa 5 FPS.
- Jetzt werden alle Flächen und Linien als Dreiecke gesammelt und in **einem einzigen Zeichenauftrag** an die Grafikkarte geschickt. Das gilt auch für ESP, Block-ESP und den Chunk Finder.
- Sollte das in einer Minecraft-Version nicht klappen, schaltet der Client automatisch auf die alte Methode zurück. Dann ist nichts kaputt, es ist nur langsamer.

## Neu in 0.13.0 – klare Schrift statt Pixelschrift

*(Seit 0.16.0 gilt die Schrift nur noch im Client, siehe oben – das Ressourcenpaket gibt es nicht mehr.)*

- Der Client bringt jetzt ein eingebautes Ressourcenpaket **„Obsidian: klare Schrift“** mit. Es ersetzt die Minecraft-Pixelschrift durch die saubere Schrift **Inter** (Open Font License, Lizenz liegt im Paket).
- Es ist **automatisch an** und gilt für alle Texte: Chat, Menüs, Schilder, Nametags, HUD und das Obsidian-Menü.
- Aus- oder wieder einschalten: **Optionen → Ressourcenpakete** → „Obsidian: klare Schrift“ nach links oder rechts schieben → Fertig.
- Sonderzeichen, die Inter nicht hat (z. B. manche Symbole), kommen weiterhin aus der normalen Minecraft-Schrift.
- Wirkt die Schrift zu groß, zu klein oder etwas verrutscht, kann man in `resourcepacks/clean_font/assets/minecraft/font/default.json` die Werte `size` (Standard 10) und `shift` (Standard 0, 1) anpassen.

## Neu in 0.12.0 – Modul „autortp“ (deine Auto-RTP-Mod im Client)

Die Auto-RTP-Mod steckt jetzt als 7. Modul im Client (breite Leiste unter den 6 Kacheln).
**Wichtig:** die alte `auto-rtp-1.0.0.jar` aus dem mods-Ordner nehmen – sonst laufen beide (J doppelt).

- **Hugo** ist der Hauptschalter: Klick auf autortp → Schalter „Hugo“ umlegen → Auto RTP läuft.
  Nach jedem Spielstart ist Hugo aus (wird absichtlich nicht gespeichert).
- **Taste J**: Hugo an/aus – oder, wenn der Alarm läuft, Alarm beenden (geht auch in Menüs).
- Ablauf wie in der Mod: `/rtp` schicken → auf das Menü warten (Klick-Verzögerung, Standard 10 Ticks) →
  Maus sichtbar in die Mitte von **Overworld** fahren → echter Rechtsklick (drücken + loslassen) →
  bleibt das Menü offen, nach 1 s selbst schließen → nach dem Intervall (Standard 10 s) wieder von vorn.
- Overworld wird über den Namen gefunden (Mitte aller passenden Felder), sonst Mitte des linken 3×3-Felds.
  Trifft es nicht: `/rtp` von Hand, Maus auf die Mitte von Overworld, **L** drücken = Klickpunkt merken.
  „Klickpunkt → Zurücksetzen“ macht es wieder automatisch. Findet er nichts, stehen alle Felder im Chat.
- **Stopp + Alarm:** Base kommt jetzt direkt vom Activity Inspector (dazu wie bisher Chat, Actionbar und
  Meldungen anderer Mods mit „Activity Inspector“ + „erkannt/detected“). Jeder andere Spieler in der
  Nähe stoppt ebenfalls. Alarm: Töne, großer Titel, Taskleiste blinkt; endet mit J oder nach der
  Alarm-Dauer (30 s, 0 = nur J). Danach 60 s stumm.
- **Ausgetabbt weiterlaufen:** kein Pausemenü beim Austabben, solange Hugo an ist (wird danach zurückgestellt).
- Startet der Activity Inspector seine eigene RTP-Schleife (`/artp start`), geht Hugo aus – und umgekehrt.
- Die Übersicht lässt sich jetzt scrollen, falls das Fenster klein ist.

## Neu in 0.11.1 – „Eigenen Namen ausblenden“ funktioniert jetzt

Seit Minecraft 1.21.9 entscheidet der Spieler-Renderer selbst über das Namensschild – der alte Haken
griff bei Spielern nicht mehr. Jetzt wird der fertig berechnete Name direkt geleert, bevor er gezeichnet
wird (inkl. Scoreboard-Zeile unter dem Namen). Das behebt auch „Normale Namen ausblenden“ bei Spielern
(vorher standen Namen doppelt).

## Neu in 0.11.0 – genauer finden, Freecam sieht alles, eigener Name versteckt

**Activity Inspector – Genauigkeit** (neuer Abschnitt, die Erkennung selbst bleibt wie bei maxaddon):
- **Fundhöhe zeigen:** Chat und Meldung nennen jetzt die Höhe, z. B. „Base erkannt: 4328, -1992 · Y -16 bis -1“.
  In der Welt erscheint ein roter Rahmen um genau diese 16 Blöcke Höhe, dazu ein Schild „Base · Y … bis …“.
- **Lichtquellen suchen:** In den auffälligen Sections (und je einer darüber/darunter) wird das Blocklicht
  nach Fackeln, Laternen usw. abgesucht und gelb markiert – auch wenn der Server die Blöcke versteckt.
  Lava-Seen und natürliche Leuchtblöcke zählen nicht. Im Chat steht die hellste Quelle mit X Y Z.
- „Lichtquellen ab“ (Standard 10) legt fest, ab welcher Lichtstärke gesucht wird.

**Freecam – Sicht:**
- **Alles sehen:** Minecraft hat bisher alles ausgeblendet, was vom Spieler aus verdeckt wirkt – in Stein
  oder Höhlen sah man fast nichts. Jetzt rendert die Kamera wie im Zuschauermodus (wie bei Meteor).
- **Nachtsicht:** Höhlen sind hell, solange die Freecam an ist. Der Effekt existiert nur bei dir und
  verschwindet beim Ausschalten wieder (echte Nachtsicht vom Server wird nicht angefasst).

**Nametags:** neue Einstellung **„Eigenen Namen ausblenden“** (Standard an) – kein Namensschild über
dir in F5 oder Freecam. Gilt auch, wenn das Nametags-Modul aus ist.

## Neu in 0.10.0 – Activity Inspector erkennt jetzt wie maxaddon

**Neue Erkennung (das Wichtigste):** Der Inspector sucht nicht mehr nach Fackeln/Blocklicht,
sondern prüft – genau wie maxaddon – die **Himmelslicht-Daten, die der Server mit jedem Chunk
schickt**, und zwar direkt aus dem Paket, bevor der Client sie verarbeitet.
Gemeldet wird ein Chunk, sobald eine Section komplett unter Y 62 (also bis Y 47) ein
Himmelslicht-Feld mitschickt, das **zwar vorhanden, aber überall 0** ist. Unberührte Höhlen
schicken dort normalerweise gar keine Daten – ein solches Nullen-Feld entsteht, wenn dort
jemand gebaut oder gegraben hat.

- Geprüft werden Chunks bis 32 Chunks um dich herum, bis zu 4096 Pakete pro Tick.
- Unter Y 0 pausiert die Erkennung (wie bei maxaddon).
- Funde werden **pro Server und Dimension gemerkt** (auch nach Reconnect) – derselbe Chunk meldet
  nicht zweimal. „Markierungen → Vergessen“ setzt das zurück.
- Markierung: **rote Platte auf Y 64–65 über dem ganzen Chunk**, sichtbar bis 16 Chunks.
  „Abgerundet“ fasst benachbarte Chunks zu einer Platte mit runden Ecken zusammen.
- Standardwerte wie bei maxaddon: Deckkraft 140, RTP-Verzögerung 40 Ticks, tpahere-Timeout 20 s,
  alle RTP-Regionen aus (einmal deine Region einschalten!).
- RTP-Takt, Crown-Ablauf und Reconnect (70 Ticks Wartezeit) laufen exakt wie bei maxaddon.
- Die alten Einstellungen „Mindest-Lichtstärke“, „Nur unter Y“ usw. sind weg – maxaddon hat sie nicht.

## Neu in 0.9.0 – Activity Inspector komplett neu (Base-Finder wie bei maxaddon)

Der alte Activity Inspector (Spielerliste, Schacht- und Item-Alarm) ist raus. Der neue funktioniert wie
der Activity Inspector aus maxaddon – komplett neu geschrieben, ohne fremden Code und ohne Lizenzprüfung.

- **RTP-Schleife:** schickt `/rtp eu west`, `/rtp eu central`, `/rtp east`, `/rtp west`, `/rtp asia`,
  `/rtp oceania` (auswählbar) der Reihe nach, mit einstellbarer **Verzögerung** (Ticks).
  Start/Stopp per Knopf im GUI oder per Befehl **`/artp start`**, **`/artp stop`**, **`/artp status`**.
- **Base-Erkennung über Lichtdaten:** sucht künstliche Lichtquellen unter der Erde (Fackeln, Laternen,
  Glowstone …) – auch wenn der Server die Blöcke versteckt, verrät sich das Licht. Natürliches Licht
  (Lava-Seen, Glühflechten, Leuchtbeeren, Amethyst, Magma, Sculk, Trial-Kammern, Antike Städte) wird
  ignoriert. Einstellbar: Mindest-Lichtstärke, nur unter Y, nur ohne Himmelslicht, Quellen pro Chunk.
- **Markierung:** Slab über dem erkannten Chunk in der Höhe der Base, Box-Stil **Standard** oder
  **Abgerundet**, Linien-Deckkraft 0–255. Meldung oben rechts und Chat-Zeile (mit Koordinaten) beim ersten Fund.
- **Bei einem Fund während RTP:** Verbindung trennen und RTP pausieren – oder mit **Crown-Account**:
  RTP sofort stoppen, 1 s warten, `/tpahere <Name>` senden, nach dem **Timeout** weiter-RTPen
  (Timeout 0 = an der Base bleiben). Crown-Name direkt im GUI eintippen.
- **Auto-Reconnect:** nach einem unerwarteten Verbindungsabbruch automatisch neu verbinden und weiter-RTPen.
  Selbst trennen oder ein Base-Fund stoppen das RTP.
- Optional: RTP-Status oben in der Bildschirmmitte (nächste Region, Countdown).

Außerdem: Beim Welt- bzw. Serverwechsel (z. B. nach RTP in eine andere Welt oder Reconnect) gingen bisher
manchmal die ersten Chunks für Chunk Finder und Block ESP verloren – behoben.

## Neu in 0.8.0 – große Überarbeitung

**Überall**
- **Markierungen sitzen jetzt exakt:** ESP, Block ESP, Chunk Finder und Nametags benutzen dieselbe
  Kamera-Matrix wie Minecraft. Sprint-FOV, Tränke, Kamerawackeln und Schaden-Neigung verschieben
  nichts mehr (vorher „Bekannte Grenze“). Anzeige im ESP unter Extras → „Kamera-Abgleich: Exakt“.
- **GUI:** Zahlen-Einstellungen sind jetzt **Schieberegler** (klicken oder ziehen), jede Kachel zeigt
  einen **Live-Status** („2 Spieler in Sicht“, „3 verdächtige Chunks“ …) und ihre Taste,
  **Rechtsklick auf eine Kachel** schaltet das Modul direkt an/aus, Seiten gleiten weich herein,
  Scrollen ist geglättet, neuer Knopf **„Zurücksetzen“** (zweimal klicken) pro Modul.
- **Eigene Taste je Modul** (Optionen → Steuerung), beim Umschalten kommt eine kurze Meldung.
- **Meldungen** rücken weich nach, gleiche Meldungen werden zusammengefasst („×3“).
- Ein Fehler in einem Modul bringt nie mehr das Spiel zum Absturz – es gibt eine Meldung.
- Einstellungen werden absturzsicher gespeichert.

**Activity Inspector** (in 0.9.0 ersetzt)
- Neues HUD: eine Karte pro Spieler mit Lebensbalken, **„Was er gerade macht“** (baut *Stein* ab,
  Elytra, schwimmt, schleicht, sprintet, isst/benutzt, reitet, schläft, AFK), **Richtungspfeil**
  zu ihm, gehaltenes Item und Rüstung als **Icons**.
- Größe, max. Anzahl Spieler und neue Position „Links Mitte“ einstellbar.
- Schacht- und Item-Meldungen enthalten die Himmelsrichtung (z. B. „NO“). Zerfallendes Laub und
  Pflanzen lösen keinen Schacht-Alarm mehr aus.

**ESP**
- Spieler-Farbe nach Abstand (optional), Lebensbalken im 2D-Modus, Geräusch-Orte pulsieren kurz.
- Item-Namen: höchstens die 40 nächsten, damit große Haufen nicht alles zukleistern.

**Chunk Finder**
- Neue Verdachtsfälle: **Live-Abbau** (Blöcke, die andere gerade abgebaut haben), **Baublöcke**
  (Beton, Glas, Wolle, Teppich …) und **Felder & Pfade**.
- **Mini-Radar** (optional): Karte der Chunks um dich, verdächtige leuchten türkis.
- Meldung mit Himmelsrichtung; jeder Chunk wird **nur einmal** gemeldet, auch wenn du weggehst und
  wiederkommst (optional erneut, wenn die Punkte stark steigen).
- Schneller: Scans laufen mit Zeitbudget, Block-Kategorien werden zwischengespeichert.

**Freecam**
- Klicks, Abbauen und Benutzen werden blockiert, die eigene Hand ausgeblendet (wie bei Meteor).
- Weiches Anfahren/Bremsen, Anzeige oben (Position, Abstand, Tempo), Knopf „Kamera zurück zu dir“.

**Block ESP**
- Zusammenhängende Blöcke (Erzadern, Doppelkisten, Betten) bekommen **einen gemeinsamen Umriss**
  ohne innere Kanten – wie bei Meteor. Tracer nur einer pro Gruppe.
- Abgebaute/neu gesetzte Blöcke werden **sofort** übernommen statt erst beim Neu-Scan.
- Neu: Lapis, Redstone-Erz, Öfen & Werkbänke, Endportal-Rahmen. In der Ferne leicht ausgeblendet.

**Nametags**
- Rüstung und Items als **Icons mit Haltbarkeit** über dem Namen (wie bei Meteor),
  Leben als Zahl/Balken/beides, optional Ping.

## Neu in 0.3.0

- **ESP wie bei Meteor:** Modus Box (3D), 2D oder Leuchten (Umriss), Form Linien/Flächen/beides,
  Füllung in %, Linienstärke, Farben je Entity-Art (Spieler orange, Monster, Tiere, Wassertiere,
  Fledermäuse, Items, Sonstiges), Verblassen in der Nähe, anvisiertes Ziel hervorheben,
  Tracers zu Körper/Kopf/Füßen.
- **Freecam (F6):** Kamera fliegt frei, dein Spieler bleibt stehen und ist sichtbar.
  WASD, Springen = hoch, Schleichen = runter, Sprinten = 3× schneller.
  Geht automatisch aus bei Schaden, Tod oder Weltwechsel (einstellbar).
- **Block ESP:** Diamanten, Antiker Schutt, Smaragd, Gold, Eisen, Spawner, Kisten & Fässer,
  Shulker, Ender-Kiste, Betten, Nether-Portal – jeweils eigene Farbe, Linien/Flächen,
  Tracers, Reichweite, Maximalanzahl. Nahe Chunks werden alle 2 s aktualisiert.
- **Chunk Finder:** zeigt die genauen Fundstellen (kleine türkise Boxen), erkannte Gänge
  (wie TunnelESP), Tracer zu Funden, Flächen-Markierung, Aufschlüsselung je Chunk
  („Deepslate, Redstone“) in Label, Meldung und Fundliste, einstellbare Tiefe für die Gang-Suche.
- **Einstellungen werden gespeichert** (config/obsidianclient.properties).
- Alles ist jetzt in echten Bildschirm-Pixeln gezeichnet → dünnere, saubere Linien.

## Bekannte Grenzen

- Falls ein anderes Mod (z. B. Shader) die Kamera-Matrix ersetzt, rechnet der Client automatisch
  wie früher aus dem FOV („Kamera-Abgleich: Näherung“ im ESP).
- Falls der Build einen Fehler zeigt: Screenshot vom roten Schritt schicken.
