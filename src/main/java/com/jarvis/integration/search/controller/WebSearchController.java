package com.jarvis.integration.search.controller;

import com.jarvis.integration.search.dto.WebSearchResponse;
import com.jarvis.integration.search.service.WebSearchService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/integrations/search")
public class WebSearchController {

    private final WebSearchService webSearchService;

    public WebSearchController(WebSearchService webSearchService) {
        this.webSearchService = webSearchService;
    }

    @GetMapping
    public ResponseEntity<WebSearchResponse> search(
            @RequestParam String q,
            @RequestParam(defaultValue = "5") int limit
    ) {
        return ResponseEntity.ok(webSearchService.search(q, limit));
    }
}
