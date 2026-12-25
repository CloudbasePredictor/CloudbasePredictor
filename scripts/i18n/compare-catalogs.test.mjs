import assert from "node:assert/strict";
import { test } from "node:test";
import {
  compareCatalogs,
  normalizedText,
  parseAndroidResources,
  parseWebCatalog,
  readCatalogs,
} from "./compare-catalogs.mjs";

test("Android resources: strings, plurals and arrays, without untranslatable ones", () => {
  const xml = `<resources>
    <!-- <string name="commented">Gone</string> -->
    <string name="save">Save</string>
    <string name="quoted">"Don\\'t &amp; stop"</string>
    <string name="url" translatable="false">https://example.org</string>
    <string name="placeholder">Altitude <xliff:g id="m">%1$d</xliff:g> m</string>
    <plurals name="days"><item quantity="one">%1$d day old</item><item quantity="other">%1$d days old</item></plurals>
    <string-array name="modes"><item>Wind</item></string-array>
  </resources>`;

  assert.deepEqual(parseAndroidResources(xml), [
    { key: "save", text: "Save" },
    { key: "quoted", text: "Don't & stop" },
    { key: "placeholder", text: "Altitude %1$d m" },
    { key: "days[one]", text: "%1$d day old" },
    { key: "days[other]", text: "%1$d days old" },
    { key: "modes[]", text: "Wind" },
  ]);
});

test("web catalog: English blocks only, joined literals and split lists", () => {
  const source = `val englishWebStrings = WebStrings(
    navMap = "Map",
    // A comment with "quotes"
    longText = "First part, " +
        "second part",
    nested = WebForecastAgeStrings(
        minutes = "{value} min old",
    ),
    list = "Sun|Mon",
)

val germanWebStrings = WebStrings(
    navMap = "Karte",
)`;

  assert.deepEqual(parseWebCatalog(source), [
    { key: "englishWebStrings.navMap", text: "Map" },
    { key: "englishWebStrings.longText", text: "First part, second part" },
    { key: "englishWebStrings.minutes", text: "{value} min old" },
    { key: "englishWebStrings.list[0]", text: "Sun" },
    { key: "englishWebStrings.list[1]", text: "Mon" },
  ]);
});

test("texts match across placeholders, case, apostrophes and spacing", () => {
  assert.equal(normalizedText("Altitude %1$d m"), normalizedText("altitude {value}  m"));
  assert.equal(normalizedText("Don’t %s"), normalizedText("Don't %1$s"));
  assert.equal(normalizedText("Loading…"), normalizedText("Loading..."));

  const result = compareCatalogs(
    [{ key: "save", text: "Save" }, { key: "db", text: "Database Error" }, { key: "dot", text: " · " }],
    [{ key: "web.save", text: "save" }, { key: "web.copy", text: "Copy link" }],
  );
  assert.equal(result.shared, 1);
  assert.deepEqual(result.androidOnly, [{ key: "db", text: "Database Error" }]);
  assert.deepEqual(result.webOnly, [{ key: "web.copy", text: "Copy link" }]);
});

test("the catalogs of the repository are found and share their common texts", () => {
  const { android, web } = readCatalogs();
  const result = compareCatalogs(android, web);

  assert.ok(android.length > 100, `Android texts: ${android.length}`);
  assert.ok(web.length > 100, `web texts: ${web.length}`);
  assert.ok(result.shared > 50, `texts on both: ${result.shared}`);
  assert.ok(!web.some(({ key }) => key.startsWith("german")), "only the English catalogs are read");
});
