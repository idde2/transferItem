# transferItem

Ein PaperMC-Plugin (Java 21, Paper API `1.21.11`) zum Übertragen von **Items** und **Redstone-Signalen** zwischen zwei frei wählbaren Positionen (`pos1` → `pos2`) – auch **weltübergreifend** (Cross-World).

## Features

- **Item-Transfer (`pos1` → `pos2`)**
  - **Gedroppte Items**: Items auf dem Boden bei `pos1` werden automatisch nach `pos2` teleportiert (oder direkt in einen dort stehenden Container wie Truhe/Trichter/Fass gelegt).
  - **Container-zu-Container**: Steht an beiden Positionen ein Container, werden Items automatisch übertragen (inkl. `min`-Batch- und `keep`-Restmengenberechnung über das gesamte Quell-Inventar).
  - **Spezial-Inventare (Öfen & Braustände)**: Bei `Furnace`, `BlastFurnace`, `Smoker` und `BrewingStand` werden als Quelle nur fertige Output-/Potion-Slots entnommen und als Ziel Fuel, Input/Ingredient bzw. Tränke gezielt in die richtigen Slots einsortiert.
  - **Overflow-Verhalten & Durchsatz-Limit**: Pro Portal konfigurierbares Overflow-Verhalten (`WAIT`, `DROP`, `TRASH`), wenn alle Ziele voll sind, sowie ein persönliches Durchsatz-Limit (`maxItemsPerCycle`, optional mit Server-Cap).
  - **Bidirektional**: Optional pro Portal aktivierbar (`pos1` ↔ `pos2`, für Items, Entities und Redstone).
- **1-zu-N Routing & Load-Balancing**:
  - Ein Portal kann mehrere Zielpositionen besitzen (`pos2` + beliebige Extra-Ziele).
  - Unterstützt **Single**, **Round-Robin**, **Weighted Round-Robin** (gewichtete Verteilung) und **Priority / Overflow** (nächstes Ziel, wenn voll).
  - Gedroppte Item-Stacks werden bei Round-Robin automatisch auf alle Ziele verteilt.
  - Redstone-Signale an `pos1` werden automatisch an alle geladenen Ziele gleichzeitig übertragen.
- **Redstone-Signal-Transfer (`pos1` → `pos2` / alle Ziele)**
  - Überträgt exakte analoge Redstone-Signalstärken (**0–15**) von `pos1` nach `pos2` bzw. an alle konfigurierten Ziele (unterstützt u. a. Redstone-Leitungen, Hebel, Knöpfe, Redstone-Lampen und Blöcke, bei bidirektionalen Portalen in beide Richtungen ohne Selbst-Latching).
  - Virtuell platzierte Redstone-Blöcke sind gegen Abbau geschützt und werden beim Pausieren, Blockieren per Gate, Entfernen oder Reload sauber zurückgesetzt.
- **Bedingte Portale (Redstone-Gate)**
  - Ein optionaler Steuerblock (`gate`) steuert per Redstone-Signal, ob das Portal aktiv oder pausiert ist (wird bei der Wireframe-Vorschau rot markiert).
- **Entity-Transfer (Minecarts & XP-Orbs)**
  - Optional pro Portal aktivierbar: teleportiert Minecarts und XP-Orbs von `pos1` nach `pos2` (mit Cooldown-Schutz).
- **On-Demand Chunk-Loading & Smart-Sleeping**
  - Kommt ein Item an `pos1` an und der Ziel-Chunk bei `pos2` ist entladen, wird der Ziel-Chunk automatisch geladen (bis zum konfigurierbaren Limit `maxTemporaryLoadedChunks`) und nach **16 Sekunden** ohne weiteren Transfer wieder entladen.
  - Inaktive Portale legen sich kurzzeitig schlafen (500 ms) und werden durch Item-/Container-Events (per Chunk-Spatial-Index in $O(1)$) sofort wieder geweckt.
