package com.keeper.ingest;

import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class IngestController {

    private static final int MAX_PAYLOAD_BYTES = 512 * 1024;
    private static final String HEADER_TOKEN = "X-Keeper-Token";
    private static final String HEADER_EVENT_TYPE = "X-Keeper-Event-Type";
    private static final String HEADER_IDEMPOTENCY_KEY = "Idempotency-Key";

    private final IngestService ingestService;

    public IngestController(IngestService ingestService) {
        this.ingestService = ingestService;
    }

    @PostMapping("/api/ingest/{sourceSlug}")
    public ResponseEntity<?> ingest(
            @PathVariable String sourceSlug,
            HttpServletRequest request
    ) throws IOException {
        byte[] rawBytes = readBodyWithLimit(request.getInputStream(), MAX_PAYLOAD_BYTES);
        if (rawBytes == null) {
            return error(HttpStatus.PAYLOAD_TOO_LARGE, "Payload exceeds 512 KB limit");
        }
        if (rawBytes.length == 0) {
            return error(HttpStatus.BAD_REQUEST, "Request body is empty");
        }

        String payloadRaw = new String(rawBytes, StandardCharsets.UTF_8);
        Map<String, Object> headers = extractHeaders(request);

        try {
            IngestResponse response = ingestService.ingest(
                    sourceSlug,
                    request.getHeader(HEADER_TOKEN),
                    headers,
                    payloadRaw,
                    request.getHeader(HEADER_EVENT_TYPE),
                    request.getHeader(HEADER_IDEMPOTENCY_KEY)
            );
            HttpStatus status = response.duplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED;
            return ResponseEntity.status(status).body(response);
        } catch (IngestService.SourceNotFoundException e) {
            return error(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (IngestService.InvalidTokenException e) {
            return error(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }

    private static byte[] readBodyWithLimit(InputStream inputStream, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = inputStream.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static Map<String, Object> extractHeaders(HttpServletRequest request) {
        Map<String, Object> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        if (names == null) {
            return headers;
        }
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            String lower = name.toLowerCase(Locale.ROOT);
            Enumeration<String> valuesEnum = request.getHeaders(name);
            List<String> values = new ArrayList<>();
            while (valuesEnum.hasMoreElements()) {
                values.add(valuesEnum.nextElement());
            }
            if (values.size() == 1) {
                headers.put(lower, values.getFirst());
            } else if (values.size() > 1) {
                headers.put(lower, values);
            }
        }
        return headers;
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
