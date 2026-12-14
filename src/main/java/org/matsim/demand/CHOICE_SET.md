# Choice-Sets: Auto, Bahn, Flug

Main-Klasse in IntelliJ: `org.matsim.demand.CreateChoiceSet`.
Program arguments: das Eingabeverzeichnis, zum Beispiel:

```text
/Users/gregorr/Documents/work/respos/shared-svn/projects/matsim-germany/matsim-germany/input/
```

`RunGermany.prepareScenario` lädt `germanyConfig.xml`, die Plans und Flugdaten
aus diesem Verzeichnis und ergänzt dieselben Straßen- und Bahndaten wie `RunGermany`.
Der TripRouter verwendet das fertig konfigurierte Szenario.
Es braucht keine Ausgabe-Config oder Config-Kopie. Netz, Einrichtungen, Personen
und vorhandene Fahrzeuge werden gemeinsam verwendet.
Fehlende Autos werden gemäß `qsim.vehiclesSource` ergänzt und per Routing-Anfrage
übergeben; die Personenattribute bleiben unverändert, auch beim Flughafenzugang.

Aus einer bestehenden Run-Klasse geht auch `CreateChoiceSet.create(scenario)`;
bei vollständig konfigurierten Eingabedateien weiterhin `CreateChoiceSet.create(config)`.

Die Bahnsuche erlaubt lokalen ÖV zum Bahnhof, vom Bahnhof und beim Umsteigen.
Ein Bahnplan muss mindestens eine fahrplanmäßige Bahnetappe enthalten. Liefert die
erste Suche keine gültige Bahnroute, sucht der Router erneut nur mit Bahnlinien.
Bei der Flugsuche sind nur Fluglinien als Linienverkehr zugelassen.
Der Export verwendet SwissRailRaptor und Freeflow-Autoreisezeiten.
Ausgeschlossene ÖV-Modi erhalten eine hohe endliche Routing-Strafe, auch bei null
Sekunden Fahrzeit; gemischte Bahn-/Flug-Fallbacks werden nicht exportiert.
Range Queries sind deaktiviert: jede Alternative startet zur Abfahrt im Eingabeplan.
Es wird eine ausgewählte OD-Fahrt mit definierter Abfahrt pro Person erwartet.

Unter `<Eingabeverzeichnis>/Output/choice-set/` entstehen:

* `choice-plans.xml.gz`: alle Personen mit verfügbaren Auto-, Bahn- und Flugplänen.
  Alle Personen- und ausgewählten Planattribute bleiben erhalten; alte Scores werden verworfen.
* `choice-set.csv`: eine Zeile pro Person mit beobachteter Wahl, Verfügbarkeit,
  Reisezeit in Sekunden und Distanz in Metern für jede Alternative.
  Alle Attribute stehen unter `person_attribute:` bzw. `plan_attribute:`.
  MATSim-Konverter erhalten auch Fahrzeugzuordnungen, Maps und Arrays im CSV.

Reisezeiten enthalten Zu-/Abgang, Wartezeiten und Zwischenaktivitäten.
Es werden keine Geldkosten berechnet. Reine Fußweg-Fallbacks gelten nicht als Bahn oder Flug.
Die Config bestimmt die Ausgaberegeln; zusätzliche Prüfungen der gerouteten Daten entfallen.

`CreateDemand` übernimmt die im Quellcode bekannten VP-Merkmale `vp.originZone`,
`vp.destinationZone`, `vp.sourceMode`, `vp.purposeCode`, `vp.sourceColumn`,
`vp.annualTrips` und `vp.sample`. Weitere Felder wurden ohne Eingabedaten nicht unterstellt.
`MIV`, `Bahn`, `Luft` identifizieren die Wahl; `OESPV` und ungeroutetes `longDistancePt`
werden nicht als Bahnbeobachtung behandelt. Wahlcodes: 1=Auto, 2=Bahn, 3=Flug, 0=unbekannt.

`estimate-choice-model.R choice-set.csv ergebnisordner` schätzt ohne Kostenspalten
nur Reisezeiteffekte. Die Java-Tests verwenden ausschließlich selbst erzeugte Daten.
Mit `--cost-per-km=0.11617359,0.12890494,1.9097029` berechnet R Kosten aus der
gesamten exportierten Distanz je Alternative; Reihenfolge: Auto, Bahn, Flug.
Der Schätzer speichert aggregierte Wahlhäufigkeiten, Koeffizienten mit Standardfehlern
und Modellgüte. Für das Drei-Modi-Modell müssen alle drei beobachteten Wahlen vorliegen.

## Vier Iterationen mit fester Planmenge

`org.matsim.run.RunGermanyCalibration` startet mit demselben Eingabeverzeichnis
wie `RunGermany`. Als MATSimApplication akzeptiert sie auch
`run --config /pfad/germanyConfig.xml --output /pfad/trial-001`.
Für einen abgeschlossenen Lauf genügt in IntelliJ der Ordner mit
`output_config.xml` als Programmargument. Alternativ:
`run --config /pfad/output_config.xml --output /pfad/trial-001`.
Die Anwendung lädt die gespeicherten Pläne, Fahrzeuge, das zusammengeführte
Netz und den Fahrplan direkt aus diesem Ordner. Ein Run-ID-Präfix und die
Endungen `.xml.zst`, `.xml.gz` und `.xml` werden unterstützt.
Für das ausführbare Kalibrierungs-JAR verwende
`mvn package -DskipTests -Dmain.class=org.matsim.run.RunGermanyCalibration`.
Die Ergebnisse stehen standardmäßig unter `Output/mode-choice/`.
Nur Personen mit der ursprünglichen Wahl `MIV`, `Bahn` oder `Luft` nehmen teil.
Maßgeblich ist `vp.sourceMode`, bei älteren Daten `source_mode`. Fehlen beide,
zählt das erkennbare Hauptverkehrsmittel des ausgewählten Plans.
`OESPV` und `Rad` bleiben im vollständigen Export, sind aber vom Drei-Modi-Lauf
ausgeschlossen. Lokaler ÖV bleibt als Zubringer zur Bahn möglich.
Beim Start entsteht pro Person ein unbewerteter Plan für jedes verfügbare
Verkehrsmittel (Auto, Bahn, Flug). MATSim führt zuerst unbewertete Pläne aus.
Bei drei Plänen erhält jeder in den Iterationen 0 bis 2 einen Score.
`SelectExpBeta` zieht in Iteration 3 aus den bewerteten Plänen. Bei weniger
Alternativen beginnt diese Auswahl entsprechend früher.

Die Simulation verwendet die Zeit- und Kostenparameter der einzelnen Etappen.
Die Standardbewertung von MATSim berücksichtigt die Konstante jedes verwendeten Etappenmodus einmal pro Fahrt.
