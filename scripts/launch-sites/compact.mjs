// The compact form of the launch-site tiles in the APK: without the properties the Android app never reads, minified.

// The app reads the nested `landing` object, not these copies.
const UNUSED_PROPERTIES = new Set([
  "place",
  "ffvl_site_id",
  "landing_lat",
  "landing_lng",
  "takeoff_parking_lat",
  "takeoff_parking_lng",
  "landing_parking_lat",
  "landing_parking_lng",
]);

// Orientation ratings and activity flags where "0" means the same to the app as a missing value.
const ZERO_MEANS_ABSENT = new Set([
  "N", "NE", "E", "SE", "S", "SW", "W", "NW",
  "paragliding", "hanggliding", "thermals", "soaring", "winch", "xc", "flatland", "hike",
]);

function compactObject(object, isDropped) {
  const out = {};
  for (const [key, value] of Object.entries(object ?? {})) {
    if (value === null || value === undefined || value === "" || isDropped(key, value)) continue;
    out[key] = value;
  }
  return out;
}

/** Returns the compact, minified JSON of one published tile. */
export function compactTileJson(tileJson) {
  const { features = [] } = JSON.parse(tileJson);
  const compact = features.map((feature) => {
    const properties = compactObject(
      feature.properties,
      (key, value) => UNUSED_PROPERTIES.has(key) || (ZERO_MEANS_ABSENT.has(key) && value === "0"),
    );
    if (properties.landing && typeof properties.landing === "object") {
      const landing = compactObject(properties.landing, () => false);
      if (Object.keys(landing).length > 0) properties.landing = landing;
      else delete properties.landing;
    }
    const out = {};
    if (feature.id !== undefined) out.id = feature.id;
    out.geometry = { coordinates: feature.geometry?.coordinates ?? [] };
    out.properties = properties;
    return out;
  });
  return JSON.stringify({ features: compact });
}
