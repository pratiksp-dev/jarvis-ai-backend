package com.jarvis.integration.webpage.controller;

import com.jarvis.integration.webpage.dto.WebpageSummaryResponse;
import com.jarvis.integration.webpage.service.WebpageReaderService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/integrations/webpage")
public class WebpageController {

    private final WebpageReaderService webpageReaderService;

    public WebpageController(WebpageReaderService webpageReaderService) {
        this.webpageReaderService = webpageReaderService;
    }

    @GetMapping
    public ResponseEntity<WebpageSummaryResponse> read(@RequestParam String url) {
        return ResponseEntity.ok(webpageReaderService.readPublicPage(url));
    }
}
