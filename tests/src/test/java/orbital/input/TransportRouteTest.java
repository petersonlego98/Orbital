package orbital.input;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TransportRouteTest{
    private final TransportRoute.Passable grid = (x, y) -> x >= 0 && y >= 0 && x < 12 && y < 12;

    @Test void diagonalApproachEndsAgainstFace(){
        var end = TransportRoute.find(0, 0, 5, 5, 3, grid);
        assertEquals(4, end.x);
        assertEquals(4, end.y);
        assertEquals(82, end.cost);
        assertTrue(end.previous.x == 3 || end.previous.y == 3);
    }

    @Test void evenFootprintAndAdjacentStart(){
        var end = TransportRoute.find(8, 7, 5, 5, 4, grid);
        assertEquals(7, end.x);
        assertEquals(2, end.direction);
        assertNull(end.previous.previous);
    }

    @Test void blockedFaceRequiresFinalTurn(){
        var end = TransportRoute.find(0, 4, 4, 4, 1,
            (x, y) -> grid.test(x, y) && !(x == 3 && y == 4));
        assertEquals(64, end.cost);
        assertEquals(4, end.previous.x);
        assertTrue(end.direction == 1 || end.direction == 3);
    }

    @Test void sealedDestinationFails(){
        assertNull(TransportRoute.find(0, 0, 6, 6, 1,
            (x, y) -> grid.test(x, y) && Math.abs(x - 6) + Math.abs(y - 6) != 1));
    }

    @Test void freeEndpointAndBlockedStart(){
        assertEquals(0, TransportRoute.find(2, 2, 2, 2, 0, grid).cost);
        assertEquals(30, TransportRoute.find(2, 2, 2, 5, 0, grid).cost);
        assertNull(TransportRoute.find(-1, 0, 2, 5, 0, grid));
        assertNull(TransportRoute.find(0, 0, 12, 5, 0, grid));
    }
}
