package com.viegym.backend.admin;

import com.viegym.backend.common.exception.ApiException;
import java.net.URI;
import java.util.Locale;
import java.util.Set;

final class YouTubeLink {
    private YouTubeLink() {}

    static String normalize(String input) {
        if (input == null || input.isBlank()) return null;
        String id = null;
        try {
            URI uri = URI.create(input.strip());
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getRawUserInfo() == null && uri.getPort() == -1) {
                String host = uri.getHost().toLowerCase(Locale.ROOT);
                String path = uri.getRawPath();
                if (host.equals("youtu.be") && path.startsWith("/")) {
                    id = path.substring(1);
                } else if (Set.of("youtube.com", "www.youtube.com", "m.youtube.com").contains(host)) {
                    if (path.equals("/watch") && uri.getRawQuery() != null) {
                        for (String pair : uri.getRawQuery().split("&")) {
                            if (pair.startsWith("v=")) {
                                if (id != null) throw new IllegalArgumentException();
                                id = pair.substring(2);
                            }
                        }
                    } else if (path.matches("/(shorts|embed|live)/[^/]+")) {
                        id = path.substring(path.lastIndexOf('/') + 1);
                    }
                }
            }
        } catch (IllegalArgumentException invalid) {
            id = null;
        }
        if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) {
            throw ApiException.validation("youtubeUrl", "Hãy nhập liên kết HTTPS của một video YouTube.");
        }
        return "https://www.youtube.com/watch?v=" + id;
    }
}
