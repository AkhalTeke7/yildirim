import type {
  Candle,
  CandleRequest,
  ConnectionState,
  MarketDataSource,
  MarketEvent,
  OpenChartsAdapter,
  Quote,
  Symbol,
  Unsubscribe,
} from "@dylanpersonguy/opencharts";
import { call, currentConnection, onConnection, onTick, type NativeSymbol } from "./bridge";
import { createPaperGateway } from "./paper";

/**
 * Yildirim's adapter: live TradingView data from the app's Kotlin feeds, with
 * the paper-trading gateway on top so the order ticket, positions, orders and
 * history panels all work against the same live prices as the chart.
 *
 * `storage` is intentionally omitted — OpenCharts then keeps drawings, chart
 * templates and the journal in the WebView's own localStorage, which is what
 * "per device" means for a phone app.
 */

const TIMEFRAME_TO_TV: Record<string, string> = {
  "1m": "1",
  "5m": "5",
  "15m": "15",
  "30m": "30",
  "1h": "60",
  "4h": "240",
  "1d": "D",
  "1w": "W",
};

let symbols: Symbol[] = [];
const digits = new Map<string, number>();
const lastPrice = new Map<string, number>();
export const isTradingViewSymbol = (id: string) => id.includes(":");

/** TradingView symbol ids (`OANDA:XAUUSD`) are what the Kotlin side charts. */
export const tvSymbolOf = (id: string) => id;

function toSymbol(native: NativeSymbol): Symbol {
  digits.set(native.id, native.digits);
  return {
    id: native.id,
    name: native.name,
    displayName: native.displayName ?? native.name,
    category: native.category,
    // A phone-sized paper account: 1 unit of the base asset per lot, so the
    // ticket sizes in the UI read like real quantities.
    contractSize: 1,
    tickSize: native.tickSize,
    tickValue: native.tickSize,
    marginPercent: 1,
    maxLeverage: 100,
    commission: 0,
    swapLong: 0,
    swapShort: 0,
    tradingHoursStart: null,
    tradingHoursEnd: null,
    isActive: true,
  };
}

const paper = createPaperGateway({
  priceOf: (symbol) => lastPrice.get(symbol),
  digitsOf: (symbol) => digits.get(symbol) ?? 2,
});

const marketData: MarketDataSource = {
  async getSymbols(): Promise<Symbol[]> {
    if (symbols.length > 0) return symbols;
    const native = await call<NativeSymbol[]>("symbols");
    symbols = native.map(toSymbol);
    return symbols;
  },

  async getCandles(request: CandleRequest): Promise<Candle[]> {
    const bars = await call<
      Array<{ time: number; open: number; high: number; low: number; close: number; volume: number }>
    >(
      "candles",
      {
        symbol: tvSymbolOf(request.symbol),
        timeframe: request.timeframe,
        tvInterval: TIMEFRAME_TO_TV[request.timeframe] ?? "15",
        limit: request.limit ?? 300,
        fromMs: request.fromMs ?? null,
        toMs: request.toMs ?? null,
      },
      // Cold history plus scroll-back can take a while on a phone network.
      45_000,
    );
    // lightcharts wants UTC seconds; the native feed speaks epoch milliseconds.
    return bars.map((bar) => ({
      time: Math.floor(bar.time / 1000),
      open: bar.open,
      high: bar.high,
      low: bar.low,
      close: bar.close,
      volume: Number.isFinite(bar.volume) ? bar.volume : 0,
    }));
  },

  async getQuote(symbol: string): Promise<Quote | null> {
    const price = lastPrice.get(symbol);
    if (price == null) return null;
    return { symbol, bid: price, ask: price, timestamp: Date.now() };
  },

  connect(): void {
    void call("connect").catch(() => undefined);
  },

  disconnect(): void {
    void call("disconnect").catch(() => undefined);
  },

  getConnectionState: (): ConnectionState => currentConnection(),

  onConnectionChange(handler: (state: ConnectionState) => void): Unsubscribe {
    return onConnection(handler);
  },

  subscribe(handler: (event: MarketEvent) => void): Unsubscribe {
    return onTick((tick) => {
      lastPrice.set(tick.symbol, tick.price);
      const timestamp = tick.timestamp || Date.now();
      handler({ type: "tick", symbol: tick.symbol, bid: tick.price, ask: tick.price, timestamp });
      paper.mark(tick.symbol, tick.price);
    });
  },
};

export function createYildirimAdapter(): OpenChartsAdapter {
  return {
    name: "yildirim-live",
    marketData,
    trading: paper,
  };
}
