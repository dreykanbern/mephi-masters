package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.PrintBattleLog;
import com.battle.heroes.army.programs.Program;
import com.battle.heroes.army.programs.computer.ComputerPikemanProgram;
import com.battle.heroes.army.programs.user.UserKnightProgram;
import com.battle.heroes.util.GameSpeedUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static programs.TestUnits.type;

@Timeout(3)
class SimulateBattleTest {
    private final SimulateBattleImpl battle = new SimulateBattleImpl();
    private final List<String> events = new ArrayList<>();

    @BeforeEach
    void connectLoggerLikeTheGame() throws ReflectiveOperationException {
        var field = SimulateBattleImpl.class.getDeclaredField("printBattleLog");
        field.setAccessible(true);
        PrintBattleLog logger = (unit, target) -> events.add(
                unit.getName() + "/" + (target == null ? "pass" : target.getName()));
        field.set(battle, logger);
    }

    @Test
    void alternatesArmiesAndLetsTheLongerQueueFinish() throws InterruptedException {
        Unit slow = fighter("slow", 1);
        Unit fast = fighter("fast", 5);
        Unit third = fighter("third", 3);
        Unit enemy = fighter("enemy", 10);
        script(fast, () -> null);
        script(third, () -> null);
        script(slow, () -> kill(enemy));
        script(enemy, () -> null);
        Army players = army(slow, fast, third);
        battle.simulate(players, army(enemy));
        assertEquals(List.of("fast/pass", "enemy/pass", "third/pass", "slow/enemy"), events);
        assertEquals(List.of(slow, fast, third), players.getUnits());
    }

    @Test
    void skipsDeadUnitsWithoutConsumingTheOtherArmysTurn() throws InterruptedException {
        Unit first = fighter("p1", 7);
        Unit second = fighter("p2", 5);
        Unit third = fighter("p3", 1);
        Unit strongest = fighter("c1", 6);
        Unit other = fighter("c2", 4);
        script(first, () -> kill(strongest));
        script(other, () -> kill(second));
        script(third, () -> kill(other));
        script(strongest, () -> fail("Погибший юнит не может ходить"));
        script(second, () -> fail("Погибший юнит не может ходить"));
        battle.simulate(army(third, first, second), army(other, strongest));
        assertEquals(List.of("p1/c1", "c2/p2", "p3/c2"), events);
    }

    @Test
    void finishesRemainingTurnsAndLogsMissingTargets() throws InterruptedException {
        Unit first = fighter("p1", 3);
        Unit extra = fighter("p2", 2);
        Unit enemy = fighter("c", 2);
        script(first, () -> kill(enemy));
        script(extra, () -> null);
        script(enemy, () -> fail("Погибший юнит не может ходить"));
        battle.simulate(army(first, extra), army(enemy));
        assertEquals(List.of("p1/c", "p2/pass"), events);
    }

    @Test
    void recalculatesAttackOrderAtTheStartOfEachRound() throws InterruptedException {
        Unit a = fighter("a", 5);
        Unit b = fighter("b", 1);
        Unit enemy = fighter("enemy", 4);
        script(a, () -> {
            if (!enemy.isAlive()) {
                return null;
            }
            enemy.setHealth(9);
            return enemy;
        });
        script(enemy, () -> {
            b.setBaseAttack(7);
            return null;
        });
        script(b, () -> events.size() == 3 ? kill(enemy) : null);
        battle.simulate(army(b, a), army(enemy));
        assertEquals(List.of("a/enemy", "enemy/pass", "b/pass", "b/enemy", "a/pass"), events);
    }

    @Test
    void terminatesIfNeitherSideCanAttack() throws InterruptedException {
        Unit a = fighter("a", 2);
        Unit b = fighter("b", 2);
        script(a, () -> null);
        script(b, () -> null);
        battle.simulate(army(a), army(b));
        assertEquals(List.of("a/pass", "b/pass"), events);
    }

    @Test
    void emptyOrDeadArmyCannotStartBattle() throws InterruptedException {
        Unit alive = fighter("alive", 1);
        Unit dead = kill(fighter("dead", 4));
        script(alive, () -> fail("Нет цели"));
        script(dead, () -> fail("Юнит погиб"));
        battle.simulate(army(), army(alive));
        battle.simulate(army(alive), army(dead));
        assertTrue(events.isEmpty());
    }

    @Test
    void propagatesInterruptedAttack() {
        Unit a = fighter("a", 2);
        Unit b = fighter("b", 2);
        a.setProgram(new Program(a, army(a), army(b), new GameSpeedUtil(0)) {
            @Override
            public Unit attack() throws InterruptedException {
                throw new InterruptedException();
            }
        });
        script(b, () -> null);
        assertThrows(InterruptedException.class, () -> battle.simulate(army(a), army(b)));
        assertTrue(events.isEmpty());
    }

    @Test
    void runsRealMeleeProgramsAndReturnsUnitsToTheirPositions() throws InterruptedException {
        Unit knight = type("Knight", 30, 5, 50);
        knight.setxCoordinate(24);
        Unit pikeman = type("Pikeman", 15, 3, 30);
        pikeman.setxCoordinate(2);
        Army player = army(knight);
        Army computer = army(pikeman);
        var speed = new GameSpeedUtil(0);
        var targets = new SuitableForAttackUnitsFinderImpl();
        var paths = new UnitTargetPathFinderImpl();
        knight.setProgram(new UserKnightProgram(knight, player, computer, speed, targets, paths));
        pikeman.setProgram(new ComputerPikemanProgram(pikeman, computer, player, speed, targets, paths));
        battle.simulate(player, computer);
        assertEquals(24, knight.getHealth());
        assertFalse(pikeman.isAlive());
        assertEquals(24, knight.getxCoordinate());
        assertEquals(2, pikeman.getxCoordinate());
        assertEquals(List.of("Knight/Pikeman", "Pikeman/Knight", "Knight/Pikeman",
                "Pikeman/Knight", "Knight/Pikeman"), events);
    }

    private static Army army(Unit... units) {
        return new Army(List.of(units));
    }

    private static Unit fighter(String name, int attack) {
        return type(name, 10, attack, 10);
    }

    private static Unit kill(Unit unit) {
        unit.setHealth(0);
        unit.setAlive(false);
        return unit;
    }

    private static void script(Unit unit, Supplier<Unit> move) {
        unit.setProgram(new Program(unit, army(), army(), new GameSpeedUtil(0)) {
            @Override
            public Unit attack() {
                return move.get();
            }
        });
    }
}
