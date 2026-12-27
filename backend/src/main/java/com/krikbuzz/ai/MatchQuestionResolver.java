package com.krikbuzz.ai;

import java.util.*;
import java.util.regex.*;
import com.krikbuzz.match.BallEntity;

/** Matches supported question shapes. Unrecognized text never becomes a score query. */
final class MatchQuestionResolver {
    private static final Pattern OVER = Pattern.compile(
            "(?:how many runs (?:in|from|off) (?:the )?over|(?:runs|score) (?:in|for) (?:the )?over) (?:number )?(\\d{1,2})");
    private static final String CURRENT = "(?:(?:the|current|currently|opening) )*";
    private static boolean targetQuestion(String q) {
        return q.matches("(?:what(?: is|'s)|whats) (?:the |current |chase )*(?:target|target score|chasing target)")
                || q.matches("(?:the )?(?:target|target score)");
    }
    private static boolean overQuestion(String q) {
        return q.matches("(?:what(?: is|'s)|whats) (?:the )?(?:current |live )?over(?: number)?")
                || q.matches("(?:which|what) over (?:is|are) (?:it|we|they)(?: in)?")
                || q.matches("which over is (?:being played|going on)")
                || q.matches("(?:the )?current over");
    }
    private MatchQuestionResolver() { }

