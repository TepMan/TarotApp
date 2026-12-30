package com.tarotapp.controller;

import com.tarotapp.api.TarotAnalysisRequest;
import com.tarotapp.service.TarotAnalysisService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/ai")
public class TarotAnalysisController {

    private final TarotAnalysisService tarotAnalysisService;

    public TarotAnalysisController(TarotAnalysisService tarotAnalysisService) {
        this.tarotAnalysisService = tarotAnalysisService;
    }

    @PostMapping(path = "/readings", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> analyzeReading(@RequestBody TarotAnalysisRequest request) {
        String prompt = tarotAnalysisService.createUserPrompt(request);
        HttpHeaders headers = new HttpHeaders();
        headers.setCacheControl("no-cache, no-transform");
        headers.set("X-Accel-Buffering", "no");
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .body(tarotAnalysisService.streamAnalysis(prompt));
    }
}
