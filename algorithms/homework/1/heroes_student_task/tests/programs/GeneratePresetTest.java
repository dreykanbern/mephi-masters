package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static programs.TestUnits.*;

class GeneratePresetTest {
    private final GeneratePresetImpl generator = new GeneratePresetImpl();

    @Test
    void usesWholeBudgetAndRespectsBothLimits() {
        Army army = generator.generate(gameTypes(), 1500);
        assertEquals(1500, army.getPoints());
        assertEquals(42, army.getUnits().size());
        assertEquals(Map.of("Knight", 11L, "Swordsman", 11L, "Pikeman", 11L, "Archer", 9L),
                army.getUnits().stream().collect(Collectors.groupingBy(Unit::getUnitType, Collectors.counting())));
        checkUnits(army);
    }

    @Test
    void noLegalGameRosterBeatsThePresetOnDamageThenHealth() {
        var units = generator.generate(gameTypes(), 1500).getUnits();
        int damage = units.stream().mapToInt(Unit::getBaseAttack).sum();
        int health = units.stream().mapToInt(Unit::getHealth).sum();
        assertEquals(150, damage);
        assertEquals(805, health);
        for (int a = 0; a <= 11; a++) {
            for (int p = 0; p <= 11; p++) {
                for (int s = 0; s <= 11; s++) {
                    for (int k = 0; k <= 11; k++) {
                        if (20 * a + 30 * p + 40 * s + 50 * k > 1500) {
                            continue;
                        }
                        int otherDamage = 2 * a + 3 * p + 4 * s + 5 * k;
                        int otherHealth = 10 * a + 15 * p + 20 * s + 30 * k;
                        assertTrue(otherDamage < damage || otherDamage == damage && otherHealth <= health);
                    }
                }
            }
        }
    }

    @Test
    void fillsColumnsFromFrontToBack() {
        var units = generator.generate(gameTypes(), 2000).getUnits();
        assertEquals(44, units.size());
        for (int i = 0; i < units.size(); i++) {
            assertEquals(2 - i / 21, units.get(i).getxCoordinate());
            assertEquals(i % 21, units.get(i).getyCoordinate());
        }
    }

    @Test
    void preservesInputOrderWhenBothRatiosAreEqual() {
        var archer = type("Archer", 10, 2, 20);
        var swordsman = type("Swordsman", 20, 4, 40);
        var army = generator.generate(List.of(archer, swordsman), 40);
        assertEquals(List.of("Archer 1", "Archer 2"),
                army.getUnits().stream().map(Unit::getName).toList());
    }

    @Test
    void ranksDamageBeforeHealthAndUsesTheRemainder() {
        var types = List.of(type("Tank", 100, 2, 6), type("Low", 5, 3, 6),
                type("High", 12, 4, 8), type("Cheap", 3, 1, 3));
        Army army = generator.generate(types, 11);
        assertEquals(List.of("High", "Cheap"), army.getUnits().stream().map(Unit::getUnitType).toList());
        assertEquals(11, army.getPoints());
    }

    @Test
    void comparesFractionsWithoutOverflowOrRounding() {
        var a = type("A", 1, 1_000_000_001, 1_000_000_000);
        var b = type("B", 2, 1_000_000_002, 1_000_000_001);
        assertEquals("A", generator.generate(List.of(b, a), 1_100_000_000).getUnits().get(0).getUnitType());
    }

    @Test
    void duplicatePrototypeCannotBypassTypeLimitOrShareBonuses() {
        Unit knight = type("Knight", 30, 5, 50);
        knight.getAttackBonuses().put("Archer", 1.5);
        knight.getDefenceBonuses().put("Pikeman", 0.8);
        Army army = generator.generate(List.of(knight, knight), 1500);
        assertEquals(11, army.getUnits().size());
        Unit first = army.getUnits().get(0);
        assertNotSame(knight, first);
        assertEquals(knight.getAttackType(), first.getAttackType());
        assertEquals(knight.getAttackBonuses(), first.getAttackBonuses());
        assertEquals(knight.getDefenceBonuses(), first.getDefenceBonuses());
        first.getAttackBonuses().clear();
        first.getDefenceBonuses().clear();
        assertEquals(1, knight.getDefenceBonuses().size());
        assertEquals(1, army.getUnits().get(1).getAttackBonuses().size());
        assertEquals("Knight", knight.getName());
        assertEquals(0, knight.getxCoordinate());
        checkUnits(army);
    }

    @Test
    void respectsSmallBudgetsAndIgnoresInvalidCosts() {
        assertTrue(generator.generate(List.of(), 1500).getUnits().isEmpty());
        assertTrue(generator.generate(gameTypes(), 0).getUnits().isEmpty());
        assertTrue(generator.generate(gameTypes(), 19).getUnits().isEmpty());
        assertEquals(20, generator.generate(gameTypes(), 29).getPoints());
        var invalid = List.of(type("Free", 3, 8, 0), type("Negative", 6, 10, -1));
        assertTrue(generator.generate(invalid, 1).getUnits().isEmpty());
    }

    @Test
    void doesNotExceedTheDeploymentAreaWithExtraTypes() {
        List<Unit> types = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            types.add(type("Type" + i, 7, 1, 1));
        }
        Army army = generator.generate(types, 1000);
        assertEquals(63, army.getUnits().size());
        checkUnits(army);
    }

    private void checkUnits(Army army) {
        Set<String> names = new HashSet<>();
        Set<Integer> positions = new HashSet<>();
        int points = 0;
        for (Unit unit : army.getUnits()) {
            assertTrue(unit.isAlive());
            assertTrue(names.add(unit.getName()));
            assertTrue(unit.getName().matches(unit.getUnitType() + " [0-9]+"));
            assertTrue(unit.getxCoordinate() >= 0 && unit.getxCoordinate() < 3);
            assertTrue(unit.getyCoordinate() >= 0 && unit.getyCoordinate() < 21);
            assertTrue(positions.add(unit.getxCoordinate() * 21 + unit.getyCoordinate()));
            points += unit.getCost();
        }
        assertEquals(army.getPoints(), points);
    }
}
