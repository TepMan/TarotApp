package com.tarotapp.controller;

import com.tarotapp.service.TarotAnalysisService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@WebMvcTest(TarotAnalysisController.class)
class TarotAnalysisControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TarotAnalysisService tarotAnalysisService;

    @Test
    void disablesProxyBufferingForStreamingAnalysis() throws Exception {
        SseEmitter emitter = new SseEmitter();
        when(tarotAnalysisService.createUserPrompt(org.mockito.ArgumentMatchers.any()))
                .thenReturn("prompt");
        when(tarotAnalysisService.streamAnalysis("prompt")).thenReturn(emitter);

        var result = mockMvc.perform(post("/api/ai/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "spreadId": "single-card",
                                  "question": "Was ist wichtig?",
                                  "selections": {
                                    "today": { "cardName": "Der Narr", "orientation": "upright" }
                                  }
                                }
                                """))
                .andExpect(request().asyncStarted())
                .andExpect(header().string("Cache-Control", "no-cache, no-transform"))
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andReturn();

        emitter.send(SseEmitter.event().name("token").data("Teilantwort"));
        emitter.complete();
        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Teilantwort")));
        verify(tarotAnalysisService).streamAnalysis("prompt");
    }

    @Test
    void returnsJsonErrorWhenAnalysisIsDisabled() throws Exception {
        when(tarotAnalysisService.createUserPrompt(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Die KI-Auswertung ist deaktiviert."));

        mockMvc.perform(post("/api/ai/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Die KI-Auswertung ist deaktiviert."));
    }

    @Test
    void returnsJsonErrorWhenAnalysisIsAlreadyRunning() throws Exception {
        when(tarotAnalysisService.createUserPrompt(org.mockito.ArgumentMatchers.any())).thenReturn("prompt");
        when(tarotAnalysisService.streamAnalysis("prompt"))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Eine KI-Auswertung läuft bereits."));

        mockMvc.perform(post("/api/ai/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.message").value("Eine KI-Auswertung läuft bereits."));
    }
}
