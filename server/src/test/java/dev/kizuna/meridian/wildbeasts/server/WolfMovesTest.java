package dev.kizuna.meridian.wildbeasts.server;

import static org.junit.Assert.assertEquals;

import dev.kizuna.meridian.wildbeasts.server.WolfMoves.Situation;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public final class WolfMovesTest {
    private static final Set<String> ALL = Set.copyOf(WolfMoves.PRIORITY);

    private static List<String> at(double distance, boolean clear, int idle) {
        return WolfMoves.candidates(new Situation(ALL, distance, clear, idle));
    }

    @Test
    public void distancePicksTheMove() {
        assertEquals(List.of(WolfMoves.REND), at(1.2, true, 0));
        assertEquals(List.of(), at(2.1, true, 0));
        assertEquals(List.of(WolfMoves.POUNCE), at(4, true, 0));
        assertEquals(List.of(), at(9, true, 0));
    }

    @Test
    public void wallsStopBitesButNotTheHowl() {
        assertEquals(List.of(), at(1.2, false, 0));
        assertEquals(List.of(), at(4, false, 0));
        assertEquals(List.of(WolfMoves.HOWL), at(9, false, 2));
    }

    @Test
    public void onlyKnownMovesAreOffered() {
        assertEquals(List.of(), WolfMoves.candidates(new Situation(Set.of(WolfMoves.REND, WolfMoves.POUNCE), 9, true, 3)));
    }
}
