import { createRoot } from "react-dom/client";
import { OpenChartsProvider, Terminal, onNotification } from "@dylanpersonguy/opencharts";
import "@dylanpersonguy/opencharts/style.css";
import "./app.css";
import { createYildirimAdapter } from "./adapter";
import { installBridge, isNativeHost } from "./bridge";

// The bridge must exist before React mounts: the Kotlin side starts pushing
// ticks and connection updates as soon as the page reports itself ready.
installBridge();

/** Notifications go to the app as a light toast; nothing is posted to Android. */
onNotification((notification) => {
  console.log("[yildirim]", notification.type, notification.message);
});

const container = document.getElementById("root");
if (!container) throw new Error("#root is missing");

createRoot(container).render(
  <OpenChartsProvider adapter={createYildirimAdapter()} className="oc-terminal">
    <Terminal />
  </OpenChartsProvider>,
);

// Native hosts may need to wait for the page before streaming ticks.
const native = (window as unknown as { YildirimNative?: { ready?: () => void } }).YildirimNative;
if (isNativeHost() && typeof native?.ready === "function") native.ready();
