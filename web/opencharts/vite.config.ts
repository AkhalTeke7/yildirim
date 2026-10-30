import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

/**
 * The build is copied into `app/src/main/assets/opencharts/` and loaded by the
 * terminal WebView from the virtual `https://appassets.local/` origin.
 *
 * Relative asset URLs (`base: "./"`) are required: the page is served from a
 * sub-path of the app's asset directory, never from a web server root.
 */
export default defineConfig({
  base: "./",
  plugins: [react()],
  // `npm run preview` is used to look at the terminal in a desktop browser,
  // where the bridge falls back to its local simulator. Any preview host is
  // allowed so it also works through a forwarded/proxied URL.
  preview: {
    host: "0.0.0.0",
    port: 4173,
    strictPort: true,
    allowedHosts: true,
  },
  build: {
    outDir: "dist",
    emptyOutDir: true,
    target: "es2020",
    // A single chunk keeps the Android WebView from issuing dozens of asset
    // requests through the interception layer on first paint.
    rollupOptions: {
      output: {
        inlineDynamicImports: true,
      },
    },
  },
});
