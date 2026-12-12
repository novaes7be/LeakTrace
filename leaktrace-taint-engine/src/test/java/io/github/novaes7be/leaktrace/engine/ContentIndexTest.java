package io.github.novaes7be.leaktrace.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ContentIndexTest {

    private static final TaintInfo CPF = TestData.taintInfo(SensitiveType.CPF, Action.MASK);
    private static final TaintInfo TOKEN = TestData.taintInfo(SensitiveType.TOKEN, Action.MASK);

    @Test
    void matchesTheNaiveSearchOnRandomTexts() {
        Random random = new Random(42);
        int hits = 0;
        for (int round = 0; round < 300; round++) {
            int capacity = 1 + random.nextInt(16);
            ContentIndex index = new ContentIndex(capacity, 1 << 16);
            List<String> added = new ArrayList<>();
            int values = random.nextInt(24);
            for (int i = 0; i < values; i++) {
                String value = randomText(random, 4 + random.nextInt(18)) + "#" + i;
                added.add(value);
                index.add(value, CPF);
            }
            List<String> live = added.subList(Math.max(0, added.size() - capacity), added.size());
            StringBuilder builder = new StringBuilder(randomText(random, random.nextInt(20)));
            for (int piece = random.nextInt(4); piece > 0 && !added.isEmpty(); piece--) {
                String value = added.get(random.nextInt(added.size()));
                builder.append(random.nextBoolean() ? value : value.substring(0, value.length() - 1))
                    .append(randomText(random, random.nextInt(6)));
            }
            String text = builder.toString();
            hits += index.findIn(text).size();

            assertEquals(naive(live, text), index.findIn(text), "rodada " + round + ": " + text);
        }
        assertTrue(hits > 100, "poucos achados: " + hits);
    }

    @Test
    void findsEveryOccurrenceIncludingAtTheEdges() {
        ContentIndex index = new ContentIndex(8, 1024);
        String value = new String("abcd");
        index.add(value, CPF);

        assertEquals(List.of(new TaintedSpan(0, 4, CPF)), index.findIn("abcd"));
        assertEquals(List.of(new TaintedSpan(0, 4, CPF), new TaintedSpan(5, 9, CPF)), index.findIn("abcd-abcd"));
        assertEquals(List.of(), index.findIn("abc"));
        assertEquals(List.of(), index.findIn(null));
    }

    @Test
    void comparesNonStringValues() {
        ContentIndex index = new ContentIndex(8, 1024);
        StringBuilder value = new StringBuilder("tok-0001");
        index.add(value, TOKEN);

        assertEquals(List.of(new TaintedSpan(2, 10, TOKEN)), index.findIn("x=tok-0001"));
        assertEquals(List.of(), index.findIn("x=tok-0002"));
    }

    @Test
    void evictedValuesLeaveTheSearchAndUpdatesFollowTheValue() {
        ContentIndex index = new ContentIndex(2, 1024);
        String first = new String("aaaa1");
        String second = new String("aaaa2");
        String third = new String("aaaa3");
        index.add(first, CPF);
        index.add(second, CPF);
        index.add(third, CPF);

        assertEquals(List.of(), index.findIn("aaaa1"));
        index.update(third, TOKEN);
        index.update(first, TOKEN);
        assertEquals(List.of(new TaintedSpan(0, 5, TOKEN)), index.findIn("aaaa3"));
        assertEquals(List.of(new TaintedSpan(0, 5, CPF)), index.findIn("aaaa2"));
    }

    @Test
    void ignoresShortValuesAndTextBeyondTheLimit() {
        ContentIndex index = new ContentIndex(4, 8);
        index.add("abc", CPF);
        assertTrue(index.isEmpty());
        index.update("abc", TOKEN);
        index.add(new String("wxyz"), TOKEN);

        assertEquals(List.of(new TaintedSpan(4, 8, TOKEN)), index.findIn("....wxyz"));
        assertEquals(List.of(), index.findIn(".....wxyz"));
        assertThrows(IllegalArgumentException.class, () -> new ContentIndex(0, 1));
    }

    private static List<TaintedSpan> naive(List<String> live, String text) {
        List<TaintedSpan> all = new ArrayList<>();
        for (String value : live) {
            for (int at = text.indexOf(value); at >= 0; at = text.indexOf(value, at + 1)) {
                all.add(new TaintedSpan(at, at + value.length(), CPF));
            }
        }
        return ContentIndex.withoutOverlaps(all);
    }

    private static String randomText(Random random, int length) {
        char[] chars = new char[length];
        for (int i = 0; i < length; i++) {
            chars[i] = (char) ('a' + random.nextInt(2));
        }
        return new String(chars);
    }

    @Test
    void sameContentAndTaintShareOneEntry() {
        ContentIndex index = new ContentIndex(2, 1024);
        List<String> kept = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            String repeated = new String("111.444.777-35");
            kept.add(repeated);
            index.add(repeated, CPF);
        }
        String other = new String("sk_live_0000000000000001");
        index.add(other, TOKEN);

        assertEquals(List.of(new TaintedSpan(0, 14, CPF)), index.findIn("111.444.777-35"));
        assertEquals(List.of(new TaintedSpan(2, 26, TOKEN)), index.findIn("x=sk_live_0000000000000001"));
        assertEquals(List.of(), index.findIn("x=sk_live_0000000000000002"));
    }

    @Test
    void sharedLongPrefixesStillMatchTheRightValue() {
        ContentIndex index = new ContentIndex(64, 1024);
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            String token = "sk_live_" + String.format("%016d", i);
            tokens.add(token);
            index.add(token, i == 7 ? CPF : TOKEN);
        }

        assertEquals(List.of(new TaintedSpan(1, 25, CPF)), index.findIn(" " + tokens.get(7) + " "));
    }
}
