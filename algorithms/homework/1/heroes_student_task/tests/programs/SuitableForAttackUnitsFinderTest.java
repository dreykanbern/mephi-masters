package programs;

import com.battle.heroes.army.Unit;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static programs.TestUnits.at;

class SuitableForAttackUnitsFinderTest {
    private final SuitableForAttackUnitsFinderImpl finder = new SuitableForAttackUnitsFinderImpl();

    @Test
    void leftArmyIsAttackedFromTheRight() {
        Unit back = at(0, 0);
        Unit front = at(2, 0);
        Unit other = at(1, 20);
        var columns = List.of(List.of(back), List.of(at(1, 0), other), List.of(front));
        var targets = finder.getSuitableUnits(columns, true);
        assertEquals(List.of(other, front), targets);
        Collections.swap(targets, 0, 1);
        assertEquals(List.of(front, other), targets);
    }

    @Test
    void rightArmyIsAttackedFromTheLeft() {
        Unit front = at(24, 3);
        Unit side = at(26, 1);
        var columns = List.of(List.of(front), List.of(at(25, 3)), List.of(at(26, 3), side));
        assertEquals(List.of(front, side), finder.getSuitableUnits(columns, false));
    }

    @Test
    void deadNeighborOpensTheGapWithoutBecomingATarget() {
        Unit back = at(0, 8);
        Unit center = at(1, 8);
        Unit front = at(2, 8);
        center.setAlive(false);
        var columns = List.of(List.of(back), List.of(center), List.of(front));
        assertEquals(List.of(back, front), finder.getSuitableUnits(columns, true));
    }

    @Test
    void allowsEmptyColumnsAndSkipsDeadUnits() {
        Unit dead = at(26, 7);
        dead.setAlive(false);
        Unit last = at(26, 9);
        List<List<Unit>> columns = Arrays.asList(List.of(), null, Arrays.asList(dead, null, last));
        assertEquals(List.of(last), finder.getSuitableUnits(columns, false));
        assertTrue(finder.getSuitableUnits(List.of(), true).isEmpty());
    }
}