- **Erweiterte Item-Filter & Presets**
  - Pro Portal können Materialien, **Minecraft-Tags** (z. B. `#minecraft:logs`), **exaktes NBT/Component-Matching** (per Hand-Item mit `addnbt` oder Shift-Klick im Filter-GUI), **Haltbarkeit** (`ANY` / `FULL_ONLY` / `DAMAGED_ONLY`), **Nur-Verzaubert**, **Name/Lore-Regex**, **Mindestmengen** (`min`) und **Restmengen in der Quelle** (`keep`) konfiguriert werden.
  - Filter lassen sich als **Presets** speichern, **importieren/exportieren** (auch direkt im GUI) und auf andere Portale anwenden (8 Standard-Presets inklusive).
- **Trust-System & Region-Schutz**
  - Besitzer können andere Spieler per `trust` / `untrust` berechtigen, Portale zu nutzen und zu bearbeiten (Löschen bleibt beim Besitzer/Admin).
  - Optionale Soft-Depend-Integration für **WorldGuard** und **GriefPrevention** prüft Baurechte an Quell- und Zielposition.
- **Portal-Gruppen / Kanäle**
  - Portale können einem gemeinsamen Kanal (`channel`) zugeordnet werden.
- **Wireframe-Vorschau**
  - Blendet Partikel-Boxen direkt an `pos1`, `pos2`, Extra-Zielen und dem `gate` ein, um Portal-Endpunkte schnell zu finden.
- **Asynchrones Speichern & Automatische Backups**
  - Alle Portaldaten und Statistiken (`transferredItems` per Dirty-Flag alle 30s) werden in `data.json` asynchron gespeichert; vor Änderungen wird täglich ein rotierendes Backup unter `backups/data-YYYY-MM-DD.json` angelegt.
- **Developer-API & Metrics**
  - Eigene Bukkit-Events (`PortalCreateEvent`, `PortalDeleteEvent`, `PortalTransferItemEvent`) sowie optionale **bStats**-Integration.

---

## Befehle

Alle Funktionen sind über **`/portal`** (Aliase: `/pm`, `/portalmanager`) erreichbar:

| Befehl | Beschreibung |
| :--- | :--- |
| `/portal` oder `/portal gui` | Öffnet das Portal-GUI-Menü |
| `/portal create <Name> <X1> <Y1> <Z1> [<X2> <Y2> <Z2>]` | Erstellt ein Portal (unterstützt `~` für relative Koordinaten) |
| `/portal list [all]` | Listet eigene Portale auf (`all` für alle Server-Portale mit `pm.admin`) |
| `/portal info <Name>` | Zeigt Details, Positionen, Filter und übertragene Items |
| `/portal preview <Name> [pos1\|pos2\|box]` | Zeigt die Wireframe-Vorschau an den Portal-Blöcken |
| `/portal delete <Name>` | Löscht ein Portal |
| `/portal clone <Quelle> <NeuerName>` | Klont ein Portal inkl. Filter & Routing (startet deaktiviert) |
| `/portal modify <Name> setpos1 <X> <Y> <Z>` | Setzt `pos1` (auch in einer anderen Welt) |
| `/portal modify <Name> setpos2 <X> <Y> <Z>` | Setzt `pos2` (auch in einer anderen Welt) |
| `/portal modify <Name> bounds <X1> <Y1> <Z1> <X2> <Y2> <Z2>` | Setzt beide Positionen in der aktuellen Welt |
| `/portal modify <Name> rename <NeuerName>` | Benennt ein Portal um |
| `/portal modify <Name> toggle <enabled\|items\|redstone\|bidirectional\|minecarts\|xporbs\|nbt>` | Schaltet Portal-Optionen um |
| `/portal modify <Name> filter <add\|remove\|addnbt\|clearnbt\|clear\|mode\|addtag\|removetag\|min\|keep> [...]` | Verwaltet Material-, Tag-, exakte NBT- (Haupthand) und Mengen-Filter |
| `/portal modify <Name> target <add <X> <Y> <Z> [Gewicht]\|remove <Index>\|list\|clear\|mode <single\|round_robin\|weighted_round_robin\|priority_overflow>>` | Verwaltet 1-zu-N Ziele & Routing-Modus |
| `/portal modify <Name> gate <X> <Y> <Z>\|clear` | Setzt oder entfernt das Redstone-Gate |
| `/portal modify <Name> channel <KanalName\|none>` | Ordnet das Portal einem Kanal zu |
| `/portal modify <Name> overflow <wait\|drop\|trash>` | Legt das Verhalten bei vollen Zielen fest |
| `/portal modify <Name> ratelimit <Anzahl>` | Begrenzt Items pro Zyklus (`0` = unbegrenzt) |
| `/portal modify <Name> trust\|untrust <Spieler>` | Fügt Trusted-Spieler hinzu oder entfernt sie |
| `/portal modify <Name> durability <any\|full_only\|damaged_only>` | Filtert nach Item-Haltbarkeit |
| `/portal modify <Name> enchanted` | Schaltet den Verzauberungs-Filter um |
| `/portal modify <Name> regex <Pattern\|clear>` | Filtert nach Item-Name oder Lore per Regex |
| `/portal channel <KanalName>` | Listet alle Portale eines Kanals auf |
| `/portal preset <save\|apply\|list\|export\|import> [...]` | Verwaltet, exportiert & importiert Filter-Presets |
| `/portal monitor` oder `/portal stats` | Zeigt Tick-Performance, schlafende Portale & Top-Portale |
| `/portal reload` | Lädt `data.json` neu und startet den Transfer-Task neu (`pm.admin`) |

