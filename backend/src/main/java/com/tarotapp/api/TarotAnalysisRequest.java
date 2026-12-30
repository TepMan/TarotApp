package com.tarotapp.api;

import java.util.Map;

public record TarotAnalysisRequest(
        String spreadId,
        String question,
        Map<String, TarotAnalysisCardSelection> selections
) {
}
