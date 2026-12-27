package com.keeper.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class QueryValidationTest {

    @Test
    void cursorEncodeAndDecodeRoundTrip() {
        Instant now = Instant.parse("2026-12-27T14:22:33.123456Z");
        UUID id = UUID.fromString("314ce53e-a6a7-4389-a1db-36864f59940c");
        String encoded = QueryValidation.encodeCursor(now, id);
        var decoded = QueryValidation.decodeCursor(encoded);
        assertEquals(now, decoded.receivedAt());
        assertEquals(id, decoded.id());
    }

    @Test
    void cursorDecodeHandlesBlankAndRejectsInvalid() {
        assertNull(QueryValidation.decodeCursor(null));
        assertNull(QueryValidation.decodeCursor("   "));
        assertThrows(ApiException.class, () -> QueryValidation.decodeCursor("only-one-part"));
        assertThrows(ApiException.class, () -> QueryValidation.decodeCursor("not-a-date|" + UUID.randomUUID()));
        assertThrows(ApiException.class, () -> QueryValidation.decodeCursor("2026-12-27T14:22:33Z|not-a-uuid"));
    }

    @Test
    void validatesEventStatus() {
        assertEquals("all", QueryValidation.validateEventStatus(null));
        assertEquals("all", QueryValidation.validateEventStatus(""));
        assertEquals("needs_attention", QueryValidation.validateEventStatus("NEEDS_ATTENTION"));
        assertEquals("delivered", QueryValidation.validateEventStatus("delivered"));
        ApiException ex = assertThrows(ApiException.class, () -> QueryValidation.validateEventStatus("broken"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.status());
    }

    @Test
    void parsesIsoTimestamps() {
        Instant parsed = QueryValidation.parseIsoInstant("2026-12-26T14:00:00Z", "from");
        assertEquals(Instant.parse("2026-12-26T14:00:00Z"), parsed);
        assertNull(QueryValidation.parseIsoInstant(" ", "from"));
        assertThrows(ApiException.class, () -> QueryValidation.parseIsoInstant("yesterday", "from"));
    }

    @Test
    void validatesOutageWindowBounds() {
        Instant start = Instant.parse("2026-12-26T14:00:00Z");
        QueryValidation.validateOutageWindow(start, start.plus(1, ChronoUnit.HOURS));
        QueryValidation.validateOutageWindow(start, start.plus(30, ChronoUnit.DAYS));

        assertThrows(ApiException.class, () -> QueryValidation.validateOutageWindow(start, start));
        assertThrows(ApiException.class, () -> QueryValidation.validateOutageWindow(start.plusSeconds(1), start));
        assertThrows(ApiException.class, () -> QueryValidation.validateOutageWindow(start, start.plus(31, ChronoUnit.DAYS)));
    }

    @Test
    void validatesDestinationPatchFields() {
        var valid = new ApiDtos.DestinationPatchRequest("Store", false, "healthy", 200, 0, 5, 5000, 2, null);
        QueryValidation.validateDestinationPatch(valid, "simulated", false);

        var badMode = new ApiDtos.DestinationPatchRequest(null, null, "exploded", null, null, null, null, null, null);
        assertThrows(ApiException.class, () -> QueryValidation.validateDestinationPatch(badMode, "simulated", false));

        var badStatus = new ApiDtos.DestinationPatchRequest(null, null, null, 99, null, null, null, null, null);
        assertThrows(ApiException.class, () -> QueryValidation.validateDestinationPatch(badStatus, "simulated", false));

        var badDelay = new ApiDtos.DestinationPatchRequest(null, null, null, null, 60001, null, null, null, null);
        assertThrows(ApiException.class, () -> QueryValidation.validateDestinationPatch(badDelay, "simulated", false));

        var badAttempts = new ApiDtos.DestinationPatchRequest(null, null, null, null, null, 11, null, null, null);
        assertThrows(ApiException.class, () -> QueryValidation.validateDestinationPatch(badAttempts, "simulated", false));

        var badTimeout = new ApiDtos.DestinationPatchRequest(null, null, null, null, null, null, 50, null, null);
        assertThrows(ApiException.class, () -> QueryValidation.validateDestinationPatch(badTimeout, "simulated", false));

        var badInFlight = new ApiDtos.DestinationPatchRequest(null, null, null, null, null, null, null, 0, null);
        assertThrows(ApiException.class, () -> QueryValidation.validateDestinationPatch(badInFlight, "simulated", false));

        var realUrlWhenOff = new ApiDtos.DestinationPatchRequest(null, null, null, null, null, null, null, null, "https://example.com/hook");
        assertThrows(ApiException.class, () -> QueryValidation.validateDestinationPatch(realUrlWhenOff, "http", false));

        var httpUrlWhenOn = new ApiDtos.DestinationPatchRequest(null, null, null, null, null, null, null, null, "http://example.com/hook");
        assertThrows(ApiException.class, () -> QueryValidation.validateDestinationPatch(httpUrlWhenOn, "http", true));

        var httpsUrlWhenOn = new ApiDtos.DestinationPatchRequest(null, null, null, null, null, null, null, null, "https://example.com/hook");
        QueryValidation.validateDestinationPatch(httpsUrlWhenOn, "http", true);
    }
}
