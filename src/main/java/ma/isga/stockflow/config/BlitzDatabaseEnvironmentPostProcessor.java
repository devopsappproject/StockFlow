package ma.isga.stockflow.config;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

public class BlitzDatabaseEnvironmentPostProcessor implements EnvironmentPostProcessor {

    private static final String SOURCE_NAME = "stockflowDatabase";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String databaseUrl = firstNonBlank(
                environment.getProperty("SPRING_DATASOURCE_URL"),
                environment.getProperty("DATABASE_URL"));

        if (isBlank(databaseUrl)) {
            return;
        }

        String uri = databaseUri(databaseUrl);
        boolean explicitUser = !isBlank(environment.getProperty("SPRING_DATASOURCE_USERNAME"));
        boolean explicitPassword = !isBlank(environment.getProperty("SPRING_DATASOURCE_PASSWORD"));

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("spring.datasource.url", jdbcUrl(uri, explicitUser, explicitPassword));

        String rawUserInfo = URI.create(uri).getRawUserInfo();
        String user = userFromUserInfo(rawUserInfo);
        String password = passwordFromUserInfo(rawUserInfo);

        if (!explicitUser && !isBlank(user)) {
            properties.put("spring.datasource.username", user);
        }
        if (!explicitPassword && !isBlank(password)) {
            properties.put("spring.datasource.password", password);
        }

        environment.getPropertySources().addFirst(new MapPropertySource(SOURCE_NAME, properties));
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (!isBlank(value)) {
                return value;
            }
        }
        return null;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String databaseUri(String value) {
        String uri = value.trim();
        if (uri.startsWith("jdbc:")) {
            uri = uri.substring("jdbc:".length());
        }
        if (uri.startsWith("postgres://")) {
            uri = "postgresql://" + uri.substring("postgres://".length());
        }
        return uri;
    }

    private String jdbcUrl(String uri, boolean explicitUser, boolean explicitPassword) {
        URI parsed = URI.create(uri);
        StringBuilder jdbc = new StringBuilder("jdbc:")
                .append(parsed.getScheme())
                .append("://");

        if (parsed.getHost() != null) {
            jdbc.append(parsed.getHost());
        }
        if (parsed.getPort() != -1) {
            jdbc.append(':').append(parsed.getPort());
        }
        if (parsed.getRawPath() != null && !parsed.getRawPath().isEmpty()) {
            jdbc.append(parsed.getRawPath());
        }

        Map<String, String> query = parseQuery(parsed.getRawQuery());
        if (!explicitUser) {
            query.putIfAbsent("user", decode(userFromUserInfo(parsed.getRawUserInfo())));
        }
        if (!explicitPassword) {
            query.putIfAbsent("password", decode(passwordFromUserInfo(parsed.getRawUserInfo())));
        }
        query.values().removeIf(this::isBlank);

        if (!query.isEmpty()) {
            jdbc.append('?');
            boolean first = true;
            for (Map.Entry<String, String> entry : query.entrySet()) {
                if (!first) {
                    jdbc.append('&');
                }
                jdbc.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
                first = false;
            }
        }

        return jdbc.toString();
    }

    private Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> query = new LinkedHashMap<>();
        if (isBlank(rawQuery)) {
            return query;
        }
        for (String pair : rawQuery.split("&")) {
            int separator = pair.indexOf('=');
            if (separator < 0) {
                query.put(decode(pair), "");
            } else {
                query.put(decode(pair.substring(0, separator)), decode(pair.substring(separator + 1)));
            }
        }
        return query;
    }

    private String userFromUserInfo(String rawUserInfo) {
        if (isBlank(rawUserInfo)) {
            return "";
        }
        int separator = rawUserInfo.indexOf(':');
        return decode(separator < 0 ? rawUserInfo : rawUserInfo.substring(0, separator));
    }

    private String passwordFromUserInfo(String rawUserInfo) {
        if (isBlank(rawUserInfo)) {
            return "";
        }
        int separator = rawUserInfo.indexOf(':');
        return separator < 0 ? "" : decode(rawUserInfo.substring(separator + 1));
    }

    private String decode(String value) {
        if (value == null) {
            return "";
        }
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
