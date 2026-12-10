package com.jarvis.integration.news.controller;

import com.jarvis.integration.news.dto.NewsResponse;
import com.jarvis.integration.news.service.NewsService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/integrations/news")
public class NewsController {

    private final NewsService newsService;

    public NewsController(NewsService newsService) {
        this.newsService = newsService;
    }

    @GetMapping
    public ResponseEntity<NewsResponse> getHeadlines(
            @RequestParam(defaultValue = "TOP") String category,
            @RequestParam(defaultValue = "5") int limit
    ) {
        return ResponseEntity.ok(newsService.getHeadlines(category, limit));
    }
}
