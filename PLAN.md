# Crimp360 – Implementierungsplan

## Ziel

Entwickle die eigenständige Android-App **Crimp360** für geführtes Hangboard-Training. Das zentrale Element ist ein interaktives 3D-Modell des vorhandenen Captain Fingerwood 180. Die App führt automatisch durch frei konfigurierbare Trainingspläne und zeigt die vom Plan definierte, symmetrische Griff- und Fingerposition mit stilisierten 3D-Händen. Trainingsdaten und Einstellungen bleiben lokal. Keine Benutzerkonten, Cloud, Web-App oder iOS-Version.

## Vorhandene Referenzen

- Hangboard: https://github.com/philipthamm/vehicle-models-3d/tree/main/models/captain-fingerwood-180 (vorhandenes Modell, inklusive Animation der beiden Stellungen). Vorhandene Geometrie, Materialien und Animationen wiederverwenden; nicht neu modellieren. Modell lokal mit der App ausliefern, keinen Zugriff auf das private Repository zur Laufzeit voraussetzen.
- Android-App als UI- und Update-Referenz: https://github.com/philipthamm/NetworkCheck
- Dort insbesondere `AppUpdates.kt`, `ReleaseUpdate.kt`, `MainActivity.kt`, `HomeScreen.kt` und die README untersuchen. Die obere rechte Menüleiste mit Settings links vom GitHub-Icon, Versionsanzeige, Update-Markierung und Update-Funktion möglichst identisch übernehmen. Links, Paketname, Signierung und Release-Konfiguration für die neue App anpassen.

## Bedienkonzept

### Hauptansicht

- Möglichst bildschirmfüllendes, frei dreh- und zoombares 3D-Modell.
- Training auswählen und direkt starten; letzter verwendeter Plan leicht erreichbar.
- Zugang zu Trainingsplänen und Historie, ohne die Modellansicht mit Menüs zu überladen.
- Oben rechts Settings- und GitHub-Icon wie bei NetworkCheck.
- App-Name: **Crimp360**. Logo: PT-Logo im Stil der anderen Apps, kombiniert mit einem passenden Boulder-/Kletter-Icon. Das Logo soll schlicht, klar und konsistent mit den vorhandenen PT-Apps wirken.

### 3D-Visualisierung

- Heller, minimalistischer Stil; Holzoptik des vorhandenen Modells beibehalten.
- Linke und rechte Hand als einfache, stilisierte 3D-Modelle, nicht fotorealistisch. Finger einzeln positionierbar, unbenutzte Finger plausibel außerhalb der Grifffläche. Beide Hände verwenden dieselbe Griffmuldenart bzw. -tiefe, Fingerkombination und Grifftechnik; ihre Positionen werden automatisch spiegelbildlich an den passenden Griffen des Boards gesetzt.
- Griffe des realen Boards eindeutig identifizieren und nach Griffmuldenart bzw. -tiefe zu symmetrischen Griffpaaren zusammenfassen. Für jedes Griffpaar geeignete Kontaktpunkte, Board-Stellung und Kameraperspektiven definieren. Nur tatsächlich vorhandene und überprüfte Grifftiefen anbieten.
- Beide Hangboard-Stellungen im Modell berücksichtigen, sofern sie für unterschiedliche Griffe relevant sind. Die App zeigt einen notwendigen physischen Stellungswechsel vor dem nächsten Halten an und wartet bei Bedarf auf Bestätigung.
- In der Trainingsansicht automatische, weiche Kamerafahrten: beide Hände und alle verwendeten Finger gut sichtbar halten. Keine verdeckten Kontaktpunkte oder offensichtlich durch das Holz laufenden Finger.
- Trainingsplaneditor nutzt dasselbe 3D-Modell und dieselben Griffdefinitionen wie das Training.
- Weitere Hangboard-Modelle sollen später durch eigene Modell- und Griffdefinitionen ergänzt werden können. In Version 1 ausschließlich Captain Fingerwood 180.

### Trainingsplaneditor

