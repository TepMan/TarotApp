package com.tarotapp;

import com.tarotapp.repository.SpreadRepository;
import com.tarotapp.util.JsonDataLoader;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Grundlegender Smoketest: Prüft ob der Spring-Context fehlerfrei startet.
 * Entspricht einem WebApplicationFactory<Program>-Test in ASP.NET Core.
 */
@SpringBootTest
class TarotAppApplicationTests {

    @Autowired
    private JsonDataLoader jsonDataLoader;

    @Autowired
    private SpreadRepository spreadRepository;

    @Test
    void contextLoads() {
        // Wenn Spring Boot startet und alle Beans korrekt verdrahtet sind,
        // gilt dieser Test als bestanden – kein weiterer Code nötig.
    }

    @Test
    void loadsJsonDataWithAnnotatedFieldsAndSpreadPositions() {
        var card = jsonDataLoader.getCards().stream()
                .filter(item -> item.getName().equals("Der Narr"))
                .findFirst().orElseThrow();
        assertThat(card.getPsychologischAufrecht())
                .isEqualTo("Unvoreingenommene Neugier, Risikobereitschaft und die Fähigkeit, ohne Vorurteile zu handeln.");
        assertThat(card.getPsychologischUmgekehrt()).isEqualTo("Impulsivität, Naivität oder fehlende Vorbereitung.");
        assertThat(card.getImagePath()).isEqualTo("/images/00_Fool.jpg");

        var spread = spreadRepository.findById("three-card").orElseThrow();
        assertThat(spread.positions()).hasSize(3);
        assertThat(spread.positions().get(0).key()).isEqualTo("past");
    }
}

