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

Hookdeck documents a flexible inbound gateway built around sources, destinations,
connections, retry rules, filtering, and event/attempt inspection. Stripe's
Workbench manages Stripe event destinations, but Riya also needs to reconcile
Shopify, GitHub, and her own receiving apps. These products address different
parts of the problem; the gap Keeper targets is the small team's incident view:
which destination is failing, which events are affected, and what can be replayed
now. Keeper deliberately trades broad routing/configuration features for that
focused recovery path.

Sources reviewed 2026-12-29:
[Hookdeck inbound webhooks](https://hookdeck.com/docs/use-cases/receive-webhooks),
[Hookdeck docs](https://hookdeck.com/docs), and
[Stripe webhook setup](https://docs.stripe.com/webhooks#automatic-retries).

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
