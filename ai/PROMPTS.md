# AI notes

## Prompt that shaped the product

> Design direction is settled: mockup A, the Logbook, with B's row density. Build the real frontend shell now, but no full screens yet.

The design request specified the visual system, real navigation and API data, and the constraints against generic dashboard styling. That gave the later screens a consistent direction instead of asking the model to invent a theme page by page. The prompt and response are copied in `ai/sessions/2026-12-27-design-and-build.md`.

## A time the AI was wrong

During the local audit, I initially read pending deliveries as evidence that the worker had stopped. I checked the queue and worker state, found the burst was still draining, waited for it to clear, and reran the failure/replay and automatic-retry checks. Both then passed; the first conclusion was premature.

## A prompt that failed, and the rewrite

The saved sessions do not contain a clear failed prompt, so I am not inventing one. The first design prompt asked for two static directions; the follow-up selected the logbook direction and gave implementation-level constraints for the real frontend. That was a refinement, not a failed attempt.

## A decision against an AI suggestion

The saved conversations do not document a specific rejected AI recommendation. The product decision I can substantiate is choosing the outage report because it answers the morning question about customer impact and recovery. I have not presented that as a disagreement with the AI.

## Rules and tools

`AGENTS.md` records the repository rules: Spring JDBC and hand-written SQL, no UI kit, plain specific copy, and real behavior for controls. No custom agent or skill setup was used for this work.

Tools used in the recorded work include VS Code Copilot, PowerShell, Docker Desktop, Maven, npm, and browser/Playwright checks. An earlier draft named Antigravity and Freebuff; the saved session exports don't corroborate those names, so they aren't claimed as confirmed. This chat's model changed from `mai-code-2-flash` to `gpt-6-luna`; model details for earlier sessions were not available in their saved transcript.

## Paxel

No Paxel report is included. The previous `paxel-report.pdf` was only a placeholder, not a report, so it was removed. I did not upload project prompts to Paxel because its stated workflow sends prompt excerpts to outside AI providers and requires an account; no such upload was authorized. Since there is no report, I cannot honestly claim to disagree with one of its findings.

The files in `ai/sessions/` are copies of the available chat messages from the project sessions. Tool execution output is not included.