- Liste vorhandener Trainingspläne; erstellen, benennen, duplizieren, bearbeiten und löschen.
- Ein Plan besteht aus geordneten Übungen. Übungen können eingefügt, verschoben, dupliziert und gelöscht werden.
- Je Übung: Griffmuldenart bzw. -tiefe, aktive Finger (Daumen, Zeige-, Mittel-, Ring- und kleiner Finger), Griffart bzw. Grifftechnik (z. B. Open Hand, Half Crimp, Full Crimp), Zusatzgewicht in kg (0 = Körpergewicht; optional negative Werte zur Kennzeichnung einer Entlastung), Haltezeit, Pausenzeit, Wiederholungen, Sätze und Satzpause. Alle Griff- und Fingerparameter gelten gemeinsam für beide Hände. Keine getrennte Handkonfiguration und keine einhändigen Übungen in Version 1.
- Griffmuldenart bzw. -tiefe einmal auswählen, wahlweise direkt am 3D-Modell oder aus einer kompakten Auswahl. Die Fingerkombination und Grifftechnik ebenfalls nur einmal festlegen. Die App bestimmt automatisch das entsprechende linke und rechte Griffpaar und positioniert beide 3D-Hände passend. Änderungen sofort am Modell anzeigen. Keine manuelle Positionierung einzelner Hände erforderlich.
- Ungültige Kombinationen und Zeitwerte erkennen; nicht jede beliebige Fingerkombination als anatomisch passende Haltung darstellen. Gesamtdauer vor dem Start berechnen.
- Mindestens ein editierbarer Beispielplan zur Demonstration der App, ohne individuelle Trainingsempfehlung.
- Zusatzgewicht und Grifftechnik sind feste Bestandteile des Editors. Eine individuelle Übungsbeschreibung ist optional und keine Voraussetzung für Version 1.

### Geführtes Training

- Plan wählen und starten. Vorbereitungscountdown, Haltephase, Wiederholungspausen, Satzpausen und Übungswechsel vollständig automatisch ausführen.
- Aktuelle Phase, verbleibende Zeit, Satz/Wiederholung, aktueller Griff, Grifftechnik, Zusatzgewicht und Trainingsfortschritt jederzeit anzeigen. Countdown auch aus Abstand gut lesbar.
- Während der Pause kommende Griffposition und gegebenenfalls nötigen Stellungswechsel anzeigen.
- Eindeutige akustische Signale mit angenehmem, weichem Toncharakter, kein schrilles Fiepen. In den letzten 3 Sekunden vor Phasenende jeweils ein kurzer Piepton pro Sekunde; bei 0 Sekunden ein längerer, klar unterscheidbarer Beep. Dieses Verhalten mindestens für Haltephasen und relevante Countdowns verwenden. Ton abschaltbar; optional Vibration.
- Pause/Fortsetzen, vorheriger/nächster Schritt, Überspringen und vorzeitiges Beenden. Navigation muss Timer, 3D-Ansicht und Fortschritt konsistent aktualisieren.
- Display während des Trainings eingeschaltet lassen. Bei Unterbrechung durch Android keine unbemerkte Fortsetzung eines aktiven Halteintervalls; beim Zurückkehren einen klaren Zustand anzeigen.
- Am Ende Zusammenfassung anzeigen. Abgebrochene und übersprungene Intervalle nicht als erfolgreich absolviert werten.

### Historie und Statistik

- Training mit Datum, Planname, tatsächlicher Trainingsdauer, absolvierten Übungen, Wiederholungen, Haltezeiten, Griffmuldenart/-tiefe, Fingerkombination, Grifftechnik und verwendetem Zusatzgewicht lokal protokollieren.
- Abgeschlossene und abgebrochene Einheiten unterscheiden, übersprungene Schritte erfassen. Historische Daten behalten, wenn ein Plan später geändert oder gelöscht wird.
- Trainingskalender, chronologische Historie und Detailansicht einzelner Einheiten.
- Statistik über Trainingshäufigkeit, kumulierte Haltezeit, Trainingsdauer sowie Entwicklung des Zusatzgewichts je Plan, Griffmuldenart/-tiefe und Grifftechnik. Nur vergleichbare Griff- und Fingerkombinationen gegenüberstellen. Zeitdaten sind keine direkte Kraftmessung.
- Lokale Daten bleiben nach Neustart und App-Update erhalten. JSON-Import und -Export für einzelne Trainingspläne sowie für die gesamte Plan- und Trainingshistorie sind Pflichtfunktionen. Dateien lokal über Android auswählen, speichern oder teilen. Formatversion und Inhalte beim Import prüfen; bestehende Daten nicht ohne Bestätigung überschreiben, Duplikate nachvollziehbar behandeln. Import und Export funktionieren offline, ohne Benutzerkonto oder Cloud.

