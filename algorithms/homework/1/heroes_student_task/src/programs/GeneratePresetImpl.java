package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.GeneratePreset;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class GeneratePresetImpl implements GeneratePreset {
    private static final int TYPE_LIMIT = 11;
    private static final int HEIGHT = 21;
    private static final int COLUMNS = 3;
    private static final int CAPACITY = HEIGHT * COLUMNS;

    @Override
    public Army generate(List<Unit> unitList, int maxPoints) {
        Army army = new Army();
        if (unitList == null || maxPoints <= 0) {
            return army;
        }

        List<Unit> types = new ArrayList<>();
        for (Unit type : unitList) {
            if (type != null && type.getCost() > 0 && type.getCost() <= maxPoints) {
                types.add(type);
            }
        }
        types.sort(GeneratePresetImpl::compareEfficiency);

        List<Unit> units = army.getUnits();
        Map<String, Integer> counts = new HashMap<>();
        int remaining = maxPoints;
        for (Unit type : types) {
            if (remaining == 0 || units.size() == CAPACITY) {
                break;
            }
            String name = type.getUnitType();
            int taken = counts.getOrDefault(name, 0);
            int amount = Math.min(TYPE_LIMIT - taken, remaining / type.getCost());
            amount = Math.min(amount, CAPACITY - units.size());
            for (int i = 1; i <= amount; i++) {
                units.add(createUnit(type, name + " " + (taken + i), units.size()));
            }
            counts.put(name, taken + amount);
            remaining -= amount * type.getCost();
        }
        army.setPoints(maxPoints - remaining);
        return army;
    }

    private static int compareEfficiency(Unit a, Unit b) {
        // Сравниваем дроби без округления и без переполнения int.
        int attack = Long.compare((long) b.getBaseAttack() * a.getCost(),
                (long) a.getBaseAttack() * b.getCost());
        if (attack != 0) {
            return attack;
        }
        return Long.compare((long) b.getHealth() * a.getCost(),
                (long) a.getHealth() * b.getCost());
    }

    private static Unit createUnit(Unit type, String name, int index) {
        int x = COLUMNS - 1 - index / HEIGHT;
        int y = index % HEIGHT;
        return new Unit(name, type.getUnitType(), type.getHealth(), type.getBaseAttack(),
                type.getCost(), type.getAttackType(), copy(type.getAttackBonuses()),
                copy(type.getDefenceBonuses()), x, y);
    }

    private static Map<String, Double> copy(Map<String, Double> bonuses) {
        return bonuses == null ? new HashMap<>() : new HashMap<>(bonuses);
    }
}
