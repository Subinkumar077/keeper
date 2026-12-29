package com.keeper.api;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SpaController {

    private final Resource index = new ClassPathResource("static/index.html");

    @GetMapping({"/", "/events", "/events/*", "/outages", "/destinations", "/sandbox", "/destinations/*"})
    public ResponseEntity<Resource> spa() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(index);
    }
}