### Einstellungen und Updates

- Einstellungen und GitHub-Icon optisch und funktional an NetworkCheck angleichen.
- Aktuelle App-Version, automatische Update-Prüfung beim Start, Update-Hinweis am GitHub-Icon, manuelle Prüfung und konfigurierbare automatische Downloads gemäß Vorlage.
- Signierte Releases und Integritätsprüfung vor Installation aus der Vorlage übernehmen; reguläre Android-Installationsfreigaben respektieren. Ein Update darf kein laufendes Training unterbrechen.
- Training und Historie funktionieren ohne Internet. Netzwerk nur für ausdrücklich vorgesehene Funktionen wie Release-Abfrage bzw. GitHub-Link nutzen.

## Design

Hell, minimalistisch, hochwertige 3D-Darstellung im Vordergrund. Branding ebenfalls reduziert und sauber halten. Neutraler Hintergrund, zurückhaltende Farben, klare Schrift, dezente überlagerte Bedienelemente. Während des Trainings große Zeitdarstellung und einfach erreichbare Bedienelemente. Smartphone und Tablet berücksichtigen, Hoch- und Querformat sinnvoll unterstützen. Keine unnötigen Dashboards oder Animationen, die von der Griffposition ablenken.

### Verbindliche UI-Regeln – maximale visuelle Reduktion

- So wenig Text wie möglich: ausschließlich Informationen anzeigen, die für die aktuelle Aufgabe notwendig sind. Keine Begrüßungen, Untertitel, erklärenden Einleitungen, Werbetexte, Funktionsbeschreibungen oder dekorativen Textblöcke.
- App-Branding minimal halten: Name **Crimp360** und das PT-/Boulder-Logo gezielt einsetzen, aber nicht dominant oder dekorativ überfrachten. Keine zusätzlichen Schmuckelemente im Branding.
- Keine doppelten Überschriften oder redundanten Beschriftungen. Ein Seitentitel höchstens einmal und nur, wenn er zur Orientierung notwendig ist. Keine Wiederholung von Informationen in Header, Karte und Inhaltsbereich.
- Keine dekorativen Icons, Emojis, Illustrationen, Badges oder willkürlichen Symbole. Nur allgemein verständliche, funktionale Icons verwenden (z. B. Wiedergabe, Pause, Zurück, Weiter, Einstellungen und GitHub gemäß NetworkCheck). Bei uneindeutigen Aktionen lieber eine kurze Beschriftung als ein unbekanntes Icon. Keine sichtbaren Textlabels zusätzlich zu selbsterklärenden Icons; barrierefreie Accessibility-Labels bleiben erforderlich.
- 3D-Modell als Hauptinhalt, nicht als kleine Karte in einem Dashboard. Möglichst viel freie Bildschirmfläche für Modell und Hände. Bedienelemente nur dort einblenden, wo sie benötigt werden. Im Training ausschließlich Countdown, notwendige Status-/Griffdaten, Fortschritt und Steuerung; keine wiederholten Informationen.
- Keine unnötigen Karten, verschachtelten Container, Trennlinien, Schatten, Farbverläufe oder UI-Dekoration. Weißraum, dezente Typografie und klare visuelle Hierarchie statt zusätzlicher Gestaltungselemente.
- Im Editor kompakte Eingabefelder mit kurzen Bezeichnungen und direkter 3D-Vorschau. Statistiken mit klaren Zahlen, Einheiten und notwendigen Diagrammbeschriftungen statt erklärender Absätze.
- Erklärungen nur, wenn sie für Sicherheit, Fehlermeldungen, eine notwendige Nutzerentscheidung oder die Verständlichkeit unverzichtbar sind (z. B. erforderlicher Board-Stellungswechsel). Dann möglichst kurz und kontextbezogen. Weitere Hilfetexte nur bei tatsächlichem Bedarf und nicht dauerhaft sichtbar.
- Diese Regeln gelten für alle Ansichten und Zustände einschließlich Einstellungen, Dialogen, Leerzuständen, Historie und Trainingsabschluss. Bei jeder UI-Änderung prüfen: Kann ein Text, Icon oder Container entfernt werden, ohne Orientierung, Bedienbarkeit, Sicherheit oder Barrierefreiheit zu verschlechtern? Wenn ja, entfernen.


