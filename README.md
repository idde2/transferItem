# transferItem

Ein PaperMC-Plugin (Java 21, Paper API `1.21.11`) zum Übertragen von **Items** und **Redstone-Signalen** zwischen zwei frei wählbaren Positionen (`pos1` → `pos2`) – auch **weltübergreifend** (Cross-World).

## Features

- **Item-Transfer (`pos1` → `pos2`)**
  - **Gedroppte Items**: Items auf dem Boden bei `pos1` werden automatisch nach `pos2` teleportiert (oder direkt in einen dort stehenden Container wie Truhe/Trichter/Fass gelegt).
  - **Container-zu-Container**: Steht an beiden Positionen ein Container, werden Items automatisch übertragen.
  - **Bidirektional**: Optional pro Portal aktivierbar (`pos1` ↔ `pos2`).
- **Redstone-Signal-Transfer (`pos1` → `pos2`)**
  - Überträgt Redstone-Signale von `pos1` nach `pos2` (unterstützt u. a. Redstone-Leitungen, Hebel, Knöpfe, Redstone-Lampen und Blöcke).
- **On-Demand Chunk-Loading**
  - Kommt ein Item an `pos1` an und der Ziel-Chunk bei `pos2` ist entladen, wird der Ziel-Chunk automatisch geladen und nach **16 Sekunden** ohne weiteren Transfer wieder entladen.
- **Item-Filter (Whitelist / Blacklist)**
  - Pro Portal können Materialien gefiltert werden – entweder per Command oder bequem über das **GUI-Filter-Inventar**.
- **Wireframe-Vorschau**
  - Blendet Partikel-Boxen direkt an `pos1` und `pos2` ein, um Portal-Endpunkte schnell zu finden.
- **Asynchrones Speichern**
  - Alle Portaldaten und Statistiken (`transferredItems`) werden in `data.json` asynchron gespeichert.

---

## Befehle

Alle Funktionen sind über **`/portal`** (Aliase: `/pm`, `/portalmanager`) erreichbar:

| Befehl | Beschreibung |
| :--- | :--- |
| `/portal` oder `/portal gui` | Öffnet das Portal-GUI-Menü |
| `/portal create <Name> <X1> <Y1> <Z1> [<X2> <Y2> <Z2>]` | Erstellt ein Portal (unterstützt `~` für relative Koordinaten) |
| `/portal list` | Listet alle eigenen Portale auf |
| `/portal info <Name>` | Zeigt Details, Positionen, Filter und übertragene Items |
| `/portal preview <Name> [pos1\|pos2\|box]` | Zeigt die Wireframe-Vorschau an den Portal-Blöcken |
| `/portal delete <Name>` | Löscht ein Portal |
| `/portal modify <Name> setpos1 <X> <Y> <Z>` | Setzt `pos1` (auch in einer anderen Welt) |
| `/portal modify <Name> setpos2 <X> <Y> <Z>` | Setzt `pos2` (auch in einer anderen Welt) |
| `/portal modify <Name> bounds <X1> <Y1> <Z1> <X2> <Y2> <Z2>` | Setzt beide Positionen in der aktuellen Welt |
| `/portal modify <Name> rename <NeuerName>` | Benennt ein Portal um |
| `/portal modify <Name> toggle <enabled\|items\|redstone\|bidirectional>` | Schaltet Portal-Optionen um |
| `/portal modify <Name> filter <add\|remove\|clear\|mode> [<Material\|whitelist\|blacklist>]` | Verwaltet den Item-Filter |

---

## GUI-Bedienung

1. **`/portal`** öffnet die **Portal-Übersicht** (bis zu 28 Portale pro Seite).
2. Ein Klick auf ein Portal öffnet das **Detail-Menü** (Info, Wireframe-Vorschau, Bearbeiten, Löschen).
3. Im **Edit-Menü** lassen sich:
   - `pos1` und `pos2` interaktiv per Block-Klick in der Welt setzen,
   - Status (`Aktiv`/`Pausiert`), `Item-Transfer`, `Redstone-Transfer`, `Bidirektional` und `Filter-Modus` per Klick umschalten,
   - das **Filter-Inventar** öffnen (Items aus dem eigenen Inventar per Klick hinzufügen, im Filter-Menü per Klick wieder entfernen).

---

## Konfiguration (`plugins/transferItem/data.json`)

- `debugWireframe` (`true`/`false`): Aktiviert/deaktiviert die Wireframe-Vorschau beim Erstellen.
- `wireframeDurationTicks` (Standard: `100`): Anzeigedauer der Partikel-Vorschau in Ticks (`20` Ticks = 1 Sekunde).
- `transferPeriodTicks` (Standard: `2`): Intervall in Ticks, in dem Portale geprüft werden.

---

## Build

```bash
mvn clean package
```


(readme.md mit Ki erstellt)
Die fertige `.jar`-Datei liegt anschließend im Ordner `target/`.

