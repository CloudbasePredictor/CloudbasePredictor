import { delay } from "./util.mjs";

/** The browser or the page is gone: no wait for it can end well. */
export class BrowserGoneError extends Error {}

/** One page of the browser over the DevTools protocol. */
export class CdpClient {
  /** The client of the last command to a page: what a failed scenario shows. */
  static lastUsed;

  static async connect(url) {
    const client = new CdpClient(url);
    await client.opened;
    return client;
  }

  constructor(url) {
    this.nextId = 1;
    this.pending = new Map();
    this.listeners = new Map();
    this.socket = new WebSocket(url);
    this.opened = new Promise((resolveOpen, reject) => {
      this.socket.addEventListener("open", resolveOpen, { once: true });
      this.socket.addEventListener("error", reject, { once: true });
    });
    this.socket.addEventListener("message", (event) => this.handleMessage(event.data));
    this.socket.addEventListener("close", () => this.giveUp("The browser closed the connection"));
    // The connection to a page that crashed stays open, without an answer.
    this.on("Inspector.targetCrashed", () => this.giveUp("The page crashed"));
  }

  /** Nothing more is answered: neither what waits now nor what is sent later. */
  giveUp(reason) {
    this.goneError ??= new BrowserGoneError(reason);
    for (const { reject } of this.pending.values()) reject(this.goneError);
    this.pending.clear();
  }

  /**
   * Sends [method] and holds what is sent after it until its answer, at most for [timeoutMillis]: the page loses a drag
   * that comes during a screenshot.
   */
  sendAlone(method, params, timeoutMillis) {
    const answer = this.send(method, params);
    const held = Promise.race([answer.catch(() => {}), delay(timeoutMillis)]).then(() => { this.held = undefined; });
    this.held = held;
    return answer;
  }

  send(method, params = {}) {
    // The network mocks go on: the page may wait for them.
    if (this.held && !method.startsWith("Fetch.")) return this.held.then(() => this.send(method, params));
    // The answers of the network mocks go to pages that no scenario looks at right now.
    if (!method.startsWith("Fetch.")) CdpClient.lastUsed = this;
    if (this.goneError) return Promise.reject(this.goneError);
    const id = this.nextId++;
    this.socket.send(JSON.stringify({ id, method, params }));
    return new Promise((resolveResult, reject) => {
      this.pending.set(id, { resolve: resolveResult, reject });
    });
  }

  on(method, listener) {
    const listeners = this.listeners.get(method) ?? [];
    listeners.push(listener);
    this.listeners.set(method, listeners);
  }

  close() {
    this.socket.close();
  }

  handleMessage(data) {
    const message = JSON.parse(String(data));
    if (message.id) {
      const pending = this.pending.get(message.id);
      if (!pending) return;
      this.pending.delete(message.id);
      if (message.error) pending.reject(new Error(`${message.error.message} (${message.error.code})`));
      else pending.resolve(message.result);
      return;
    }
    for (const listener of this.listeners.get(message.method) ?? []) listener(message.params);
  }
}
