# Keeper

## Riya's problem

Riya needs one dependable record of what arrived and what each receiving app did
with it. Her first job in an outage is to identify affected events, tell whether
retries are still working, and replay only what remains unresolved.

Keeper stores each accepted webhook before acknowledging it, creates one durable
delivery per subscribed destination, and retries each destination independently.
The event detail shows the original payload and every delivery attempt. This is
at-least-once delivery: receiving apps must deduplicate using
`X-Keeper-Event-Id`.

## What existing tools suggest

Recovery depends on which service sent the webhook. [Hookdeck's retry rules](https://hookdeck.com/docs/retries)
let teams configure retryable status codes, linear or exponential backoff, and
up to 50 automatic retries; operators can retry one event or bulk-retry filtered
events. That's a capable managed gateway, but its broad connection and rule
model is more machinery than Riya needs for a small, known set of apps.

The provider dashboards are not one shared recovery queue. [Stripe retries
undelivered events for up to three days](https://docs.stripe.com/events/manage-webhook-endpoints#process-undelivered-events);
for a larger missed backlog, its documented recovery path is to list recent
events with `delivery_success=false`, paginate them, and process them idempotently.
[Shopify retries a failed delivery up to eight times over four hours, then
removes the subscription if failures continue](https://shopify.dev/docs/apps/build/webhooks/troubleshoot).
Its delivery logs cover seven days and may lag by several minutes. [GitHub does
not automatically redeliver failed webhooks](https://docs.github.com/en/webhooks/testing-and-troubleshooting-webhooks/redelivering-webhooks);
an administrator must request a redelivery, and only deliveries from the past
three days are available.

Those are reasonable provider-specific policies, but Riya has to learn each
retry window, find the affected events in separate tools, and reconcile what
each of her own apps received. Keeper's gap is a single incident view across
providers and destinations: persist an event before acknowledging it, track
each destination's attempts independently, show unresolved work, and replay the
selected destination's failures together. Keeper starts its record when it
accepts an event; it cannot recover an event a provider stopped retrying before
Keeper received it. It deliberately trades broad routing and configuration
features for that focused recovery path.

Sources reviewed 2026-12-29: [Hookdeck retries](https://hookdeck.com/docs/retries),
[Stripe undelivered events](https://docs.stripe.com/events/manage-webhook-endpoints#process-undelivered-events),
[Shopify troubleshooting](https://shopify.dev/docs/apps/build/webhooks/troubleshoot),
and [GitHub redelivery](https://docs.github.com/en/webhooks/testing-and-troubleshooting-webhooks/redelivering-webhooks).

## Scope and the extra feature

The core is durable ingest, deduplication, fan-out, automatic retries, delivery
history, and one-event or bulk replay. The built-in receiver simulator lets a
reviewer switch a destination between healthy, failing, and slow without a
separate server.

The extra feature is the outage report: choose a destination and time window,
review affected deliveries, replay unresolved failures together, and copy a
plain-text summary for a support reply. I chose it because it answers the
customer-impact question Riya faces at 9am. Slack alerts and a separate replay
CLI were cut: they add integrations or another workflow before the incident view
is clear.

## Design and next steps

The interface is an incident logbook: warm paper, dark ink, serif headings,
monospace payloads and IDs, fine rules, and red reserved for failures needing
attention. The design sessions selected mockup A's logbook with mockup B's denser
rows. No component library, external fonts, gradients, or decorative charts.

Next I would add authentication and a separately hosted always-on worker. I would
measure recovery time and the number of failed deliveries Riya has to replay
manually, while keeping the 100-events-in-10-seconds acceptance check green.
