package com.example.demo.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
                .defaultHeader("User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
                                + "AppleWebKit/537.36 (KHTML, like Gecko) "
                                + "Chrome/120.0.0.0 Safari/537.36")
                .defaultHeader("Accept",
                        "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .defaultHeader("Accept-Language", "en-US,en;q=0.9")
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
            ResponseEntity<byte[]> response = httpClient.get()
                    .uri(URI.create(externalUrl))
                    .retrieve()
                    .toEntity(byte[].class);

            byte[] bytes = response.getBody();
            MediaType contentType = response.getHeaders().getContentType();

            // 1. Vérif Content-Type : refuse si ce n'est pas une image
            if (contentType == null || !contentType.toString().startsWith("image/")) {
                log.warn("Cover rejected for {}-{}: content-type is {} (expected image/*)",
                        source, externalId, contentType);
                return externalUrl;
            }

            // 2. Vérif taille minimale (évite les blobs vides ou erreurs)
            if (bytes == null || bytes.length < 1000) {
                log.warn("Cover rejected for {}-{}: too small ({} bytes)",
                        source, externalId, bytes == null ? 0 : bytes.length);
                return externalUrl;
            }

            // 3. Vérif magic bytes : JPEG (FF D8), PNG (89 50 4E 47) ou WebP (RIFF...WEBP)
            if (!isValidImageHeader(bytes)) {
                log.warn("Cover rejected for {}-{}: not a valid image header",
                        source, externalId);
                return externalUrl;
            }

            Files.write(target, bytes,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);

            log.info("Cover saved: {} ({} bytes, {})",
                    target.getFileName(), bytes.length, contentType);
            return urlPrefix + "/" + filename;
        } catch (RestClientException | IOException e) {
            log.warn("Cover download failed for {}-{}: {}",
                    source, externalId, e.getMessage());
            return externalUrl;
        }
    }

    /**
     * Vérifie les magic bytes pour confirmer que c'est bien une image.
     */
    private boolean isValidImageHeader(byte[] bytes) {
        if (bytes.length < 12) return false;
        // JPEG : FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return true;
        }
        // PNG : 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return true;
        }
        // WebP : RIFF....WEBP
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return true;
        }
        return false;
    }

    /**
     * Only allow filesystem-safe characters in the filename.
     */
    private String sanitize(String s) {
        return s.replaceAll("[^a-zA-Z0-9\\-_]", "_");
    }
}
