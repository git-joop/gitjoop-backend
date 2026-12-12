package com.gitjoop.web.repoimage;

import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.repoimage.ServedRepoImage;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

@Controller
class RepoImageController {

    static final String CACHE_CONTROL = "public, max-age=31536000, immutable";
    private static final Pattern FILE = Pattern.compile("([1-9][0-9]{0,17})-([0-9a-f]{8})\\.(jpg|png)");

    private final RepoImageQuery images;

    RepoImageController(RepoImageQuery images) {
        this.images = images;
    }

    @GetMapping("/repo-images/{file}")
    ResponseEntity<byte[]> image(@PathVariable("file") String file) {
        Matcher m = FILE.matcher(file);
        if (!m.matches()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        ServedRepoImage image = images.served(Long.parseLong(m.group(1)), m.group(2), m.group(3))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL)
                .contentType(MediaType.parseMediaType(image.contentType()))
                .body(image.bytes());
    }
}
