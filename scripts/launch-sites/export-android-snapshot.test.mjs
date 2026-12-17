import { test } from "node:test";
import assert from "node:assert/strict";

import { compactTileJson } from "./export-android-snapshot.mjs";

test("compactTileJson keeps what the app reads and drops the rest", () => {
  const published = JSON.stringify(
    {
      features: [
        {
          id: "11216",
          geometry: { coordinates: [-68.2221, -54.8026] },
          properties: {
            name: "Playa Larga",
            place: "paragliding takeoff",
            takeoff_altitude: "0",
            landing_lat: "-54.8051",
            takeoff_parking_lat: "",
            N: "0",
            S: "2",
            paragliding: "1",
            winch: "0",
            comments: "",
            landing: { landing_name: "Beach", landing_lat: "-54.8051", landing_lng: "" },
          },
        },
      ],
    },
    null,
    2,
  );

  assert.deepEqual(JSON.parse(compactTileJson(published)), {
    features: [
      {
        id: "11216",
        geometry: { coordinates: [-68.2221, -54.8026] },
        properties: {
          name: "Playa Larga",
          takeoff_altitude: "0",
          S: "2",
          paragliding: "1",
          landing: { landing_name: "Beach", landing_lat: "-54.8051" },
        },
      },
    ],
  });
});
