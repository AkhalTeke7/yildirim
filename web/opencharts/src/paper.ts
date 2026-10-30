import type {
  Account,
  ClosedPosition,
  Order,
  OrderModification,
  Page,
  PlaceOrderInput,
  Position,
  PositionModification,
  TradingEvent,
  TradingGateway,
  Unsubscribe,
} from "@dylanpersonguy/opencharts";

/**
 * On-device paper-trading account.
 *
 * OpenCharts ships a demo backend, but its prices come from bundled crypto
 * candles — inside Yildirim the chart shows *live* TradingView prices, so the
 * order ticket has to mark against those. This engine is the same contract
 * (`TradingGateway`) with the app's own tick stream behind it:
 *
 *  - market orders fill at the current mid,
 *  - limit / stop orders rest as PENDING and trigger on a crossing tick,
 *  - positions are marked to market on every tick, SL/TP close them,
 *  - balance, equity, used and free margin are real arithmetic.
 *
 * Nothing leaves the WebView: the account is in-memory and deliberately resets
 * with the terminal, exactly like the reference demo backend.
 */

const STARTING_BALANCE = 100_000;
const LEVERAGE = 100;
const PAGE_SIZE = 25;
/** Mock trading is a simulation; say so once so nobody mistakes it for a broker. */
const ACCOUNT_LABEL = "Yildirim Paper · simulated";

const now = () => new Date().toISOString();