---

## Berechtigungen

- Alle Standard-Befehle und das Portal-GUI sind standardmäßig für alle Spieler verfügbar.
- **`pm.admin`** *(Standard: `op`)*: Erlaubt Vollzugriff auf Portale aller Spieler (im GUI über die `SERVER`-Ansicht, über `/portal list all` sowie bei `info`, `preview`, `modify`, `delete` und `preset`).

---

## GUI-Bedienung

1. **`/portal`** öffnet die **Portal-Übersicht** (mit **Pagination**, **Sortierung** `NAME` / `STATUS` / `TRANSFERS` / `WORLD` und Filter-Umschalter `ALL` / `ACTIVE` / `PAUSED` / `CHANNEL` sowie `SERVER` für `pm.admin`).
2. Ein Klick auf ein Portal öffnet das **Detail-Menü** (Info, Wireframe-Vorschau, Klonen, Bearbeiten, Löschen).
3. Im **Edit-Menü** lassen sich:
   - `pos1` und `pos2` interaktiv per Block-Klick in der Welt setzen sowie `gate` und `Extra-Ziele` per Blickrichtung hinzufügen,
   - Status (`Aktiv`/`Pausiert`), `Item-Transfer`, `Redstone-Transfer`, `Bidirektional`, `Minecart-/XP-Orb-Transfer`, `NBT-Matching`, `Routing`, `Overflow-Modus`, `Durchsatz-Limit`, `Trusted-Spieler` und `Filter-Modus` per Klick umschalten,
   - das **Extra-Ziele-Untermenü** öffnen (Gewichte pro Ziel anpassen oder einzelne Ziele entfernen),
   - das **Preset-Menü** öffnen (inkl. Base64-Export/Import per Chat),
   - das **Filter-Inventar** öffnen (Normal-Klick fügt ein Material hinzu, **Shift-Klick** speichert das Item exakt inkl. NBT/Components; oben lassen sich Haltbarkeit, Verzauberung und Name/Lore-Regex einstellen).

---

## Konfiguration (`plugins/transferItem/data.json`)

- `debugWireframe` (`true`/`false`): Aktiviert/deaktiviert die Wireframe-Vorschau beim Erstellen.
- `wireframeDurationTicks` (Standard: `100`): Anzeigedauer der Partikel-Vorschau in Ticks (`20` Ticks = 1 Sekunde).
- `transferPeriodTicks` (Standard: `2`): Intervall in Ticks, in dem Portale geprüft werden.
- `maxTemporaryLoadedChunks` (Standard: `32`): Maximale Anzahl gleichzeitig temporär geladener Ziel-Chunks.
- `maxItemsPerCycleCap` (Standard: `0`): Globales Maximum an Items pro Transfer-Zyklus und Portal (`0` = unbegrenzt).

---

## Build

```bash
mvn clean package
```

Die fertige `.jar`-Datei liegt anschließend im Ordner `target/`.


(readme.md mit Ki erstellt)
