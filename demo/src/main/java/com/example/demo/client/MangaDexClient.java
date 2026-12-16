package com.example.demo.client;

import com.example.demo.dto.mangadex.MangaDexManga;
import com.example.demo.dto.mangadex.MangaDexMangaResponse;
import com.example.demo.dto.mangadex.MangaDexSearchResponse;
import com.example.demo.exception.ExternalApiUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Iterator;

@Slf4j
@Component
public class MangaDexClient {

    private final RestClient mangaDexRestClient;
    private final ObjectMapper objectMapper;

    public MangaDexClient(
            @Qualifier("mangaDexRestClient") RestClient mangaDexRestClient,
            ObjectMapper objectMapper) {
        this.mangaDexRestClient = mangaDexRestClient;
        this.objectMapper = objectMapper;
    }

    public MangaDexSearchResponse searchManga(String query) {
        try {
            return mangaDexRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/manga")
                            .queryParam("title", query)
                            .queryParam("limit", 10)
                            .queryParam("contentRating[]", "safe", "suggestive")
                            .queryParam("includes[]", "cover_art")
                            .build())
                    .retrieve()
                    .body(MangaDexSearchResponse.class);
        } catch (RestClientException e) {
            throw new ExternalApiUnavailableException(
                    "MangaDex API is currently unavailable (search)", e);
        }
    }

    public MangaDexSearchResponse getTopManga() {
        try {
            return mangaDexRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/manga")
                            .queryParam("order[followedCount]", "desc")
                            .queryParam("limit", 20)
                            .queryParam("contentRating[]", "safe", "suggestive")
                            .queryParam("includes[]", "cover_art")
                            .build())
                    .retrieve()
                    .body(MangaDexSearchResponse.class);
        } catch (RestClientException e) {
            throw new ExternalApiUnavailableException(
                    "MangaDex API is currently unavailable (trending)", e);
        }
    }

    /**
     * Récupère le numéro du dernier chapitre publié (toute langue confondue).
     * Retourne 0 si inconnu ou en cas d'erreur réseau — comportement sûr :
     * un total à 0 désactive naturellement le cap côté validation.
     */
    public int getLatestChapterNumber(String mangaId) {
        try {
            String json = mangaDexRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/manga/{id}/aggregate")
                            .build(mangaId))
                    .retrieve()
                    .body(String.class);

            if (json == null || json.isEmpty()) return 0;
            JsonNode response = objectMapper.readTree(json);

            if (!response.has("volumes")) return 0;

            double max = 0.0;
            JsonNode volumes = response.get("volumes");
            Iterator<JsonNode> volIter = volumes.elements();
            while (volIter.hasNext()) {
                JsonNode chapters = volIter.next().get("chapters");
                if (chapters == null) continue;
                Iterator<JsonNode> chapIter = chapters.elements();
                while (chapIter.hasNext()) {
                    JsonNode chapterField = chapIter.next().get("chapter");
                    if (chapterField == null || chapterField.isNull()) continue;
                    try {
                        double n = Double.parseDouble(chapterField.asText());
                        if (n > max) max = n;
                    } catch (NumberFormatException ignore) {
                        // chapitres non numériques (ex: "Oneshot") → ignorés
                    }
                }
            }
            return (int) Math.floor(max);
        } catch (RestClientException e) {
            log.warn("MangaDex aggregate unavailable for {}: {}", mangaId, e.getMessage());
            return 0;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("MangaDex aggregate JSON invalid for {}: {}", mangaId, e.getMessage());
            return 0;
        }
    }

    public MangaDexManga getMangaById(String id) {
        try {
            MangaDexMangaResponse response = mangaDexRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/manga/{id}")
                            .queryParam("includes[]", "cover_art", "author")
                            .build(id))
                    .retrieve()
                    .body(MangaDexMangaResponse.class);

            if (response == null || response.getData() == null) {
                return null;
            }
            return response.getData();
        } catch (RestClientException e) {
            throw new ExternalApiUnavailableException(
                    "MangaDex API is currently unavailable (import id=" + id + ")", e);
        }
    }
}
