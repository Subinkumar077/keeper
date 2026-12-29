package com.keeper.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.net.URI;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class DatabaseConfig {

    @Bean
    @Primary
    public DataSource dataSource(
            @Value("${DATABASE_URL:}") String databaseUrl,
            @Value("${DATABASE_USER:keeper}") String databaseUser,
            @Value("${DATABASE_PASSWORD:keeper}") String databasePassword,
            @Value("${spring.datasource.url:}") String springUrl
    ) {
        return new HikariDataSource(
                buildHikariConfig(databaseUrl, databaseUser, databasePassword, springUrl)
        );
    }

    static HikariConfig buildHikariConfig(
            String databaseUrl,
            String databaseUser,
            String databasePassword,
            String springUrl
    ) {
        String jdbcUrl;
        String username = databaseUser;
        String password = databasePassword;

        if (databaseUrl != null && !databaseUrl.isBlank()
                && (databaseUrl.startsWith("postgres://") || databaseUrl.startsWith("postgresql://"))) {
            try {
                URI uri = URI.create(databaseUrl.replaceFirst("^postgres(ql)?://", "postgresql://"));
                String host = uri.getHost();
                int port = uri.getPort() > 0 ? uri.getPort() : 5432;
                String path = uri.getPath();
                if (path == null || path.isBlank() || path.equals("/")) {
                    path = "/keeper";
                }
                jdbcUrl = "jdbc:postgresql://" + host + ":" + port + path;
                if (uri.getQuery() != null && !uri.getQuery().isBlank()) {
                    jdbcUrl += "?" + uri.getQuery();
                }
                if (uri.getUserInfo() != null && !uri.getUserInfo().isBlank()) {
                    String[] parts = uri.getUserInfo().split(":", 2);
                    username = parts[0];
                    if (parts.length > 1) {
                        password = parts[1];
                    }
                }
            } catch (Exception e) {
                jdbcUrl = databaseUrl;
            }
        } else if (springUrl != null && !springUrl.isBlank() && !springUrl.startsWith("${")) {
            jdbcUrl = springUrl;
        } else if (databaseUrl != null && !databaseUrl.isBlank()) {
            jdbcUrl = databaseUrl;
        } else {
            jdbcUrl = "jdbc:postgresql://127.0.0.1:5433/keeper";
        }

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(1);
        return config;
    }
}
