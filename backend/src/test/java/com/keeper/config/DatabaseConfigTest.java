package com.keeper.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.zaxxer.hikari.HikariConfig;
import org.junit.jupiter.api.Test;

class DatabaseConfigTest {

    @Test
    void convertsRenderPostgresUrlWhenSpringUrlAlsoResolvesToIt() {
        String renderUrl = "postgres://render_user:render_password@db.example.com:5432/keeper?sslmode=require";

        HikariConfig config = DatabaseConfig.buildHikariConfig(
                renderUrl,
                "keeper",
                "keeper",
                renderUrl
        );

        assertEquals(
                "jdbc:postgresql://db.example.com:5432/keeper?sslmode=require",
                config.getJdbcUrl()
        );
        assertEquals("render_user", config.getUsername());
        assertEquals("render_password", config.getPassword());
    }
}
