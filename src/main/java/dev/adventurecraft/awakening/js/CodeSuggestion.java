package dev.adventurecraft.awakening.js;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import dev.adventurecraft.awakening.text.JaroWinklerSimilarity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** A name to type in a script. */
public final class CodeSuggestion extends Suggestion {

    private static final Comparator<Match> BEST_FIRST = Comparator
        .comparingInt((Match match) -> -match.quality)
        .thenComparingInt(match -> match.member.distance())
        .thenComparingDouble(match -> -match.similarity)
        .thenComparing(match -> match.member.name(), String.CASE_INSENSITIVE_ORDER)
        .thenComparing(match -> match.member.name());

    private final ScopeInspector.Member member;

    private CodeSuggestion(StringRange range, ScopeInspector.Member member) {
        super(range, member.name());
        this.member = member;
    }

    public ScopeInspector.Member member() {
        return this.member;
    }

    private record Match(ScopeInspector.Member member, int quality, double similarity) {
    }

    /**
     * Picks the members that go with what was typed, the best one first. Any thread may call it.
     *
     * @return none if the only one is already typed
     */
    public static List<CodeSuggestion> match(CodeSite site, List<ScopeInspector.Member> members) {
        String prefix = site.prefix();
        String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        var similarity = new JaroWinklerSimilarity();

        var matches = new ArrayList<Match>();
        for (ScopeInspector.Member member : members) {
            String name = member.name();
            if (name.startsWith("__") && !prefix.startsWith("_")) {
                continue; // Such as __defineGetter__, which every object has.
            }
            int quality = getQuality(name, prefix, lowerPrefix);
            if (quality >= 0) {
                double score = prefix.isEmpty() ? 0 : similarity.matchScore(name.toLowerCase(Locale.ROOT), lowerPrefix);
                matches.add(new Match(member, quality, score));
            }
        }

        if (matches.size() == 1 && matches.getFirst().member.name().equals(prefix)) {
            return List.of();
        }
        return matches.stream()
            .sorted(BEST_FIRST)
            .map(match -> new CodeSuggestion(site.range(), match.member))
            .toList();
    }

    /** Higher is better, and negative is no match. */
    private static int getQuality(String name, String prefix, String lowerPrefix) {
        if (name.startsWith(prefix)) {
            return 3;
        }
        if (name.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return 2;
        }
        int index = name.toLowerCase(Locale.ROOT).indexOf(lowerPrefix);
        if (index < 0) {
            return -1;
        }
        // Better at the start of a word in the name, such as "health" in "getHealth".
        return Character.isUpperCase(name.charAt(index)) ? 1 : 0;
    }

    public @Override boolean equals(Object obj) {
        return obj instanceof CodeSuggestion other && this.member.equals(other.member) && super.equals(other);
    }

    public @Override int hashCode() {
        return 31 * super.hashCode() + this.member.hashCode();
    }

    public @Override String toString() {
        return "CodeSuggestion{range=%s, member=%s}".formatted(this.getRange(), this.member);
    }
}
