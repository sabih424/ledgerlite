# LedgerLite web

React 19 + TypeScript client for the LedgerLite API, built with Vite.

```bash
npm install
npm run dev     # http://localhost:5173, proxies /api to http://localhost:8081 (override with API_URL)
npm test        # Vitest + React Testing Library
npm run build   # type-check and production build
```

- `src/api.ts`: typed client; API errors arrive as RFC 9457 problem+json and are surfaced by their `detail`.
- `src/money.ts`: money stays in integer cents; conversion happens only when a person types or reads an amount.
- `src/components/`: import panel, monthly budget summary, paged transaction table with inline recategorization.
