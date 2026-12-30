package com.tarotapp.util;

import com.tarotapp.model.Card;
import com.tarotapp.model.ImageAssertion;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class JsonDataLoaderTest {

    @Test
    void mapsEveryCardToItsMatchingImage() {
        var loader = new JsonDataLoader();
        loader.loadData();

        Map<String, Card> cards = loader.getCards().stream()
                .collect(Collectors.toMap(Card::getName, card -> card));
        Map<String, ImageAssertion> images = loader.getImageAssertions().stream()
                .collect(Collectors.toMap(ImageAssertion::getGermanName, image -> image));

        assertThat(cards).hasSize(78);
        assertThat(images.keySet()).containsExactlyInAnyOrderElementsOf(cards.keySet());
        assertThat(images.values()).extracting(ImageAssertion::getImageFile).doesNotHaveDuplicates();

        List<String> majorNames = List.of(
                "Der Narr", "Der Magier", "Die Hohepriesterin", "Die Herrscherin", "Der Herrscher",
                "Der Hierophant", "Die Liebenden", "Der Wagen", "Kraft", "Der Eremit",
                "Das Rad des Schicksals", "Gerechtigkeit", "Der Gehängte", "Tod", "Mäßigkeit",
                "Der Teufel", "Der Turm", "Der Stern", "Der Mond", "Die Sonne", "Das Gericht", "Die Welt");
        List<String> majorFiles = List.of(
                "00_Fool.jpg", "01_Magician.jpg", "02_High_Priestess.jpg", "03_Empress.jpg",
                "04_Emperor.jpg", "05_Hierophant.jpg", "06_Lovers.jpg", "07_Chariot.jpg",
                "08_Strength.jpg", "09_Hermit.jpg", "10_Wheel_of_Fortune.jpg", "11_Justice.jpg",
                "12_Hanged_Man.jpg", "13_Death.jpg", "14_Temperance.jpg", "15_Devil.jpg",
                "16_Tower.jpg", "17_Star.jpg", "18_Moon.jpg", "19_Sun.jpg", "20_Judgement.jpg",
                "21_World.jpg");
        IntStream.range(0, majorNames.size())
                .forEach(i -> assertImage(cards, images, majorNames.get(i), majorFiles.get(i)));

        List<String> ranks = List.of("Ass", "Zwei", "Drei", "Vier", "Fünf", "Sechs", "Sieben",
                "Acht", "Neun", "Zehn", "Bube", "Ritter", "Königin", "König");
        Map<String, String> suits = Map.of(
                "Kelche", "Cups", "Stäbe", "Wands", "Schwerter", "Swords", "Münzen", "Pents");
        suits.forEach((suit, prefix) -> IntStream.range(0, ranks.size()).forEach(i ->
                assertImage(cards, images, ranks.get(i) + " der " + suit,
                        prefix + "%02d.jpg".formatted(i + 1))));
    }

    private static void assertImage(Map<String, Card> cards, Map<String, ImageAssertion> images,
                                    String cardName, String filename) {
        assertThat(images.get(cardName)).as(cardName).isNotNull();
        assertThat(images.get(cardName).getImageFile()).as(cardName).isEqualTo(filename);
        assertThat(images.get(cardName).getImagePath()).as(cardName)
                .isEqualTo("static/card_images/720px/" + filename);
        assertThat(cards.get(cardName).getImageFile()).as(cardName).isEqualTo(filename);
        assertThat(cards.get(cardName).getImagePath()).as(cardName).isEqualTo("/images/" + filename);
    }
}