## Aufgabenliste für Codex

Die folgenden Aufgaben der Reihe nach abarbeiten. Nach jeder abgeschlossenen Aufgabe Checkbox aktualisieren. Technische Entscheidungen selbstständig treffen, knapp dokumentieren und keine zusätzliche umfangreiche Spezifikationsphase einführen.

### 1 – Projektgrundlage
- [ ] Referenz-Repositories prüfen und wiederverwendbare Modell- und Android-Bestandteile identifizieren.
- [ ] Eigenständiges Android-Projekt mit eigener App-ID, Build- und Teststruktur anlegen.
- [ ] Grundlayout, Navigation und reduziertes Branding gemäß Designkonzept umsetzen.
- [ ] App-Name **Crimp360** sowie PT-Logo mit passendem Boulder-Icon für Launcher, Splash/Icon-Assets und App-Bar festlegen und integrieren.
- [ ] Settings-/GitHub-Menüleiste aus NetworkCheck übertragen.
- [ ] Automatische und manuelle Release-Prüfung samt sicherer APK-Installation und eigener Release-Konfiguration übertragen.

### 2 – 3D-Modell und Hände
- [ ] Vorhandenes Hangboard-Modell lokal integrieren; Darstellung und vorhandene Animation auf Android prüfen.
- [ ] Interaktiven 3D-Viewer mit Drehen, Zoomen und passender Beleuchtung implementieren.
- [ ] Symmetrische Griffpaare nach Griffmuldenart/-tiefe und erforderlicher Board-Stellung erfassen und visuell verifizieren.
- [ ] Einfache linke und rechte 3D-Hand mit einzeln positionierbaren Fingern integrieren.
- [ ] Automatische spiegelbildliche Handpositionierung für die gewählte Griffmuldenart/-tiefe, Fingerkombination und Grifftechnik umsetzen; Fingerkontakt und Handhaltung prüfen.
- [ ] Automatische Kamerafahrten und geeignete Perspektiven für beidhändige Übungen umsetzen.
- [ ] Modell- und Griffdefinitionen so strukturieren, dass weitere Hangboards später hinzukommen können.

### 3 – Trainingspläne
- [ ] Lokale Speicherung und Verwaltung von Trainingsplänen implementieren.
- [ ] Editor für Übungsreihenfolge, Zeiten, Wiederholungen, Sätze und Zusatzgewicht erstellen.
- [ ] Vereinfachte gemeinsame Auswahl von Griffmuldenart/-tiefe, Fingerkombination und Grifftechnik erstellen und automatisch auf beide Hände anwenden; Vorschau am 3D-Modell aktualisieren.
- [ ] Vorschau, Eingabevalidierung, Dauerberechnung und Beispielplan ergänzen.

### 4 – Trainingsmodus
- [ ] Automatischen Ablauf aller Trainingsphasen mit zuverlässigem Countdown implementieren.
- [ ] 3D-Ansicht, Kamerafahrten und Vorschau auf kommende Griffe mit dem Ablauf verbinden.
- [ ] Pause, Fortsetzen, Zurück, Weiter, Skippen und Beenden implementieren.
- [ ] Signaltöne gemäß Vorgabe (ab 3 Sekunden kurzer Beep pro Sekunde, bei 0 langer Beep, angenehmer Ton) sowie Display-Wachhaltung und Android-Unterbrechungen behandeln.
- [ ] Trainingsabschluss und Zusammenfassung mit tatsächlich absolvierten Intervallen implementieren.

