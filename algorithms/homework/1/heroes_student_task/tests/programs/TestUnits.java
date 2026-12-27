package programs;

import com.battle.heroes.army.Unit;

import java.util.HashMap;
import java.util.List;

final class TestUnits {
    private TestUnits() {
    }

    static Unit at(int x, int y) {
        Unit unit = type("Unit", 10, 2, 20);
        unit.setxCoordinate(x);
        unit.setyCoordinate(y);
        return unit;
    }

    static Unit type(String name, int health, int attack, int cost) {
        String attackType = name.equals("Archer") ? "Ranged combat" : "Close combat";
        return new Unit(name, name, health, attack, cost, attackType,
                new HashMap<>(), new HashMap<>(), 0, 0);
    }

    static List<Unit> gameTypes() {
        return List.of(type("Knight", 30, 5, 50), type("Swordsman", 20, 4, 40),
                type("Pikeman", 15, 3, 30), type("Archer", 10, 2, 20));
    }
}
