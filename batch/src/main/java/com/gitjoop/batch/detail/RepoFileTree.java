package com.gitjoop.batch.detail;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.json.JsonMapper;

final class RepoFileTree {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private RepoFileTree() {}

    static List<RepoFile> read(InputStream body) {
        try (JsonParser parser = JSON.createParser(body)) {
            List<RepoFile> files = null;
            if (parser.nextToken() == JsonToken.START_OBJECT) {
                while (nextProperty(parser)) {
                    String property = parser.currentName();
                    JsonToken value = parser.nextToken();
                    if ("tree".equals(property) && value == JsonToken.START_ARRAY) {
                        files = entries(parser);
                    } else {
                        parser.skipChildren();
                    }
                }
            }
            if (files == null) {
                throw new GitHubClientException("파일 목록 응답에 tree가 없습니다.");
            }
            return files;
        } catch (JacksonException e) {
            throw new GitHubClientException("파일 목록 응답을 읽지 못했습니다.", e);
        }
    }

    private static List<RepoFile> entries(JsonParser parser) {
        List<RepoFile> files = new ArrayList<>();
        JsonToken token = parser.nextToken();
        while (token != null && token != JsonToken.END_ARRAY) {
            if (token == JsonToken.START_OBJECT) {
                RepoFile file = entry(parser);
                if (file != null) {
                    files.add(file);
                }
            } else {
                parser.skipChildren();
            }
            token = parser.nextToken();
        }
        return files;
    }

    private static @Nullable RepoFile entry(JsonParser parser) {
        String path = null;
        String mode = "";
        String type = "";
        long size = 0;
        while (nextProperty(parser)) {
            String property = parser.currentName();
            parser.nextToken();
            switch (property) {
                case "path" -> path = parser.getValueAsString();
                case "mode" -> mode = parser.getValueAsString("");
                case "type" -> type = parser.getValueAsString("");
                case "size" -> size = parser.getValueAsLong();
                default -> parser.skipChildren();
            }
        }
        return path == null ? null : new RepoFile(path, mode, type, size);
    }

    private static boolean nextProperty(JsonParser parser) {
        return parser.nextToken() == JsonToken.PROPERTY_NAME;
    }
}
