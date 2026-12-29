# Design directions and frontend shell

Session date: 2026-12-27

## Turn 1 - User

Backend is done. Before I build the real frontend I want to see two design directions as static mockups. No React work in this step, no API calls. Hardcoded realistic content from the seed data (Stripe, Shopify, GitHub; Store App, Analytics, Legacy ERP, Fulfilment API; order #1042 style summaries, real looking times like "Yesterday 14:06 UTC"). Single self contained HTML files with inline CSS, opened straight in the browser.

Make two files: docs/mockups/a.html and docs/mockups/b.html. Each file shows 3 screens stacked with a small label above each: Dashboard, Event detail, Outage report. Put a short header note at the top of each file with the direction name and 3 rules it follows.

The product is an incident logbook for one person, Riya. The job of the main screen is to answer "does anything need me right now, and what happened to this event". Most important first. Not a generic analytics dashboard.

Direction A, "Logbook": warm paper background, dark ink text, serif headings (try Newsreader), system sans body text, mono for IDs, timestamps and payloads (IBM Plex Mono). Thin rules, no shadows, no rounded card grid, tabular numbers, generous line height. One red accent only for things that need her, one calm green for delivered. Feels like a well made paper ledger.

Direction B, "Operations console": same warm neutral family but cooler and tighter, a different heading face (try Space Grotesk or Fraunces), denser rows, a sticky filter bar, left border stripes instead of pills for status, mono everywhere for data. Feels like a tool someone uses all day.

Rules for both:
- No purple, no gradients, no glow, no glass, no emoji. Inline SVG for any icon, or no icon at all.
- No card grid of 4 equal KPI boxes. The top of the dashboard is the list of what needs her now, with counts next to it as plain text.
- Buttons and controls in the mockup must show a real action with a real label ("Replay 9 failed", "Copy summary", "Show recovered"). No "Learn more".
- Copy is plain and specific. No "supercharge", "seamless", "effortless".

What each screen must show:
1. Dashboard: the "needs you" strip at top (Legacy ERP, 9 failed since yesterday 14:00 UTC, with a Replay and a View outage action), then the event list with columns for time, source, event, summary, destination chips with status, and a filter row with status tabs (All, Needs attention, Recovering, Delivered) and a search box. Show one row where one destination is red and two are green. Show the seeded "recovered" state on one row too (calm, not red). Also show a small empty state example under the list, as a static block, with the text "No events match" and the active filter named.
2. Event detail: header with event type, source, summary ref, time, event id in mono, and a Copy JSON action. Payload block with raw JSON in mono, scrollable, fixed height. Delivery timeline per destination: one healthy destination with 1 attempt, one failing destination with 5 attempts showing times, HTTP status, duration and the error, then a replay child row that succeeded. Show which attempt is which clearly.
3. Outage report: destination picker (Legacy ERP), time window (yesterday 14:00 to 14:30 UTC), affected count 9, recovered 3, an hour bucket strip, a compact table of affected events with summary, time, attempts, last error and status, buttons "Replay 9 failed" and "Copy summary", and the "show recovered" toggle. Include the plain text summary preview block that the Copy summary button produces.

Both files must be readable at 390px wide too (one column, no horizontal scroll). Static CSS only.

If your browser tool can screenshot, save PNGs to docs/mockups/screens/a-dashboard.png, a-detail.png, a-outage.png, b-dashboard.png, b-detail.png, b-outage.png and check them yourself for overflow or overlap. If you cannot screenshot, say so and skip it. No backend changes. Commit when both files open cleanly.

## Turn 1 - Assistant

Created and committed both static mockups with six reviewed screenshots.

- [Direction A — Logbook](C:/Users/n/Downloads/keeper-take-home-assignment/docs/mockups/a.html)
- [Direction B — Operations console](C:/Users/n/Downloads/keeper-take-home-assignment/docs/mockups/b.html)
- Screenshots: [a-dashboard.png](C:/Users/n/Downloads/keeper-take-home-assignment/docs/mockups/screens/a-dashboard.png), [a-detail.png](C:/Users/n/Downloads/keeper-take-home-assignment/docs/mockups/screens/a-detail.png), [a-outage.png](C:/Users/n/Downloads/keeper-take-home-assignment/docs/mockups/screens/a-outage.png), [b-dashboard.png](C:/Users/n/Downloads/keeper-take-home-assignment/docs/mockups/screens/b-dashboard.png), [b-detail.png](C:/Users/n/Downloads/keeper-take-home-assignment/docs/mockups/screens/b-detail.png), [b-outage.png](C:/Users/n/Downloads/keeper-take-home-assignment/docs/mockups/screens/b-outage.png).

Verified both in-browser; at 375px—narrower than 390px—there's no horizontal overflow. Payload JSON parses, and the files make no external requests or API calls. No backend changes.

Commit: `719736c` (`Add static design direction mockups`).

## Turn 2 - User

Design direction is settled: mockup A, the Logbook, with B's row density. Build the real frontend shell now, but no full screens yet. Use the existing Vite + React + TS app in /frontend.

Install only react-router-dom (real URLs, so refresh and deep links work). No other dependencies, no UI kit, no Tailwind, no icon package, no animation library.

1. Fonts: no web fonts, no external requests. Use curated system stacks in one place:
- display: "Iowan Old Style", "Palatino Linotype", Palatino, "Book Antiqua", Georgia, serif
- body: system-ui, -apple-system, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif
- mono: ui-monospace, "Cascadia Mono", "SF Mono", Menlo, Consolas, monospace
Check that the serif stack really renders as a serif on Windows and on iOS. Do not fall back to Times.

2. frontend/src/styles/tokens.css with CSS custom properties only:
- paper #F7F3EA, surface #FCFAF4, ink #1A1816, ink-muted #6B6459, rule #DDD4C4, rule-strong #C6BBA6
- alert #A3281D, alert-soft #F3E1DC, ok #2C6A46, ok-soft #E2ECE2, pending #8A6A2F
- focus ring color #1A1816 with 2px offset
- spacing scale 4, 8, 12, 16, 24, 32, 48
- type scale: 12, 13, 14, 16, 20, 26, 34. Body 14, dense table rows 13. Line height 1.45 body, 1.15 display.
- row height 34px desktop, 44px on touch widths, radius max 3px, one hairline rule width 1px
Do not put any raw hex color in component files. Only var(...) from tokens.

3. base.css + AppShell:
- Header: product name in the serif face at 20px, then nav links "Events", "Outages", "Destinations" as real <a> links with active state shown by a 1px underline, not a pill. On the right a single line from GET /api/summary: "Last event 2 minutes ago" and, only when unrecovered failures exist, a link "9 need you" in alert color. No badges with numbers in circles.
- Hairline border under the header, no shadow, no sticky blur. Page max width 1180px, 24px side padding, 16px on phone.
- Footer: one muted line with the app version and the API base. Nothing fake.
- Every page gets a PageHeader component: small serif title, one plain sentence under it that says what the page shows, optional actions slot on the right.
- Focus: visible 2px focus ring on all interactive elements. Real <button> and <a> only, never a div with onClick. Respect prefers-reduced-motion by dropping transitions.

4. API client: src/lib/api.ts with a typed fetch wrapper. Base URL from import.meta.env.VITE_API_BASE or "" for same origin. JSON in, JSON out, non 2xx throws an Error with the server's {"error": "..."} message when present. A useApi hook that returns {data, loading, error, reload}. One shared StatusMessage component for loading and error, with a Retry button. Loading is a plain muted line like "Loading events...", no skeleton shimmer.

5. Routes with react-router-dom in main.tsx: / redirects to /events, /events, /events/:id, /outages, /destinations. Each route is a placeholder page for now, but each one must call a real endpoint and show one honest line of data: /events shows GET /api/events?limit=5 total-ish line, /outages shows GET /api/sources line, /destinations shows GET /api/destinations count, /events/:id shows GET /api/events/{id} event type. This proves wiring. Do not fake numbers.

6. vite.config.ts: dev proxy for /api to http://localhost:8080 and 127.0.0.1 to avoid IPv6 issues.

Anti slop rules, apply now and keep them for every later screen:
- No gradients, no shadows, no blur, no glass, no emoji, no icon font.
- No grid of equal KPI cards. Numbers sit inline in text or in a dense table.
- No marketing words. Labels are sentence case and specific: "Replay 9 failed", "Show recovered", "Copy summary".
- Numbers use font-variant-numeric: tabular-nums and right alignment in tables.
- One accent color per meaning: alert only where Riya must act, ok only for delivered, pending for retrying.
- No animated counters, no fade in on scroll. One 120ms color transition on hover is enough.

Check: npm run build passes with no TS errors. Start the Vite dev server and the backend on a seeded DB, then confirm each route renders and shows real API data, and the nav works. Show the build output and one screenshot or a short note per route if your browser tool works. Then commit.

## Turn 2 - Assistant

Implemented and committed the frontend shell; no backend files changed.

- Added the token system and responsive base styles in [tokens.css](C:/Users/n/Downloads/keeper-take-home-assignment/frontend/src/styles/tokens.css) and [base.css](C:/Users/n/Downloads/keeper-take-home-assignment/frontend/src/styles/base.css), plus the API summary shell in [AppShell.tsx](C:/Users/n/Downloads/keeper-take-home-assignment/frontend/src/components/AppShell.tsx).
- Added the typed JSON client and `useApi` hook in [api.ts](C:/Users/n/Downloads/keeper-take-home-assignment/frontend/src/lib/api.ts) and [useApi.ts](C:/Users/n/Downloads/keeper-take-home-assignment/frontend/src/hooks/useApi.ts). Routes use real endpoints; loading and API errors include Retry.
- Added React Router and the `127.0.0.1:8080` API proxy in [vite.config.ts](C:/Users/n/Downloads/keeper-take-home-assignment/frontend/vite.config.ts).

**Verification:** `npm run build` passed (`tsc -b`; Vite built 52 modules). Browser checks showed 5 events, `payment_intent.succeeded` for a real event detail, 3 sources, and 4 destinations. Navigation, root redirect, and detail-page refresh worked; the error response and Retry action were also checked. At 390px, page width matched viewport width with no horizontal overflow.

Windows rendered the serif heading, and Palatino Linotype, Book Antiqua, and Georgia are installed. I couldn't directly test on an iOS device; the requested stack starts with Iowan Old Style and has serif fallbacks, with no Times entry.

Commit: `60ca975` (`Build frontend shell and API routes`).
