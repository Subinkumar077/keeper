package com.keeper.demo;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class SamplePayloadBuilder {

    public record BuiltSample(
            String payloadRaw,
            String eventTypeHeader,
            String idempotencyKey
    ) {
    }

    private static final String[] CUSTOMERS = {
            "maya.patel@example.com",
            "liam.chen@example.com",
            "sofia.garcia@example.com",
            "noah.williams@example.com",
            "priya.nair@example.com",
            "david.kim@example.com"
    };

    private static final String[] CURRENCIES = {"usd", "eur", "gbp"};

    private SamplePayloadBuilder() {
    }

    public static BuiltSample build(String sourceSlug, String preset) {
        if (preset == null || preset.isBlank()) {
            throw new IllegalArgumentException("Preset is required");
        }
        String normalizedPreset = preset.trim().toLowerCase(Locale.ROOT);
        String uniqueToken = UUID.randomUUID().toString().replace("-", "");
        String shortHex = uniqueToken.substring(0, 12);
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        String customer = CUSTOMERS[rng.nextInt(CUSTOMERS.length)];
        String currency = CURRENCIES[rng.nextInt(CURRENCIES.length)];
        int amountCents = (rng.nextInt(18, 290)) * 100 + 99;
        int orderNumber = 1040 + rng.nextInt(1, 900);
        long nowEpoch = Instant.now().getEpochSecond();

        return switch (normalizedPreset) {
            case "payment_succeeded" -> {
                String eventId = "evt_" + uniqueToken.substring(0, 20);
                String piId = "pi_3Q" + shortHex;
                String json = """
                        {"id":"%s","type":"payment_intent.succeeded","created":%d,"data":{"object":{"id":"%s","amount":%d,"currency":"%s","receipt_email":"%s","status":"succeeded"}}}
                        """.formatted(eventId, nowEpoch, piId, amountCents, currency, customer).trim();
                yield new BuiltSample(json, "payment_intent.succeeded", eventId);
            }
            case "payment_failed" -> {
                String eventId = "evt_" + uniqueToken.substring(0, 20);
                String piId = "pi_3Q" + shortHex;
                String json = """
                        {"id":"%s","type":"payment_intent.payment_failed","created":%d,"data":{"object":{"id":"%s","amount":%d,"currency":"%s","receipt_email":"%s","status":"requires_payment_method","last_payment_error":{"code":"card_declined","message":"Your card was declined."}}}}
                        """.formatted(eventId, nowEpoch, piId, amountCents, currency, customer).trim();
                yield new BuiltSample(json, "payment_intent.payment_failed", eventId);
            }
            case "order_created" -> {
                long orderId = 5600000000L + rng.nextLong(100000, 999999);
                String price = String.format(Locale.ROOT, "%.2f", amountCents / 100.0);
                String json = """
                        {"id":%d,"order_number":%d,"email":"%s","currency":"%s","total_price":"%s","financial_status":"paid","created_at":"%s"}
                        """.formatted(orderId, orderNumber, customer, currency.toUpperCase(Locale.ROOT), price, Instant.now()).trim();
                yield new BuiltSample(json, "orders/create", "shp_" + orderId);
            }
            case "push" -> {
                String afterSha = uniqueToken + "a1b2c3d4";
                String deliveryId = UUID.randomUUID().toString();
                String json = """
                        {"ref":"refs/heads/main","after":"%s","repository":{"full_name":"acme-store/checkout-api"},"pusher":{"name":"riya","email":"riya@acme-store.example"}}
                        """.formatted(afterSha).trim();
                yield new BuiltSample(json, "push", deliveryId);
            }
            case "unknown_shape" -> {
                String id = "unk_" + shortHex;
                String json = """
                        {"id":"%s","note":"sample event with unrecognized payload shape","source_hint":"%s","seq":%d}
                        """.formatted(id, sourceSlug == null ? "unknown" : sourceSlug, rng.nextInt(1, 9999)).trim();
                yield new BuiltSample(json, "custom.ping", id);
            }
            case "invalid_json" -> {
                String id = "raw_" + shortHex;
                yield new BuiltSample(
                        "not-json payload ref=" + id + " received_at=" + Instant.now(),
                        null,
                        id
                );
            }
            default -> throw new IllegalArgumentException("Unknown preset: " + preset);
        };
    }
}
