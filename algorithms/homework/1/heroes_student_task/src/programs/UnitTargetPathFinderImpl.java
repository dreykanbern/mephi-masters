package programs;

import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.Edge;
import com.battle.heroes.army.programs.UnitTargetPathFinder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

public class UnitTargetPathFinderImpl implements UnitTargetPathFinder {
    private static final int WIDTH = 27;
    private static final int HEIGHT = 21;
    private static final int CELLS = WIDTH * HEIGHT;

    private record Step(int cell, int distance, int estimate) {
        int priority() {
            return distance + estimate;
        }
    }

    private static final Comparator<Step> ORDER = Comparator.comparingInt(Step::priority)
            .thenComparingInt(Step::estimate)
            .thenComparingInt(Step::cell);

    @Override
    public List<Edge> getTargetPath(Unit attackUnit, Unit targetUnit, List<Unit> existingUnitList) {
        if (!onBoard(attackUnit) || !onBoard(targetUnit)) {
            return List.of();
        }

        int start = cell(attackUnit);
        int goal = cell(targetUnit);
        // В закрытые клетки входят препятствия и уже обработанные вершины.
        boolean[] closed = new boolean[CELLS];
        if (existingUnitList != null) {
            for (Unit unit : existingUnitList) {
                if (onBoard(unit) && unit.isAlive()) {
                    closed[cell(unit)] = true;
                }
            }
        }
        closed[start] = false;
        closed[goal] = false;

        int[] distance = new int[CELLS];
        int[] parent = new int[CELLS];
        Arrays.fill(distance, Integer.MAX_VALUE);
        distance[start] = 0;
        parent[start] = -1;
        var open = new PriorityQueue<>(ORDER);
        open.add(new Step(start, 0, estimate(start, goal)));

        while (!open.isEmpty()) {
            Step step = open.remove();
            int current = step.cell();
            if (closed[current] || step.distance() != distance[current]) {
                continue;
            }
            if (current == goal) {
                return restore(parent, goal);
            }
            closed[current] = true;
            int x = current / HEIGHT;
            int y = current % HEIGHT;
            int candidate = step.distance() + 1;
            for (int nx = Math.max(0, x - 1); nx <= Math.min(WIDTH - 1, x + 1); nx++) {
                for (int ny = Math.max(0, y - 1); ny <= Math.min(HEIGHT - 1, y + 1); ny++) {
                    int neighbor = nx * HEIGHT + ny;
                    if (!closed[neighbor] && candidate < distance[neighbor]) {
                        distance[neighbor] = candidate;
                        parent[neighbor] = current;
                        open.add(new Step(neighbor, candidate, estimate(neighbor, goal)));
                    }
                }
            }
        }
        return List.of();
    }

    private static int estimate(int from, int goal) {
        int dx = Math.abs(from / HEIGHT - goal / HEIGHT);
        int dy = Math.abs(from % HEIGHT - goal % HEIGHT);
        return Math.max(dx, dy);
    }

    private static List<Edge> restore(int[] parent, int goal) {
        List<Edge> path = new ArrayList<>();
        for (int pos = goal; pos != -1; pos = parent[pos]) {
            path.add(new Edge(pos / HEIGHT, pos % HEIGHT));
        }
        Collections.reverse(path);
        return path;
    }

    private static int cell(Unit unit) {
        return unit.getxCoordinate() * HEIGHT + unit.getyCoordinate();
    }

    private static boolean onBoard(Unit unit) {
        return unit != null
                && unit.getxCoordinate() >= 0 && unit.getxCoordinate() < WIDTH
                && unit.getyCoordinate() >= 0 && unit.getyCoordinate() < HEIGHT;
    }
}
