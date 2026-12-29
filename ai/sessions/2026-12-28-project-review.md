# Project review and update

Session date: 2026-12-28 to 2026-12-29

## User

The user pasted the take-home assignment, preserved verbatim in `../../Brief.md`,
then asked: "can you test this application weather it is build according to the
assisgment or not ?"

## Assistant

## Verdict

The **core product is substantially aligned with the assignment**, and its main recovery flows passed local tests. **The submission is not complete yet**, particularly the research and evidence/artifact requirements.

### Verified locally

- `.\mvnw.cmd test` — **42 tests passed**. `npm run build` — **passed**.
- Sent 100 sample events concurrently: **all 100 were accepted in 0.74 seconds and all 100 could be fetched afterward**.
- Tested fan-out: one simulated app failed while two others succeeded; replaying the failed delivery succeeded.
- Tested transient failure recovery: the delivery entered retrying, then automatically succeeded on attempt 2 after the receiver was made healthy.
- At a 390px mobile viewport, no horizontal overflow appeared; keyboard tab navigation reached the page controls.

These checks support the core behaviors described in [ARCHITECTURE.md](C:/Users/n/Downloads/keeper-take-home-assignment/ARCHITECTURE.md) and implemented in the backend.

### Gaps to address before submission

1. **Submission artifacts are incomplete:** I found no public live URL or demo video, and [ai/sessions/](C:/Users/n/Downloads/keeper-take-home-assignment/ai/sessions) is empty. The [Paxel report](C:/Users/n/Downloads/keeper-take-home-assignment/ai/paxel-report.pdf) is only 600 bytes and one page, so verify it is the full project report. [PRODUCT.md](C:/Users/n/Downloads/keeper-take-home-assignment/PRODUCT.md) also doesn't discuss specific existing products or what their approaches get wrong, despite the research requirement.
2. **Check the Git index before pushing:** the current status shows 2,666 staged files under `frontend/node_modules`, plus deletions of `.gitignore` and `.env.example`. That could make the repository unnecessarily large and omit useful setup safeguards.
3. **There's a frontend console warning:** replayed delivery history can produce duplicate destination keys in [EventsPage.tsx](C:/Users/n/Downloads/keeper-take-home-assignment/frontend/src/pages/EventsPage.tsx:205). Use a key that is unique per delivery chip.
4. **Reliability test coverage is thin:** the 42 passing tests are mostly unit tests; the application context test mocks database access. Add database-backed tests for claiming, retries, lease recovery, ingestion persistence, and replay. See [KeeperApplicationTests.java](C:/Users/n/Downloads/keeper-take-home-assignment/backend/src/test/java/com/keeper/KeeperApplicationTests.java).

The app was tested on localhost, not at a deployed URL. Testing also left **202 synthetic sample events** in the local database; the simulated destination settings were restored.

## User

could you tell me weather this project is build according to the assignment
requirements or not ? please update the project accordingly and also push it to
the github. make sure only the neccessary files is going to be pushed. if
possible can you make the project statup simpler and update the readme.md file
also. also rewite the ai/ files according to the project requirements.

## Assistant

I’ll make the small, directly supported fixes, add a one-command Windows startup
path, and update the docs. I’ll preserve the existing dirty index and push only
an explicit allowlist of changed files; I won’t fabricate AI sessions or a Paxel
report.

## Assistant - Completion

Updated and pushed the selected Keeper files to
`https://github.com/Subinkumar077/keeper`. The changes add a one-command
PowerShell startup script, refresh the README and product research notes, fix
duplicate event-chip keys, and replace the placeholder Paxel file with a truthful
note and available chat transcripts. Generated dependencies and build output
were not pushed.

Verification passed: 42 backend tests, the frontend production build, and the
startup script syntax check. The repository still has no public deployment or
demo video, and no Paxel report was generated.
