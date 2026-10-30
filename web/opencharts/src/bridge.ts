/**
 * Bridge between the terminal (running inside the app's WebView) and the native
 * TradingView feeds in Kotlin.
 *
 * Every call is asynchronous: the JS side posts `{id, method, params}` to
 * `window.YildirimNative.request`, and Kotlin answers by evaluating
 * `YildirimBridge.onResponse({id, ok, result | error})`. Live prices arrive on
 * `YildirimBridge.onTick`, transport health on `YildirimBridge.onConnection`.
 *
 * When the page is opened in a normal browser (development, or the Arena
 * preview) there is no native side, so a small local simulator answers instead:
 * random-walk candles and a moving tick stream. That keeps the UI usable for
 * design work without pretending it is live data.
 */

export type ConnectionState = "connected" | "connecting" | "reconnecting" | "disconnected";

export interface NativeTick {
  symbol: string;
  price: number;
  timestamp: number;
}

export interface NativeCandle {
  time: number; // epoch ms
  open: number;
  high: number;
  low: number;
  close: number;
  volume: number;
}

export interface NativeSymbol {
  id: string;
  name: string;
  displayName: string | null;
  category: string;
  tickSize: number;
  digits: number;
}

interface Pending {
  resolve: (value: unknown) => void;
  reject: (error: Error) => void;
  timer: ReturnType<typeof setTimeout>;
}

const pending = new Map<string, Pending>();
const tickHandlers = new Set<(tick: NativeTick) => void>();
const connectionHandlers = new Set<(state: ConnectionState) => void>();

let nextId = 1;
let lastConnection: ConnectionState = "connecting";

const nativeBridge = () => {
  const bridge = (window as unknown as {
    YildirimNative?: { request?: (json: string) => void };
  }).YildirimNative;
  return bridge && typeof bridge.request === "function" ? bridge : null;
};

export const isNativeHost = (): boolean => nativeBridge() !== null;

/** Calls a Kotlin method. Rejects on timeout so a dead bridge cannot hang the UI. */
export function call<T>(method: string, params: Record<string, unknown> = {}, timeoutMs = 20_000): Promise<T> {
  const bridge = nativeBridge();
  if (!bridge) return simulate<T>(method, params);

  const id = `r${nextId++}`;
  return new Promise<T>((resolve, reject) => {
    const timer = setTimeout(() => {
      pending.delete(id);
      reject(new Error(`${method} timed out`));
    }, timeoutMs);
    pending.set(id, { resolve: resolve as (value: unknown) => void, reject, timer });
    try {
      bridge.request!(JSON.stringify({ id, method, params }));
    } catch (error) {
      clearTimeout(timer);
      pending.delete(id);
      reject(error instanceof Error ? error : new Error(String(error)));
    }
  });
}

function settle(id: string, ok: boolean, payload: unknown) {
  const entry = pending.get(id);
  if (!entry) return;
  pending.delete(id);
  clearTimeout(entry.timer);
  if (ok) entry.resolve(payload);
  else entry.reject(new Error(typeof payload === "string" ? payload : "native error"));
}

export function onTick(handler: (tick: NativeTick) => void): () => void {
  tickHandlers.add(handler);
  return () => tickHandlers.delete(handler);
}

export function onConnection(handler: (state: ConnectionState) => void): () => void {
  connectionHandlers.add(handler);
  handler(lastConnection);
  return () => connectionHandlers.delete(handler);
}

export function currentConnection(): ConnectionState {
  return lastConnection;
}

/** Installed before React mounts; Kotlin calls into these three functions. */
export function installBridge(): void {
  const target = window as unknown as Record<string, unknown>;
  target.YildirimBridge = {
    onResponse: (payload: string | { id: string; ok: boolean; result?: unknown; error?: string }) => {
      const message = typeof payload === "string" ? JSON.parse(payload) : payload;
      settle(message.id, message.ok, message.ok ? message.result : message.error ?? "native error");
    },
    onTick: (payload: string | NativeTick) => {
      const tick = typeof payload === "string" ? (JSON.parse(payload) as NativeTick) : payload;
      if (!tick || typeof tick.price !== "number") return;
      tickHandlers.forEach((handler) => handler(tick));
    },
    onConnection: (state: ConnectionState) => {
      lastConnection = state;
      connectionHandlers.forEach((handler) => handler(state));
    },
  };

  if (isNativeHost()) {
    window.addEventListener("yildirim:ready", () => undefined);
  } else {
    startSimulator();
  }
}

