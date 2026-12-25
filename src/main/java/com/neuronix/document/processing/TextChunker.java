package com.neuronix.document.processing;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Cuts pages into overlapping pieces that are small enough to search. A piece never crosses a page, so its page
 * number is always exact, and it ends between words where possible.
 */
@Component
class TextChunker {

    static final int SIZE = 1000;
    static final int OVERLAP = 200;

    List<PageText> chunk(List<PageText> pages) {
        List<PageText> chunks = new ArrayList<>();
        for (PageText page : pages) {
            for (String piece : split(clean(page.text()))) {
                chunks.add(new PageText(page.page(), piece));
            }
        }
        return chunks;
    }

    private static List<String> split(String text) {
        List<String> pieces = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + SIZE, text.length());
            if (end < text.length()) {
                end = wordEnd(text, start + SIZE / 2, end);
            }
            String piece = text.substring(start, end).trim();
            if (!piece.isEmpty()) {
                pieces.add(piece);
            }
            if (end == text.length()) {
                break;
            }
            start = wordEnd(text, end - OVERLAP, end - OVERLAP / 2);
        }
        return pieces;
    }

    /** The last whitespace in the range, or its end if there is none. Never splits a surrogate pair. */
    private static int wordEnd(String text, int from, int to) {
        for (int i = to; i > from; i--) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return Character.isLowSurrogate(text.charAt(to)) ? to - 1 : to;
    }

    /** PostgreSQL cannot store the null character, which some PDFs contain. */
    private static String clean(String text) {
        return text.replace("\0", "").replaceAll("[ \\t\\x0B\\f\\r]+", " ").replaceAll("\\n\\s*\\n+", "\n\n").trim();
    }
}
