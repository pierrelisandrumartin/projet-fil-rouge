package com.example.demo.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Duration;

/**
 * Downloads cover images from external sources and stores them locally,
 * so nginx can serve them from our own domain without depending on
 * external CDNs (which may apply anti-hotlinking protection).
 */
@Service
public class CoverStorageService {

    private static final Logger log = LoggerFactory.getLogger(CoverStorageService.class);

    private final Path storageRoot;
    private final String urlPrefix;
    private final RestClient httpClient;

    public CoverStorageService(
            @Value("${covers.storage.path}") String storagePath,
            @Value("${covers.url.prefix}") String urlPrefix
    ) {
        this.storageRoot = Paths.get(storagePath);
        this.urlPrefix = urlPrefix.endsWith("/")
                ? urlPrefix.substring(0, urlPrefix.length() - 1)
                : urlPrefix;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));

        this.httpClient = RestClient.builder()
                .defaultHeader("User-Agent", "Mozilla/5.0 (Yomi/1.0)")
                .requestFactory(factory)
                .build();
    }

    @PostConstruct
    public void init() {
        try {
            Files.createDirectories(storageRoot);
            log.info("Covers storage directory ready: {}", storageRoot);
        } catch (IOException e) {
            log.error("Cannot create covers directory {}: {}", storageRoot, e.getMessage());
        }
    }

    /**
     * Downloads the image at externalUrl and stores it locally as
     * {source}-{externalId}.jpg. Returns the local URL on success,
     * or the original externalUrl as fallback on failure.
     */
    public String downloadAndStore(String source, String externalId, String externalUrl) {
        if (externalUrl == null || externalUrl.isBlank()) return externalUrl;
        if (externalId == null || externalId.isBlank()) return externalUrl;

        String filename = sanitize(source) + "-" + sanitize(externalId) + ".jpg";
        Path target = storageRoot.resolve(filename);

        try {
            byte[] bytes = httpClient.get()
                    .uri(URI.create(externalUrl))
                    .retrieve()
                    .body(byte[].class);

            if (bytes == null || bytes.length < 100) {
                log.warn("Downloaded cover empty/too small for {}-{}: {} bytes",
                        source, externalId, bytes == null ? 0 : bytes.length);
                return externalUrl;
            }

            Files.write(target, bytes,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);

            log.info("Cover saved: {} ({} bytes)", target.getFileName(), bytes.length);
            return urlPrefix + "/" + filename;
        } catch (RestClientException | IOException e) {
            log.warn("Cover download failed for {}-{}: {}",
                    source, externalId, e.getMessage());
            return externalUrl;
        }
    }

    /**
     * Only allow filesystem-safe characters in the filename.
     */
    private String sanitize(String s) {
        return s.replaceAll("[^a-zA-Z0-9\\-_]", "_");
    }
}
