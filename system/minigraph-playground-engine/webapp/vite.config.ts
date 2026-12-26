import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import svgr from 'vite-plugin-svgr';

export default defineConfig({
  plugins: [
    react({
      babel: {
        plugins: ['babel-plugin-react-compiler'],
      },
    }),
    // SVG files imported with ?react are transformed into React components.
    // Plain ?url / asset imports remain unaffected.
    svgr(),
  ],
  build: {
    outDir: 'dist',
    assetsDir: 'assets',
    sourcemap: true,
    emptyOutDir: true,
    // The license notices of every npm package compiled into the bundle, written beside
    // the chunks: their licenses (MIT, ISC, BSD) ask for the notice to travel with each
    // copy, and the minified chunks carry none. deploy.js copies dist/assets whole, so
    // the file reaches both engines and the engine jar with the bundle it describes.
    license: { fileName: 'assets/THIRD-PARTY-LICENSES.md' },
    rolldownOptions: {
      output: {
        // The libraries get chunks of their own, one group each. A group takes the modules it
        // matches and their dependencies, and the group of the higher priority is made first:
        // React is made first, so that it is in its own chunk and in no library's. Named in
        // one function (the deprecated manualChunks), React was split among the libraries'
        // chunks - react into the JSON view's, react-dom into the graph view's - so the entry
        // imported them all, and a page outside development would fetch the Playground's
        // libraries. Now the entry imports React's chunk and the router's alone; the others
        // load with the module that uses them.
        codeSplitting: {
          groups: [
            { name: 'vendor-react', test: /[\\/]node_modules[\\/](react|react-dom|scheduler)[\\/]/, priority: 2 },
            // react-router v8 is a single package (react-router-dom retired);
            // the pattern also matches the old name if it ever returns.
            { name: 'vendor-router', test: /[\\/]node_modules[\\/]react-router/, priority: 1 },
            { name: 'vendor-xyflow', test: /[\\/]node_modules[\\/]@xyflow[\\/]react/, priority: 1 },
            { name: 'vendor-markdown', test: /[\\/]node_modules[\\/](react-markdown|remark-gfm)[\\/]/, priority: 1 },
            { name: 'vendor-json-view', test: /[\\/]node_modules[\\/]react-json-view-lite[\\/]/, priority: 1 },
            { name: 'vendor-panels', test: /[\\/]node_modules[\\/]react-resizable-panels[\\/]/, priority: 1 },
          ],
        },
      },
    },
  },
  server: {
    port: 3000,
    fs: {
      // Allow the dev server to serve files from the parent directory so that
      // import.meta.glob in src/modules/playground/data/helpContent.ts can resolve
      // ../../../../../src/main/resources/help/*.md at dev time.
      // This restriction does not apply to production builds (Rollup resolves
      // glob imports statically at build time with no path restrictions).
      allow: ['..'],
    },
    proxy: {
      // Proxy WebSocket connections to the Spring Boot backend
      '/ws': {
        target: 'ws://localhost:8085',
        ws: true,
        changeOrigin: true,
      },
      // Proxy API endpoints to the Spring Boot backend
      '/info': {
        target: 'http://localhost:8085',
        changeOrigin: true,
      },
      '/health': {
        target: 'http://localhost:8085',
        changeOrigin: true,
      },
      '/env': {
        target: 'http://localhost:8085',
        changeOrigin: true,
      },
      '/api': {
        target: 'http://localhost:8085',
        changeOrigin: true,
      },
    },
  },
});

