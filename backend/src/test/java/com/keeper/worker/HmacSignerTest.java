package com.keeper.worker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class HmacSignerTest {

    @Test
    void computesExpectedSha256HmacHeader() {
        // Verified via HMAC-SHA256("{\"hello\":\"world\"}", "test-secret")
        String sig = HmacSigner.sign("{\"hello\":\"world\"}", "test-secret");
        assertEquals(
                "sha256=84cc33df716ed0b0598f07437c94069ace3730358778a592bd6bbd1423d111f3",
                sig
        );
    }

    @Test
    void returnsNullWhenSecretMissingOrBlank() {
        assertNull(HmacSigner.sign("{}", null));
        assertNull(HmacSigner.sign("{}", "   "));
    }
}
