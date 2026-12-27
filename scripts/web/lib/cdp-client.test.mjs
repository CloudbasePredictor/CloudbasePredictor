import assert from "node:assert/strict";
import { afterEach, test } from "node:test";
import { BrowserGoneError, CdpClient } from "./cdp-client.mjs";
import { waitForAccessibility, waitForExpression } from "./page.mjs";

/** A browser that answers nothing. */
class SilentSocket extends EventTarget {
  sent = [];

  send(text) { this.sent.push(JSON.parse(text)); }
}

const realWebSocket = globalThis.WebSocket;
afterEach(() => { globalThis.WebSocket = realWebSocket; });

function connectSilently() {
  globalThis.WebSocket = SilentSocket;
  const client = new CdpClient("ws://nowhere");
  return { client, socket: client.socket };
}

test("a command to a closed connection fails at once, waiting or new", async () => {
  const { client, socket } = connectSilently();
  const waiting = client.send("Page.enable");
  socket.dispatchEvent(new Event("close"));
  await assert.rejects(waiting, BrowserGoneError);
  await assert.rejects(client.send("Page.enable"), /The browser closed the connection/);
});

test("a wait ends with the browser and names that, not its timeout", async () => {
  const { client, socket } = connectSilently();
  const wait = waitForExpression(client, "false", 60_000, "something");
  socket.dispatchEvent(new Event("close"));
  await assert.rejects(wait, /The browser closed the connection/);
  await assert.rejects(waitForExpression(client, "false", 60_000, "something"), BrowserGoneError);
  await assert.rejects(waitForAccessibility(client, () => false, 60_000, "something"), BrowserGoneError);
});

test("a crashed page answers no command although its connection is open", async () => {
  const { client } = connectSilently();
  const waiting = client.send("Page.enable");
  client.handleMessage(JSON.stringify({ method: "Inspector.targetCrashed", params: {} }));
  await assert.rejects(waiting, /The page crashed/);
  await assert.rejects(client.send("Page.enable"), /The page crashed/);
});

test("a screenshot is finished before the page gets the next command, but the mocks still answer", async () => {
  const { client, socket } = connectSilently();
  const methods = () => socket.sent.map(({ method }) => method);
  const screenshot = client.sendAlone("Page.captureScreenshot", {}, 1_000);
  void client.send("Input.first");
  void client.send("Input.second");
  void client.send("Fetch.fulfillRequest");
  assert.deepEqual(methods(), ["Page.captureScreenshot", "Fetch.fulfillRequest"]);
  client.handleMessage(JSON.stringify({ id: 1, result: { data: "" } }));
  await screenshot;
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(methods().slice(2), ["Input.first", "Input.second"]);
});
