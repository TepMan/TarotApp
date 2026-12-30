package com.tarotapp.service;

import com.tarotapp.api.TarotAnalysisCardSelection;
import com.tarotapp.api.TarotAnalysisRequest;
import com.tarotapp.model.Card;
import com.tarotapp.model.Spread;
import com.tarotapp.model.SpreadPosition;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TarotAnalysisServiceTest {

    private final CardService cardService = mock(CardService.class);
    private final SpreadService spreadService = mock(SpreadService.class);
    private final TarotAnalysisService tarotAnalysisService =
            new TarotAnalysisService(cardService, spreadService, true, "collider", "", 300);

    @Test
    void buildsPromptFromCardAndSpreadMetadataWithoutImagePaths() {
        Spread spread = new Spread(
                "single-card",
                "Tageskarte",
                "Eine Karte als Impuls",
                List.of(),
                List.of(new SpreadPosition(1, "today", "Heute", "Was ist wichtig?", 0, 0))
        );
        Card card = createCard();
        when(spreadService.getSpreadById("single-card")).thenReturn(Optional.of(spread));
        when(cardService.getCardByName("Der Narr")).thenReturn(Optional.of(card));

        String prompt = tarotAnalysisService.createUserPrompt(new TarotAnalysisRequest(
                "single-card",
                "Worauf sollte ich heute achten?",
                Map.of("today", new TarotAnalysisCardSelection("Der Narr", "reversed"))
        ));

        assertTrue(prompt.contains("Fragestellung: Worauf sollte ich heute achten?"));
        assertTrue(prompt.contains("Position 1 (Heute): Was ist wichtig?"));
        assertTrue(prompt.contains("Der Narr (Große Arkana, 0), umgekehrt."));
        assertTrue(prompt.contains("Psychologische Bedeutung: Impulsivität"));
        assertFalse(prompt.contains("00_Fool.jpg"));
    }

    @Test
    void rejectsAnalysisWhenNotEverySpreadPositionHasASelection() {
        Spread spread = new Spread(
                "single-card",
                "Tageskarte",
                "Eine Karte als Impuls",
                List.of(),
                List.of(new SpreadPosition(1, "today", "Heute", "Was ist wichtig?", 0, 0))
        );
        when(spreadService.getSpreadById("single-card")).thenReturn(Optional.of(spread));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> tarotAnalysisService.createUserPrompt(
                        new TarotAnalysisRequest("single-card", "Eine Frage", Map.of())
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    @Test
    void requiresExplicitOptInBeforeStartingLocalTools() {
        TarotAnalysisService disabledService = new TarotAnalysisService(
                cardService,
                spreadService,
                false,
                "collider",
                "",
                300
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> disabledService.createUserPrompt(
                        new TarotAnalysisRequest("single-card", "Eine Frage", Map.of())
                )
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    private Card createCard() {
        Card card = new Card();
        card.setName("Der Narr");
        card.setSuit("Große Arkana");
        card.setNumber("0");
        card.setKernbotschaft("Neubeginn");
        card.setPsychologischAufrecht("Offenheit");
        card.setPsychologischUmgekehrt("Impulsivität");
        card.setImagePath("/images/00_Fool.jpg");
        return card;
    }
}
