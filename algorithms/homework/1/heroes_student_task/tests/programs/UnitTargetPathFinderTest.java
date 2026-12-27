package programs;

import com.battle.heroes.army.Unit;
import com.battle.heroes.army.programs.Edge;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static programs.TestUnits.at;

class UnitTargetPathFinderTest {
    private final UnitTargetPathFinderImpl finder = new UnitTargetPathFinderImpl();

    @Test
    void includesBothEndpointsAndMatchesTheExample() {
        Unit start = at(1, 2);
        Unit goal = at(0, 0);
        var path = finder.getTargetPath(start, goal, List.of(start, goal));
        assertEquals(3, path.size());
        checkEdge(path.get(0), 1, 2);
        checkEdge(path.get(1), 0, 1);
        checkEdge(path.get(2), 0, 0);
    }

    @Test
    void usesDiagonalEvenWhenBothOrthogonalNeighborsAreOccupied() {
        var path = finder.getTargetPath(at(0, 0), at(1, 1), List.of(at(0, 1), at(1, 0)));
        assertEquals(2, path.size());
    }

    @Test
    void cannotCrossAFullWallButCanPassThroughADeadUnit() {
        List<Unit> wall = new ArrayList<>();
        for (int y = 0; y < 21; y++) {
            wall.add(at(13, y));
        }
        Unit start = at(12, 0);
        Unit goal = at(14, 0);
        assertTrue(finder.getTargetPath(start, goal, wall).isEmpty());
        wall.get(4).setAlive(false);
        var path = finder.getTargetPath(start, goal, wall);
        assertEquals(9, path.size());
        checkEdge(path.get(4), 13, 4);
    }

    @Test
    void handlesCoincidingPointsAndInvalidCoordinates() {
        Unit start = at(26, 20);
        var path = finder.getTargetPath(start, start, List.of(start));
        assertEquals(1, path.size());
        checkEdge(path.get(0), 26, 20);
        assertTrue(finder.getTargetPath(at(-1, 0), start, List.of()).isEmpty());
        assertTrue(finder.getTargetPath(start, at(27, 0), List.of()).isEmpty());
        assertTrue(finder.getTargetPath(start, at(0, 21), List.of()).isEmpty());
    }

    @Test
    void shortestDistanceOnEmptyBoardIsChebyshevDistance() {
        Unit origin = at(26, 20);
        for (int x = 0; x < 27; x++) {
            for (int y = 0; y < 21; y++) {
                var path = finder.getTargetPath(origin, at(x, y), List.of());
                assertEquals(Math.max(26 - x, 20 - y) + 1, path.size());
            }
        }
    }

    @Test
    void matchesDijkstraOnRandomBoards() {
        Random random = new Random(20261227);
        for (int trial = 0; trial < 300; trial++) {
            Unit start = at(random.nextInt(27), random.nextInt(21));
            Unit goal = at(random.nextInt(27), random.nextInt(21));
            List<Unit> units = new ArrayList<>(List.of(start, goal));
            boolean[][] blocked = new boolean[27][21];
            for (int x = 0; x < 27; x++) {
                for (int y = 0; y < 21; y++) {
                    if (random.nextInt(100) < trial % 80 && !isAt(start, x, y) && !isAt(goal, x, y)) {
                        blocked[x][y] = true;
                        units.add(at(x, y));
                    }
                }
            }
            var path = finder.getTargetPath(start, goal, units);
            int distance = dijkstra(start, goal, blocked);
            assertEquals(distance + 1, path.size(), "Поле " + trial);
            if (distance < 0) {
                continue;
            }
            checkEdge(path.get(0), start.getxCoordinate(), start.getyCoordinate());
            checkEdge(path.get(distance), goal.getxCoordinate(), goal.getyCoordinate());
            for (int i = 1; i < path.size(); i++) {
                Edge a = path.get(i - 1);
                Edge b = path.get(i);
                assertFalse(blocked[b.getX()][b.getY()]);
                assertEquals(1, Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getY() - b.getY())));
            }
        }
    }

    private record Visit(int x, int y, int distance) {
    }

    private int dijkstra(Unit start, Unit goal, boolean[][] blocked) {
        int[][] distance = new int[27][21];
        for (int[] column : distance) {
            Arrays.fill(column, Integer.MAX_VALUE);
        }
        var queue = new PriorityQueue<>(Comparator.comparingInt(Visit::distance));
        distance[start.getxCoordinate()][start.getyCoordinate()] = 0;
        queue.add(new Visit(start.getxCoordinate(), start.getyCoordinate(), 0));
        while (!queue.isEmpty()) {
            Visit current = queue.remove();
            if (isAt(goal, current.x(), current.y())) {
                return current.distance();
            }
            int next = current.distance() + 1;
            for (int x = Math.max(0, current.x() - 1); x <= Math.min(26, current.x() + 1); x++) {
                for (int y = Math.max(0, current.y() - 1); y <= Math.min(20, current.y() + 1); y++) {
                    if (!blocked[x][y] && next < distance[x][y]) {
                        distance[x][y] = next;
                        queue.add(new Visit(x, y, next));
                    }
                }
            }
        }
        return -1;
    }

    private static boolean isAt(Unit unit, int x, int y) {
        return unit.getxCoordinate() == x && unit.getyCoordinate() == y;
    }

    private static void checkEdge(Edge edge, int x, int y) {
        assertEquals(x, edge.getX());
        assertEquals(y, edge.getY());
    }
}
