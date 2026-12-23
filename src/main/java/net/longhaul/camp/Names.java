package net.longhaul.camp;

import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Makes up names. The same land, kind and seed always give the same one. */
public final class Names {
    private static final Pattern WORD = Pattern.compile("\\{(\\w+)}");
    /** Words may be made of other words or of whole names, but not for ever. */
    private static final int DEPTH = 6;

    private Names() {
    }

    /** A seed for something at a place in a world. */
    public static long seed(long world, int x, int z) {
        long h = world ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return h ^ h >>> 31;
    }

    public static String make(Land land, String kind, long seed) {
        Random random = new Random(seed ^ kind.hashCode() * 0x9E3779B97F4A7C15L);
        String name = fill(land, pick(land.patterns().getOrDefault(kind, List.of(kind)), random), random, DEPTH);
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static String fill(Land land, String pattern, Random random, int depth) {
        Matcher matcher = WORD.matcher(pattern);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            List<String> choices = land.words().getOrDefault(matcher.group(1), land.patterns().get(matcher.group(1)));
            String word = choices == null || depth == 0 ? "" : fill(land, pick(choices, random), random, depth - 1);
            matcher.appendReplacement(out, Matcher.quoteReplacement(word));
        }
        return matcher.appendTail(out).toString();
    }

    private static String pick(List<String> choices, Random random) {
        return choices.get(random.nextInt(choices.size()));
    }
}
