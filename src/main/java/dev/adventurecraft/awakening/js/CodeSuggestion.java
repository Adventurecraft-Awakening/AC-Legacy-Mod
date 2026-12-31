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
    private final int matchStart;
    private final int matchEnd;

    private CodeSuggestion(StringRange range, ScopeInspector.Member member, int matchStart, int matchEnd) {
        super(range, member.name());
        this.member = member;
        this.matchStart = matchStart;
        this.matchEnd = matchEnd;
    }

    public ScopeInspector.Member member() {
        return this.member;
    }

    /** Where the part of the name starts that was typed. */
    public int matchStart() {
        return this.matchStart;
    }

    public int matchEnd() {
        return this.matchEnd;
    }

    private record Match(ScopeInspector.Member member, int start, int quality, double similarity) {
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
            int start = findMatch(name, prefix);
            if (start >= 0) {
                int quality = name.startsWith(prefix) ? 2 : start == 0 ? 1 : 0;
                double score = prefix.isEmpty() ? 0 : similarity.matchScore(name.toLowerCase(Locale.ROOT), lowerPrefix);
                matches.add(new Match(member, start, quality, score));
            }
        }

        if (matches.size() == 1 && matches.getFirst().member.name().equals(prefix)) {
            return List.of();
        }
        return matches.stream()
            .sorted(BEST_FIRST)
            .map(match -> new CodeSuggestion(site.range(), match.member, match.start, match.start + prefix.length()))
            .toList();
    }

    /**
     * Finds what was typed at the start of a word in the name, such as "health" in "getHealth".
     *
     * @return -1 if it isn't there
     */
    private static int findMatch(String name, String prefix) {
        for (int i = 0; i <= name.length() - prefix.length(); i++) {
            if (isWordStart(name, i) && name.regionMatches(true, i, prefix, 0, prefix.length())) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isWordStart(String name, int index) {
        if (index == 0 || !Character.isLetter(name.charAt(index - 1))) {
            return true;
        }
        // The last of several uppercase letters starts the next word, such as the S in "UISprite".
        boolean isInUppercase = Character.isUpperCase(name.charAt(index - 1)) &&
            (index + 1 == name.length() || !Character.isLowerCase(name.charAt(index + 1)));
        return Character.isUpperCase(name.charAt(index)) && !isInUppercase;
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
