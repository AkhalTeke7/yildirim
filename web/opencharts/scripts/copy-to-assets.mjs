#!/usr/bin/env node
/**
 * Copies the Vite build into the Android asset directory.
 *
 * The WebView loads `app/src/main/assets/opencharts/index.html`; keeping the
 * generated files in the repository means a Gradle build never needs Node.
 */
import { cpSync, existsSync, rmSync, readdirSync, statSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const dist = resolve(here, "..", "dist");
const target = resolve(here, "..", "..", "..", "app", "src", "main", "assets", "opencharts");

if (!existsSync(dist)) {
  console.error("dist/ is missing — run `npm run build` first");
  process.exit(1);
}

rmSync(target, { recursive: true, force: true });
cpSync(dist, target, { recursive: true });

let files = 0;
let bytes = 0;
const walk = (dir) => {
  for (const entry of readdirSync(dir)) {
    const full = join(dir, entry);
    if (statSync(full).isDirectory()) walk(full);
    else {
      files += 1;
      bytes += statSync(full).size;
    }
  }
};
walk(target);
console.log(`copy-to-assets: ${files} files, ${(bytes / 1024 / 1024).toFixed(2)} MB → ${target}`);