### 5 – Historie
- [ ] Trainingsergebnisse dauerhaft lokal speichern, einschließlich Abbrüchen und übersprungenen Intervallen.
- [ ] Kalender, Historienliste und Detailansicht erstellen.
- [ ] Fortschrittsstatistik aus tatsächlich erfassten Trainingsdaten einschließlich Zusatzgewicht und Grifftechnik implementieren.
- [ ] JSON-Import/-Export für einzelne Pläne und vollständige Plan-/Historiedaten einschließlich Formatprüfung und Duplikatbehandlung implementieren.
- [ ] Datenbeständigkeit nach Planänderung, Neustart und App-Update testen.

### 6 – Integration und Qualität
- [ ] Vollständigen Ablauf vom Erstellen eines Plans bis zur Historie testen.
- [ ] Timer und Steuerung bei Pause, Skip, Zurück und App-Unterbrechung testen.
- [ ] Automatische symmetrische 3D-Handpositionen, Grifftechniken, Fingerkombinationen, Kameraperspektiven und Board-Stellungen für sämtliche unterstützten Griffe visuell prüfen.
- [ ] JSON-Rundlauf (Export und anschließender Import), ungültige Dateien, Duplikate und Erhalt bestehender Daten testen.
- [ ] Darstellung und Leistung auf Android-Smartphone und Tablet prüfen.
- [ ] Alle Screens und Zustände visuell auf die verbindlichen Minimalismus-Regeln prüfen. Doppelte Überschriften, redundante Texte, dekorative Symbole und unnötige UI-Container entfernen; Screenshots zur Kontrolle erstellen.
- [ ] Logo, App-Name und akustische Signale auf Konsistenz mit dem reduzierten Gesamtstil prüfen.
- [ ] Offline-Funktion und Update-Integrität prüfen; sicherstellen, dass ein Update keine Trainingsdaten löscht.
- [ ] README mit Funktionsübersicht, Screenshots, Build- und Installationsanleitung erstellen.
- [ ] Installierbare APK und Release-Build vorbereiten; Veröffentlichung nur mit entsprechender Freigabe.

## Abnahmekriterien

Ein Nutzer kann die App **Crimp360** offline starten, einen eigenen Plan mit einmaliger Auswahl von Griffmuldenart/-tiefe, Fingerkombination, Grifftechnik und Zusatzgewicht pro Übung erstellen und speichern. Beide Hände werden automatisch passend dargestellt. Der Nutzer kann den Plan vollständig automatisch durchführen, alle Griffpositionen, Gewichte und Zeiten eindeutig erkennen, den Ablauf manuell steuern und anschließend die tatsächlich absolvierte Einheit in der Historie sehen. Trainingspläne und Historie können offline als JSON exportiert und wieder importiert werden. Nach einem Neustart bleiben Pläne und Ergebnisse erhalten. Die Update-Funktion entspricht der NetworkCheck-Vorlage und die 3D-Darstellung lässt sich um weitere Hangboards erweitern, ohne den Trainingsablauf neu zu implementieren. Alle Ansichten sind konsequent textarm, ohne doppelte Überschriften, dekorative Symbole oder überflüssige UI-Container. Die 3D-Darstellung dominiert die Haupt- und Trainingsansicht; alle notwendigen Aktionen und Informationen bleiben eindeutig zugänglich.

## Annahmen und noch offene Details

- Die Anforderungen sind aktualisiert: gemeinsame symmetrische Griff- und Fingerkonfiguration, Zusatzgewicht, Grifftechnik und JSON-Import/-Export gehören fest zu Version 1.
- App-Name ist fest: **Crimp360**. Logo-Vorgabe: PT-Logo wie bei den anderen Apps, ergänzt um ein passendes Boulder-/Kletter-Icon. App-Sprache, minimale Android-Version, konkrete 3D-Technik und genaue Anordnung der Navigation sind nicht festgelegt. Codex darf sinnvolle technische Defaults wählen; die App bleibt ausschließlich Android.
- Negative Gewichtswerte zur Entlastung und optionale Vibration sind sinnvolle, nicht ausdrücklich geforderte Ergänzungen. Keine zusätzlichen Funktionen wie Cloud-Sync, soziale Features oder KI-Trainingsplanung in Version 1.