// ---------------------------------------------------------------------------
// Browser fallback: deterministic-ish random walk so the UI is explorable
// without the native side. Never used inside the app.
// ---------------------------------------------------------------------------

const SIM_SYMBOLS: NativeSymbol[] = [
  { id: "SIM:XAUUSD", name: "XAUUSD", displayName: "Gold / USD", category: "metals", tickSize: 0.01, digits: 2 },
  { id: "SIM:EURUSD", name: "EURUSD", displayName: "EUR / USD", category: "forex", tickSize: 0.00001, digits: 5 },
  { id: "SIM:BTCUSD", name: "BTCUSD", displayName: "BTC / USD", category: "crypto", tickSize: 0.5, digits: 2 },
];

const SIM_BASE: Record<string, number> = { "SIM:XAUUSD": 3880, "SIM:EURUSD": 1.0865, "SIM:BTCUSD": 68000 };

const TIMEFRAME_MS: Record<string, number> = {
  "1m": 60_000,
  "5m": 300_000,
  "15m": 900_000,
  "30m": 1_800_000,
  "1h": 3_600_000,
  "4h": 14_400_000,
  "1d": 86_400_000,
  "1w": 604_800_000,
};

const simPrices: Record<string, number> = { ...SIM_BASE };

function simulate<T>(method: string, params: Record<string, unknown>): Promise<T> {
  if (method === "symbols") return Promise.resolve(SIM_SYMBOLS as unknown as T);
  if (method === "quote") {
    const symbol = String(params.symbol ?? "");
    return Promise.resolve({
      symbol,
      bid: simPrices[symbol] ?? 0,
      ask: simPrices[symbol] ?? 0,
      timestamp: Date.now(),
    } as unknown as T);
  }
  if (method === "candles") {
    const symbol = String(params.symbol ?? "SIM:XAUUSD");
    const timeframe = String(params.timeframe ?? "15m");
    const limit = Number(params.limit ?? 300);
    const step = TIMEFRAME_MS[timeframe] ?? 900_000;
    const base = SIM_BASE[symbol] ?? 100;
    const now = Math.floor(Date.now() / step) * step;
    const candles: NativeCandle[] = [];
    let price = base;
    for (let i = limit - 1; i >= 0; i -= 1) {
      const drift = Math.sin(i / 11) * base * 0.0016 + (Math.random() - 0.5) * base * 0.0008;
      const open = price;
      const close = open + drift;
      const high = Math.max(open, close) + Math.random() * base * 0.0006;
      const low = Math.min(open, close) - Math.random() * base * 0.0006;
      candles.push({ time: now - i * step, open, high, low, close, volume: 100 + Math.random() * 400 });
      price = close;
    }
    simPrices[symbol] = price;
    return Promise.resolve(candles as unknown as T);
  }
  return Promise.reject(new Error(`unsupported method ${method} in browser mode`));
}

let simulatorTimer: ReturnType<typeof setInterval> | null = null;

function startSimulator() {
  if (simulatorTimer !== null) return;
  lastConnection = "connected";
  connectionHandlers.forEach((handler) => handler("connected"));
  simulatorTimer = setInterval(() => {
    const symbol = "SIM:XAUUSD";
    const drift = (Math.random() - 0.5) * 1.6;
    simPrices[symbol] = Math.max(1, (simPrices[symbol] ?? 3880) + drift);
    tickHandlers.forEach((handler) =>
      handler({ symbol, price: simPrices[symbol], timestamp: Date.now() }),
    );
  }, 800);
}
