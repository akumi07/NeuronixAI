package com.neuronix.document.processing;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class TextChunkerTest {

    private final TextChunker chunker = new TextChunker();

    private List<String> chunk(String text) {
        return chunker.chunk(List.of(new PageText(1, text))).stream().map(PageText::text).toList();
    }

    @Test
    void chunksNeverCrossPages() {
        List<PageText> chunks = chunker.chunk(List.of(
                new PageText(1, "first page"), new PageText(2, "  \n "), new PageText(3, "third page")));

        assertThat(chunks).containsExactly(new PageText(1, "first page"), new PageText(3, "third page"));
    }

    @Test
    void longTextIsCutBetweenWordsWithOverlapAndNothingIsLost() {
        List<String> words = IntStream.range(0, 1000).mapToObj(i -> "word" + i).toList();

        List<String> chunks = chunk(String.join(" ", words));

        assertThat(chunks).hasSizeGreaterThan(5).allSatisfy(c -> assertThat(c.length()).isBetween(300, TextChunker.SIZE));
        assertThat(chunks.stream().flatMap(c -> List.of(c.split(" ")).stream()).collect(Collectors.toSet()))
                .containsExactlyInAnyOrderElementsOf(words);
        String startOfSecond = chunks.get(1).split(" ")[0];
        assertThat(chunks.get(0)).contains(startOfSecond);
    }

    @Test
    void textWithoutSpacesStillEnds() {
        assertThat(String.join("", chunk("x".repeat(5000)))).hasSizeGreaterThanOrEqualTo(5000);
        assertThat(chunk("😀".repeat(2000))).allSatisfy(c -> {
            assertThat(Character.isLowSurrogate(c.charAt(0))).isFalse();
            assertThat(Character.isHighSurrogate(c.charAt(c.length() - 1))).isFalse();
        });
    }

    @Test
    void charactersTheDatabaseRejectsAreRemoved() {
        assertThat(chunk("a\0b   c")).containsExactly("ab c");
    }
}
