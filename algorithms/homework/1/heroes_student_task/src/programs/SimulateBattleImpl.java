package programs;

import com.battle.heroes.army.Army;
import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.PrintBattleLog;
import com.battle.heroes.army.programs.SimulateBattle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

public class SimulateBattleImpl implements SimulateBattle {
    private static final Comparator<Unit> BY_ATTACK = Comparator.comparingInt(Unit::getBaseAttack).reversed();

    // Игра устанавливает это поле по имени при открытии экрана боя.
    private PrintBattleLog printBattleLog;

    @Override
    public void simulate(Army playerArmy, Army computerArmy) throws InterruptedException {
        List<Unit> players = fighters(playerArmy);
        List<Unit> computers = fighters(computerArmy);

        while (!players.isEmpty() && !computers.isEmpty()) {
            long before = health(players) + health(computers);
            Iterator<Unit> playerTurns = turns(players);
            Iterator<Unit> computerTurns = turns(computers);
            while (playerTurns.hasNext() || computerTurns.hasNext()) {
                attackNext(playerTurns);
                attackNext(computerTurns);
            }

            // Убираем погибших только из очередей. Игра продолжает рисовать обе армии.
            players.removeIf(unit -> !unit.isAlive());
            computers.removeIf(unit -> !unit.isAlive());
            if (health(players) + health(computers) == before) {
                return;
            }
        }
    }

    private static List<Unit> fighters(Army army) {
        List<Unit> units = new ArrayList<>();
        if (army != null && army.getUnits() != null) {
            for (Unit unit : army.getUnits()) {
                if (unit != null && unit.isAlive() && unit.getProgram() != null) {
                    units.add(unit);
                }
            }
        }
        return units;
    }

    private static Iterator<Unit> turns(List<Unit> units) {
        // При неизменной атаке удаление погибших сохраняет порядок прошлого раунда.
        for (int i = 1; i < units.size(); i++) {
            if (BY_ATTACK.compare(units.get(i - 1), units.get(i)) > 0) {
                units.sort(BY_ATTACK);
                break;
            }
        }
        return units.iterator();
    }

    private void attackNext(Iterator<Unit> turns) throws InterruptedException {
        while (turns.hasNext()) {
            Unit attacker = turns.next();
            if (!attacker.isAlive()) {
                continue;
            }
            Unit target = attacker.getProgram().attack();
            if (printBattleLog != null) {
                printBattleLog.printBattleLog(attacker, target);
            }
            return;
        }
    }

    private static long health(List<Unit> units) {
        long total = 0;
        for (Unit unit : units) {
            total += unit.getHealth();
        }
        return total;
    }
}
