package com.ccs.localllm.ui.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class SpeechTextTest {

    @Test
    public void markupIsNotRead() {
        assertEquals("Result\nFirst item\nSecond link here\nNote", SpeechText.plain(
                "## Result\n\n- **First** item\n* Second [link](https://a.b/c) here\n> _Note_"));
        assertEquals("Before\nafter", SpeechText.plain("Before\n```java\nint x = 1;\n```\nafter"));
        assertEquals("Name, Price\nTea, 3",
                SpeechText.plain("| Name | Price |\n|---|---|\n| Tea | 3 |"));
    }

    @Test
    public void ordinaryTextIsLeftAlone() {
        assertEquals("Файл my_file_name", SpeechText.plain("Файл my_file_name"));
        assertEquals("It's 3.5 - 4 km.", SpeechText.plain("It's 3.5 - 4 km."));
    }

    @Test
    public void formulasLoseTheirSyntax() {
        assertEquals("The area is a / b × 2",
                SpeechText.plain("The area is $\\frac{a}{b} \\cdot 2$"));
    }

    @Test
    public void onlyFinishedSentencesAreSpeakable() {
        assertEquals(0, SpeechText.speakableLength("It costs 3.5"));
        assertEquals("One. ".length(), SpeechText.speakableLength("One. Two"));
        assertEquals("Intro:\n".length(), SpeechText.speakableLength("Intro:\n1. First"));
        assertEquals("Look:\n".length(), SpeechText.speakableLength("Look:\n```\ncode. more\n"));
    }

    @Test
    public void longTextIsSplitWithoutLosingWords() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            text.append("word").append(i).append(i % 9 == 0 ? ". " : " ");
        }
        List<String> chunks = SpeechText.chunks(text.toString(), 200);
        for (String chunk : chunks) {
            assertTrue(chunk.length() <= 200);
        }
        assertEquals(text.toString().trim(), String.join(" ", chunks));
    }

    @Test
    public void ukrainianIsNotTakenForRussian() {
        assertEquals("uk", SpeechText.languageOfDistinctLetters("Привіт"));
        assertEquals("ru", SpeechText.languageOfDistinctLetters("Мы дома"));
        assertEquals("", SpeechText.languageOfDistinctLetters("Hola"));
    }
}
