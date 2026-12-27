package programs;

import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.SuitableForAttackUnitsFinder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SuitableForAttackUnitsFinderImpl implements SuitableForAttackUnitsFinder {
    @Override
    public List<Unit> getSuitableUnits(List<List<Unit>> unitsByRow, boolean isLeftArmyTarget) {
        // Игровые программы перемешивают полученный список перед выбором цели.
        List<Unit> targets = new ArrayList<>();
        if (unitsByRow == null) {
            return targets;
        }

        // Столбцы идут в порядке возрастания x. По краям поля нет прикрытия.
        List<Set<Integer>> occupied = new ArrayList<>();
        occupied.add(Set.of());
        for (List<Unit> column : unitsByRow) {
            Set<Integer> rows = new HashSet<>();
            if (column != null) {
                for (Unit unit : column) {
                    if (unit != null && unit.isAlive()) {
                        rows.add(unit.getyCoordinate());
                    }
                }
            }
            occupied.add(rows);
        }
        occupied.add(Set.of());

        int index = 1;
        for (List<Unit> column : unitsByRow) {
            Set<Integer> blockers = occupied.get(isLeftArmyTarget ? index + 1 : index - 1);
            if (column != null) {
                for (Unit unit : column) {
                    if (unit != null && unit.isAlive() && !blockers.contains(unit.getyCoordinate())) {
                        targets.add(unit);
                    }
                }
            }
            index++;
        }
        return targets;
    }
}