    static boolean mayAskForPlayerStats(String question) {
        return question.toLowerCase(Locale.ROOT).matches(
                ".*\\b(runs|wickets|batting stats|bowling stats|strike rate|economy)\\b.*");
    }
    static AskService.Choice resolve(String question, List<BallEntity> balls) {
        String q = question.toLowerCase(Locale.ROOT).trim().replace('’', '\'')
                .replaceAll("\\s+", " ").replaceAll("[?!]+$", "").trim();
        q = q.replaceFirst("^(?:please |can you (?:tell me|show me) |tell me |show me )", "")
                .replaceFirst(" (?:in|for|of) (?:this|the current|the) (?:match|innings)$", "")
                .replaceFirst(" (?:right now|now|at the moment|currently|at present)$", "")
                .replaceFirst(" please$", "").replace("wicket keeper", "wicketkeeper")
                .replace("wicket-keeper", "wicketkeeper").trim();
        String[] parts=q.split(" and ",-1);
        if(parts.length==2 && ((targetQuestion(parts[0]) && overQuestion(parts[1]))
                || (overQuestion(parts[0]) && targetQuestion(parts[1])))) return choice("MATCH_PROGRESS");
        if(targetQuestion(q))return choice("TARGET");
        if(overQuestion(q) || q.matches("how many overs (?:have been bowled|have been played|are completed|have passed)"))
            return choice("CURRENT_OVER");
        if(q.matches("how many runs (?:are (?:needed|required) (?:to win|to get)|to win|are left(?: to win)?)"))
            return choice("RUNS_NEEDED");
        if (q.matches("(?:which|what) teams? (?:is|are) (?:currently )?batting (?:and|&) (?:which |what )?teams? (?:is|are) (?:currently )?bowling")
                || q.matches("(?:who|which team) (?:is|are) (?:currently )?batting (?:and|&) (?:who|which team) (?:is|are) (?:currently )?bowling")
                || q.matches("(?:batting and bowling teams|teams batting and bowling)")) return choice("TEAMS_IN_PLAY");
        if (q.matches("(?:which|what) team (?:is|are) (?:currently )?(?:batting|at the crease)")
                || q.matches("(?:who|who's) (?:is )?(?:currently )?batting for (?:the )?team")) return choice("BATTING_TEAM");
        if (q.matches("(?:which|what) team (?:is|are) (?:currently )?bowling")
                || q.matches("(?:who|who's) (?:is )?(?:currently )?bowling for (?:the )?team")) return choice("BOWLING_TEAM");
        // Roles are match metadata, never inferred from who faced or bowled a ball.
        Matcher role = Pattern.compile(
                "(?:who(?: is|'s) (?:the )?(?:(.+?) )?(captain|skipper|wicket[ -]?keeper|keeper|wicket[ -]?keeper batsman)"
                + "|who (?:keeps|is keeping) wicket)(?: (?:of|for) (.+))?").matcher(q);
        if (role.matches()) {
            String before = role.group(1), after = role.group(3);
            if (before != null && after != null) return null;
            String team = before != null ? before : after;
            String intent = role.group(2) == null || role.group(2).contains("keeper") || role.group(2).contains("keep")
                    ? "WICKETKEEPER" : "CAPTAIN";
            return new AskService.Choice(intent, team == null ? Map.of() : Map.of("team", team));
        }
        if (q.matches("(?:what(?: is|'s)|what's|which) (?:the )?(?:stadium|ground|venue)(?: name)?(?: called)?(?: hosting (?:this|the) match)?")
                || q.matches("(?:which|what) (?:stadium|ground|venue) is (?:this|the) match (?:at|in|being played at)")) return choice("VENUE");
        if (q.matches("where (?:is|are) (?:the )?(?:stadium|ground|venue)(?: located| situated)?")
                || q.matches("(?:what|which) city (?:is|hosts) (?:the )?(?:stadium|ground|venue)(?: in)?")) return choice("VENUE_CITY");
        if (q.matches("(?:what(?: is|'s)|what's) (?:the )?(?:type of (?:the )?(?:stadium|ground|venue)|(?:stadium|ground|venue) type)")
                || q.matches("is (?:the )?(?:stadium|ground|venue) (?:indoor or outdoor|outdoor or indoor|indoor|outdoor|open air|open-air)")) return choice("STADIUM_TYPE");
        if (q.matches("(?:about |describe |what (?:is|are) )?(?:the )?(?:stadium|ground|venue)(?: like| details| information)?"))
            return choice("VENUE_DETAILS");
        if (q.matches("(?:what(?: is|'s) )?(?:the )?(?:stadium|ground|venue) capacity")
                || q.matches("what(?: is|'s) (?:the )?capacity of (?:the )?(?:stadium|ground|venue)")
                || q.matches("how many (?:people|seats|spectators) (?:does|can) (?:the )?(?:stadium|ground|venue) (?:hold|seat)"))
            return choice("VENUE_CAPACITY");
        if (q.matches("(?:what(?: is|'s) )?(?:the )?pitch (?:like|type|conditions|condition)")
                || q.matches("how (?:is|does) (?:the )?pitch(?: play)?"))
            return choice("PITCH");
        if (q.matches("(?:what(?: is|'s) |what's the )?(?:the )?(?:current |live )?(?:score|scorecard)")
                || q.matches("what is (?:the )?(?:current |live )?score")) return choice("SCORE");
        if (q.matches("(?:who (?:is|are|'s) |who's )" + CURRENT
                + "(?:batters?|batsman|batsmen|batting|at the crease)")) return choice("CURRENT_BATTERS");
        if (q.matches("(?:who (?:is|are|'s) |who's )" + CURRENT
                + "(?:bowler|baller|bowling)")) return choice("CURRENT_BOWLER");
        if (q.matches("(?:who (?:is|'s) |who's )" + CURRENT + "(?:on strike|striker)")) return choice("STRIKER");
        if (q.matches("(?:who (?:is|'s) |who's )" + CURRENT + "non[ -]striker")) return choice("NON_STRIKER");
        if (q.matches("(?:who (?:is|has|was) |who's )?(?:the )?(?:top scorer|highest scorer|leading scorer)")
                || q.matches("(?:who|which (?:batsman|batter|batsman has|batter has)) (?:has |have )?(?:scored (?:the )?most runs|contributed (?:the )?most)")
                || q.matches("which (?:batsman|batter|batsmen|batters) (?:has )?(?:scored (?:the )?most runs|contributed (?:the )?most)")
                || q.equals("most runs")) return choice("TOP_SCORER");
        if (q.matches("(?:who (?:is|has) |who's )?(?:the )?(?:top wicket taker|leading wicket taker|most wickets)")
                || q.matches("who (?:has )?taken (?:the )?most wickets")) return choice("TOP_WICKET_TAKER");
        if (q.matches("(?:what(?: is|'s) |what's )?(?:the )?(?:current )?(?:run rate|crr)")) return choice("RUN_RATE");
        if (q.matches("(?:what(?: is|'s) |what's )?(?:the )?(?:current )?(?:required run rate|required rate|rrr)")) return choice("REQUIRED_RATE");
        if (q.matches("(?:what happened in|runs in|score in) (?:the )?last over")) return choice("LAST_OVER");
        if (q.matches("(?:what(?: is|'s) |what's )?(?:the )?(?:current )?partnership")) return choice("PARTNERSHIP");
        if (q.matches("(?:what(?: is|'s) |what's )?(?:the )?fall of wickets")) return choice("FALL_OF_WICKETS");
        if (q.matches("(?:what(?: is|'s) |what's )?(?:the )?(?:boundary count|boundaries|fours and sixes)")) return choice("BOUNDARIES");
        if (q.matches("(?:what(?: is|'s) |what's )?(?:the )?extras|how many extras")) return choice("EXTRAS");
        if (q.matches("how many (?:runs|wickets) (?:are there|have fallen|have been scored|are scored)")) return choice("SCORE");
        if (q.matches("(?:where (?:is|are) (?:the )?match (?:happening|being played|held)|where is the match)")) return choice("VENUE");
        Matcher over = OVER.matcher(q);
        if (over.matches()) return new AskService.Choice("OVER_RUNS", Map.of("over", Integer.parseInt(over.group(1))));

        Set<String> players = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (BallEntity b : balls) for (String name : new String[]{b.striker, b.nonStriker, b.bowler})
            if (name != null && !name.isBlank()) players.add(name);
        for (String player : players) {
            String named = q.replace(player.toLowerCase(Locale.ROOT), "@player");
            if (named.equals(q)) continue;
            if (named.matches("how many runs (?:has|did) @player (?:score|scored|make|made)")
                    || named.matches("(?:what(?: is|'s) |what's )?@player(?:'s)? (?:batting stats|runs|strike rate)")
                    || named.matches("(?:batting stats|runs) (?:for|of) @player"))
                return new AskService.Choice("BATTER_STATS", Map.of("player", player));
            if (named.matches("how many wickets (?:has|did) @player (?:take|taken)")
                    || named.matches("(?:what(?: is|'s) |what's )?@player(?:'s)? (?:bowling stats|economy)")
                    || named.matches("bowling stats (?:for|of) @player"))
                return new AskService.Choice("BOWLER_STATS", Map.of("player", player));
        }
        return null;
    }
    private static AskService.Choice choice(String intent) { return new AskService.Choice(intent, Map.of()); }
}
