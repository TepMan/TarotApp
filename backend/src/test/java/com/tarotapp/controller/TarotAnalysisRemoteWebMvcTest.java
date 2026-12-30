package com.tarotapp.controller;

import com.sun.net.httpserver.HttpServer;
import com.tarotapp.model.Card;
import com.tarotapp.model.Spread;
import com.tarotapp.model.SpreadPosition;
import com.tarotapp.service.CardService;
import com.tarotapp.service.SpreadService;
import com.tarotapp.service.TarotAnalysisService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;

@WebMvcTest(TarotAnalysisController.class)
@Import(TarotAnalysisService.class)
class TarotAnalysisRemoteWebMvcTest {
    private static final HttpServer SERVER = createServer();
    private static final AtomicReference<String> PROMPT = new AtomicReference<>();
    private static volatile CountDownLatch continueStream = new CountDownLatch(1);

    @Autowired private MockMvc mockMvc;
    @MockitoBean private CardService cardService;
    @MockitoBean private SpreadService spreadService;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("tarot.ai.enabled", () -> "true");
        registry.add("tarot.ai.service-url", () -> "http://127.0.0.1:" + SERVER.getAddress().getPort() + "/analyze");
        registry.add("tarot.ai.timeout-seconds", () -> "10");
    }

    @BeforeEach
    void setUp() {
        continueStream = new CountDownLatch(1);
        Spread spread = new Spread("single", "Tageskarte", "Impuls", List.of(),
                List.of(new SpreadPosition(1, "today", "Heute", "Was ist wichtig?", 0, 0)));
        Card card = new Card();
        card.setName("Der Narr");
        card.setSuit("Arkana");
        card.setNumber("0");
        card.setKernbotschaft("Neubeginn");
        card.setPsychologischAufrecht("Offenheit");
        when(spreadService.getSpreadById("single")).thenReturn(Optional.of(spread));
        when(cardService.getCardByName("Der Narr")).thenReturn(Optional.of(card));
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }

    @Test
    void forwardsActivityAndTokensBeforeCompletion() throws Exception {
        var result = mockMvc.perform(post("/api/ai/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"spreadId":"single","question":"Meine Frage",
                                 "selections":{"today":{"cardName":"Der Narr","orientation":"upright"}}}
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!result.getResponse().getContentAsString().contains("Denkt")
                    && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertTrue(result.getResponse().getContentAsString().contains("Denkt"));
            assertTrue(PROMPT.get().contains("Meine Frage"));
        } finally {
            continueStream.countDown();
        }
        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("event:activity")))
                .andExpect(content().string(containsString("event:token")))
                .andExpect(content().string(containsString("Antwort")))
                .andExpect(content().string(containsString("event:complete")));
    }

    @Test
    void forwardsWorkerError() throws Exception {
        var result = mockMvc.perform(post("/api/ai/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"spreadId":"single","question":"Fehler",
                                 "selections":{"today":{"cardName":"Der Narr","orientation":"upright"}}}
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();
        mockMvc.perform(asyncDispatch(result))
                .andExpect(content().string(containsString("event:error")))
                .andExpect(content().string(containsString("Modellfehler")));
    }

    @Test
    void reportsUnexpectedWorkerDisconnect() throws Exception {
        var result = mockMvc.perform(post("/api/ai/readings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"spreadId":"single","question":"Abbruch",
                                 "selections":{"today":{"cardName":"Der Narr","orientation":"upright"}}}
                                """))
                .andExpect(request().asyncStarted())
                .andReturn();
        mockMvc.perform(asyncDispatch(result))
                .andExpect(content().string(containsString("event:error")))
                .andExpect(content().string(containsString("KI-Dienst")));
    }

    private static HttpServer createServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/analyze", exchange -> {
                try (DataInputStream input = new DataInputStream(exchange.getRequestBody())) {
                    input.readNBytes(input.readInt());
                    PROMPT.set(new String(input.readNBytes(input.readInt()), StandardCharsets.UTF_8));
                    exchange.sendResponseHeaders(200, 0);
                    try (DataOutputStream output = new DataOutputStream(exchange.getResponseBody())) {
                        if (PROMPT.get().contains("Fragestellung: Fehler")) {
                            frame(output, 'E', "Modellfehler");
                            return;
                        }
                        if (PROMPT.get().contains("Fragestellung: Abbruch")) {
                            return;
                        }
                        frame(output, 'A', "Denkt");
                        output.flush();
                        if (!continueStream.await(5, TimeUnit.SECONDS)) {
                            return;
                        }
                        frame(output, 'T', "Antwort");
                        frame(output, 'C', "");
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } finally {
                    exchange.close();
                }
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private static void frame(DataOutputStream output, char kind, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        output.writeByte(kind);
        output.writeInt(bytes.length);
        output.write(bytes);
    }
}