function uuid(): string {
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

interface SymbolLevel {
  price: number;
  digits: number;
}

export interface PaperEngineOptions {
  /** Current price per symbol, so a market order fills immediately. */
  priceOf: (symbol: string) => number | undefined;
  digitsOf: (symbol: string) => number;
}

export function createPaperGateway(options: PaperEngineOptions): TradingGateway & {
  mark: (symbol: string, price: number) => void;
  setLevels: (levels: Map<string, SymbolLevel>) => void;
} {
  const accountId = uuid();
  const startDate = now();
  let balance = STARTING_BALANCE;

  const positions = new Map<string, Position>();
  const orders = new Map<string, Order>();
  const closed: ClosedPosition[] = [];
  const listeners = new Set<(event: TradingEvent) => void>();

  const emit = (event: TradingEvent) => listeners.forEach((listener) => listener(event));

  const round = (value: number, digits = 2) => Number(value.toFixed(digits));

  function usedMargin(): number {
    let total = 0;
    positions.forEach((position) => {
      total += (position.quantity * (position.currentPrice || position.entryPrice)) / LEVERAGE;
    });
    return total;
  }

  function equity(): number {
    let total = balance;
    positions.forEach((position) => {
      total += position.unrealizedPnl;
    });
    return total;
  }

  function account(): Account {
    const margin = usedMargin();
    return {
      id: accountId,
      userId: "local-trader",
      templateId: "yildirim-paper",
      label: ACCOUNT_LABEL,
      status: "ACTIVE",
      balance: round(balance),
      equity: round(equity()),
      margin: round(margin),
      freeMargin: round(equity() - margin),
      phase: "PAPER",
      startDate,
      createdAt: startDate,
      updatedAt: now(),
      isHftMode: false,
      template: { name: "Yildirim Paper", startingBalance: STARTING_BALANCE },
    };
  }

  function emitAccount() {
    const current = account();
    emit({
      type: "account.updated",
      accountId,
      equity: current.equity,
      balance: current.balance,
      freeMargin: current.freeMargin,
      marginUsed: current.margin,
    });
  }

  function emitPositions() {
    positions.forEach((position) => {
      emit({
        type: "position.updated",
        accountId,
        positionId: position.id,
        entity: { ...position },
        unrealizedPnl: position.unrealizedPnl,
        quantity: position.quantity,
        averagePrice: position.entryPrice,
      });
    });
    emitAccount();
  }

  function newOrder(input: PlaceOrderInput, status: string): Order {
    return {
      id: uuid(),
      accountId,
      symbolName: input.symbol,
      side: input.side,
      type: input.type === "STOP_LIMIT" ? "STOP" : input.type,
      quantity: input.quantity,
      price: input.price ?? null,
      stopPrice: input.stopPrice ?? null,
      takeProfit: input.takeProfit ?? null,
      stopLoss: input.stopLoss ?? null,
      status,
      filledQuantity: 0,
      avgFillPrice: null,
      comment: null,
      createdAt: now(),
      updatedAt: now(),
    };
  }

  /** Opens, adds to, or nets an existing position at [price]. */
  function fillMarket(input: PlaceOrderInput, price: number): Order {
    const order = newOrder(input, "FILLED");
    order.filledQuantity = input.quantity;
    order.avgFillPrice = price;
    orders.set(order.id, order);
    emit({ type: "order.filled", accountId, orderId: order.id, entity: order });

    const direction = input.side === "BUY" ? "LONG" : "SHORT";
    const existing = [...positions.values()].find(
      (position) => position.symbolName === input.symbol && position.side === direction,
    );
    const opposite = [...positions.values()].find(
      (position) => position.symbolName === input.symbol && position.side !== direction,
    );

    if (opposite) {
      // Closing (or partly closing) the opposite side is the intuitive behaviour.
      const closingQty = Math.min(opposite.quantity, input.quantity);
      realize(opposite, price, closingQty);
      const remaining = input.quantity - closingQty;
      if (remaining > 0) {
        openPosition(input, price, remaining, order, direction);
        if (opposite.quantity <= 1e-9) positions.delete(opposite.id);
      }
    } else if (existing) {
      const total = existing.quantity + input.quantity;
      existing.entryPrice =
        (existing.entryPrice * existing.quantity + price * input.quantity) / total;
      existing.quantity = total;
      existing.currentPrice = price;
      existing.takeProfit = input.takeProfit ?? existing.takeProfit;
      existing.stopLoss = input.stopLoss ?? existing.stopLoss;
      positions.set(existing.id, existing);
      emit({ type: "position.updated", accountId, positionId: existing.id, entity: { ...existing } });
    } else {
      openPosition(input, price, input.quantity, order, direction);
    }

    emitPositions();
    return order;
  }

  function openPosition(
    input: PlaceOrderInput,
    price: number,
    quantity: number,
    _order: Order,
    direction: "LONG" | "SHORT",
  ) {
    const position: Position = {
      id: uuid(),
      accountId,
      symbolName: input.symbol,
      side: direction,
      quantity,
      entryPrice: price,
      currentPrice: price,
      unrealizedPnl: 0,
      margin: round((quantity * price) / LEVERAGE),
      contractSize: 1,
      openedAt: now(),
      takeProfit: input.takeProfit ?? null,
      stopLoss: input.stopLoss ?? null,
    };
    positions.set(position.id, position);
    emit({ type: "position.opened", accountId, positionId: position.id, entity: { ...position } });
  }

  /** Books the P&L of [quantity] units of [position] at [price]. */
  function realize(position: Position, price: number, quantity: number) {
    const delta = position.side === "LONG" ? price - position.entryPrice : position.entryPrice - price;
    const pnl = round(delta * quantity);
    balance = round(balance + pnl);
    closed.unshift({
      id: uuid(),
      accountId,
      symbolName: position.symbolName,
      side: position.side,
      quantity,
      entryPrice: position.entryPrice,
      exitPrice: price,
      realizedPnl: pnl,
      commission: 0,
      swap: 0,
      openedAt: position.openedAt,
      closedAt: now(),
      isPartialClose: quantity < position.quantity - 1e-9,
    });
    position.quantity = round(position.quantity - quantity, 8);
    if (position.quantity <= 1e-9) {
      positions.delete(position.id);
      emit({ type: "position.closed", accountId, positionId: position.id });
    }
  }

  function triggerFor(order: Order, price: number): boolean {
    const trigger = order.type === "LIMIT" ? order.price : order.stopPrice ?? order.price;
    if (trigger == null) return false;
    return order.side === "BUY" ? price <= trigger : price >= trigger;
  }

  function handleTick(symbol: string, price: number) {
    // 1. pending orders first: a resting order fills before P&L is recomputed.
    orders.forEach((order) => {
      if (order.status !== "PENDING" || order.symbolName !== symbol) return;
      if (!triggerFor(order, price)) return;
      const input: PlaceOrderInput = {
        accountId,
        symbol: order.symbolName,
        side: order.side,
        type: "MARKET",
        quantity: order.quantity,
        takeProfit: order.takeProfit ?? undefined,
        stopLoss: order.stopLoss ?? undefined,
      };
      orders.delete(order.id);
      const filled = fillMarket(input, price);
      filled.id = order.id;
      orders.set(filled.id, filled);
      emit({ type: "order.filled", accountId, orderId: filled.id, entity: filled });
    });

    // 2. mark to market, then protective levels.
    positions.forEach((position) => {
      if (position.symbolName !== symbol) return;
      const delta =
        position.side === "LONG" ? price - position.entryPrice : position.entryPrice - price;
      position.currentPrice = price;
      position.unrealizedPnl = round(delta * position.quantity);
      emit({
        type: "position.updated",
        accountId,
        positionId: position.id,
        entity: { ...position },
        unrealizedPnl: position.unrealizedPnl,
        quantity: position.quantity,
        averagePrice: position.entryPrice,
      });

      const hitTake =
        position.takeProfit != null &&
        (position.side === "LONG" ? price >= position.takeProfit : price <= position.takeProfit);
      const hitStop =
        position.stopLoss != null &&
        (position.side === "LONG" ? price <= position.stopLoss : price >= position.stopLoss);
      if (hitTake || hitStop) {
        realize(position, hitTake ? position.takeProfit! : position.stopLoss!, position.quantity);
      }
    });

    emitAccount();
  }

  const gateway: TradingGateway & {
    mark: (symbol: string, price: number) => void;
    setLevels: (levels: Map<string, SymbolLevel>) => void;
  } = {
    mark: (symbol: string, price: number) => {
      if (!Number.isFinite(price) || price <= 0) return;
      handleTick(symbol, price);
    },
    setLevels: () => undefined,

    getAccounts: () => Promise.resolve([account()]),
    getPositions: () => Promise.resolve([...positions.values()].map((p) => ({ ...p }))),
    getOrders: (_accountId: string, status?: string) => {
      const all = [...orders.values()].sort((a, b) => (a.createdAt < b.createdAt ? 1 : -1));
      return Promise.resolve(status ? all.filter((order) => order.status === status) : all);
    },
    getClosedPositions: (_accountId: string, page = 1): Promise<Page<ClosedPosition>> => {
      const totalPages = Math.max(1, Math.ceil(closed.length / PAGE_SIZE));
      const start = (page - 1) * PAGE_SIZE;
      return Promise.resolve({
        data: closed.slice(start, start + PAGE_SIZE),
        total: closed.length,
        page,
        pageSize: PAGE_SIZE,
        totalPages,
      });
    },

    placeOrder: (input: PlaceOrderInput) => {
      if (!(input.quantity > 0)) return Promise.reject(new Error("Quantity must be greater than zero"));
      if (input.quantity > 1000) return Promise.reject(new Error("Maximum ticket size is 1000 lots"));

      const price = options.priceOf(input.symbol);
      if (price == null || !Number.isFinite(price) || price <= 0) {
        return Promise.reject(new Error("No live price for this market yet — wait for the feed"));
      }

      if (input.type === "MARKET") {
        const required = (input.quantity * price) / LEVERAGE;
        if (required > account().freeMargin) {
          return Promise.reject(new Error("Not enough free margin for this size"));
        }
        return Promise.resolve(fillMarket(input, price));
      }

      const trigger = input.type === "LIMIT" ? input.price : input.stopPrice ?? input.price;
      if (trigger == null || !(trigger > 0)) {
        return Promise.reject(new Error("A limit or stop order needs a trigger price"));
      }
      const order = newOrder(input, "PENDING");
      orders.set(order.id, order);
      emit({ type: "order.placed", accountId, orderId: order.id, entity: order });
      return Promise.resolve(order);
    },

    modifyOrder: (orderId: string, modification: OrderModification) => {
      const order = orders.get(orderId);
      if (!order) return Promise.reject(new Error("Order not found"));
      if (order.status !== "PENDING") return Promise.reject(new Error("Only pending orders can be modified"));
      if (modification.price != null) order.price = modification.price;
      if (modification.stopPrice != null) order.stopPrice = modification.stopPrice;
      if (modification.quantity != null) order.quantity = modification.quantity;
      if (modification.takeProfit !== undefined) order.takeProfit = modification.takeProfit;
      if (modification.stopLoss !== undefined) order.stopLoss = modification.stopLoss;
      order.updatedAt = now();
      orders.set(order.id, order);
      emit({ type: "order.placed", accountId, orderId: order.id, entity: order });
      return Promise.resolve(order);
    },

    cancelOrder: (orderId: string) => {
      const order = orders.get(orderId);
      if (!order) return Promise.reject(new Error("Order not found"));
      if (order.status !== "PENDING") return Promise.reject(new Error("Only pending orders can be cancelled"));
      order.status = "CANCELLED";
      order.updatedAt = now();
      orders.set(order.id, order);
      emit({ type: "order.canceled", accountId, orderId: order.id });
      return Promise.resolve();
    },

    cancelAllOrders: () => {
      orders.forEach((order) => {
        if (order.status !== "PENDING") return;
        order.status = "CANCELLED";
        order.updatedAt = now();
        emit({ type: "order.canceled", accountId, orderId: order.id });
      });
      return Promise.resolve();
    },

    closePosition: (positionId: string, quantity?: number) => {
      const position = positions.get(positionId);
      if (!position) return Promise.reject(new Error("Position not found"));
      const qty = Math.min(quantity ?? position.quantity, position.quantity);
      const price = position.currentPrice || position.entryPrice;
      realize(position, price, qty);
      emitPositions();
      return Promise.resolve();
    },

    closeAllPositions: () => {
      [...positions.values()].forEach((position) => {
        realize(position, position.currentPrice || position.entryPrice, position.quantity);
      });
      emitPositions();
      return Promise.resolve();
    },

    modifyPosition: (positionId: string, modification: PositionModification) => {
      const position = positions.get(positionId);
      if (!position) return Promise.reject(new Error("Position not found"));
      if (modification.takeProfit !== undefined) position.takeProfit = modification.takeProfit;
      if (modification.stopLoss !== undefined) position.stopLoss = modification.stopLoss;
      positions.set(position.id, position);
      emit({ type: "position.updated", accountId, positionId: position.id, entity: { ...position } });
      return Promise.resolve({ ...position });
    },

    subscribe: (handler: (event: TradingEvent) => void): Unsubscribe => {
      listeners.add(handler);
      return () => listeners.delete(handler);
    },
  };

  return gateway;
}
