package com.keeper.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Locale;

public final class SummaryRefExtractor {

    private SummaryRefExtractor() {
    }

    public static String extract(String sourceSlug, JsonNode payload) {
        try {
            if (payload == null || !payload.isObject() || sourceSlug == null) {
                return null;
            }
            return switch (sourceSlug.toLowerCase(Locale.ROOT)) {
                case "stripe" -> extractStripe(payload);
                case "shopify" -> extractShopify(payload);
                case "github" -> extractGithub(payload);
                default -> null;
            };
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String extractStripe(JsonNode payload) {
        JsonNode object = payload.path("data").path("object");
        String id = nonBlankText(object.get("id"));
        if (id != null) {
            return id;
        }
        return nonBlankText(object.get("receipt_email"));
    }

    private static String extractShopify(JsonNode payload) {
        String orderNumber = nonBlankTextOrNumber(payload.get("order_number"));
        if (orderNumber != null) {
            return orderNumber;
        }
        return nonBlankText(payload.get("email"));
    }

    private static String extractGithub(JsonNode payload) {
        String repo = nonBlankText(payload.path("repository").get("full_name"));
        String after = nonBlankText(payload.get("after"));
        String shortSha = null;
        if (after != null) {
            shortSha = after.length() > 7 ? after.substring(0, 7) : after;
        }
        if (repo != null && shortSha != null) {
            return repo + "@" + shortSha;
        }
        if (repo != null) {
            return repo;
        }
        return shortSha;
    }

    private static String nonBlankText(JsonNode node) {
        if (node == null || !node.isTextual()) {
            return null;
        }
        String value = node.asText().trim();
        return value.isEmpty() ? null : value;
    }

    private static String nonBlankTextOrNumber(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isTextual()) {
            String value = node.asText().trim();
            return value.isEmpty() ? null : value;
        }
        if (node.isNumber()) {
            return node.asText();
        }
        return null;
    }
}
