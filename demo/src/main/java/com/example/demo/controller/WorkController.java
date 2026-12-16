package com.example.demo.controller;

import com.example.demo.dto.ImportRequest;
import com.example.demo.dto.WorkSearchResult;
import com.example.demo.model.User;
import com.example.demo.model.Work;
import com.example.demo.service.UserService;
import com.example.demo.service.WorkImportService;
import com.example.demo.service.WorkSearchService;
import com.example.demo.service.WorkService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.example.demo.dto.LibraryItem;
import com.example.demo.service.ProgressService;

import java.util.List;

@RestController
@RequestMapping("/api/works")
public class WorkController {

    private final WorkService workService;
    private final WorkSearchService workSearchService;
    private final WorkImportService workImportService;
    private final UserService userService;
    private final ProgressService progressService;

    public WorkController(WorkService workService,
            WorkSearchService workSearchService,
            WorkImportService workImportService,
            UserService userService,
            ProgressService progressService) {
        this.workService = workService;
        this.workSearchService = workSearchService;
        this.workImportService = workImportService;
        this.userService = userService;
        this.progressService = progressService;
    }

    @GetMapping
    public List<Work> getAllWorks() {
        return workService.getAll();
    }

    @GetMapping("/{id}")
    public Work getById(@PathVariable int id) {
        return workService.getById(id);
    }

    @GetMapping("/search")
    public List<WorkSearchResult> search(@RequestParam("q") String query) {
        return workSearchService.search(query);
    }

    @GetMapping("/my")
    public List<LibraryItem> getMyLibrary(Authentication authentication) {
        String email = authentication.getName();
        User currentUser = userService.findByEmail(email);
        return progressService.getUserLibrary(currentUser);
    }

    @GetMapping("/trending")
    public List<WorkSearchResult> trending() {
        return workSearchService.getTrending();
    }

    @PostMapping("/import")
    public ResponseEntity<Work> importWork(@Valid @RequestBody ImportRequest request,
            Authentication authentication) {
        String email = authentication.getName();
        User currentUser = userService.findByEmail(email);

        Work imported;
        if ("jikan".equals(request.getSource())) {
            imported = workImportService.importFromJikan(request.getExternalId(), currentUser);
        } else if ("mangadex".equals(request.getSource())) {
            imported = workImportService.importFromMangaDex(request.getExternalId(), currentUser);
        } else {
            throw new RuntimeException("Source not supported: " + request.getSource());
        }

        return ResponseEntity.ok(imported);
    }

    /**
     * Admin : re-télécharge en local toutes les covers encore externes.
     * À appeler une fois après ajout du download+storage.
     */
    @PostMapping("/resync-covers")
    public ResponseEntity<java.util.Map<String, Integer>> resyncCovers(Authentication authentication) {
        int updated = workImportService.resyncExternalCovers();
        return ResponseEntity.ok(java.util.Map.of("updated", updated));
    }

    /**
     * Admin : re-fetch le dernier chapitre publié pour chaque Work MangaDex.
     * Utile pour tenir à jour le cap des œuvres en cours.
     */
    @PostMapping("/resync-chapters")
    public ResponseEntity<java.util.Map<String, Integer>> resyncChapters(Authentication authentication) {
        int updated = workImportService.resyncChapterCounts();
        return ResponseEntity.ok(java.util.Map.of("updated", updated));
    }

}