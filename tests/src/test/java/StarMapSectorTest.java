import orbital.content.Planets;
import orbital.net.online.SquadSectorRegistry;
import orbital.type.Sector;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/** Star map travel is locked to the squad's own sector. */
class StarMapSectorTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void squadPlayLocksTheMapToItsOwnSector(){
        Sector squad = Planets.qatia.sectors.get(0);
        Sector other = Planets.qatia.sectors.get(1);
        long previous = squad.squadSeed;
        squad.squadSeed = 1;
        try{
            assertTrue(SquadSectorRegistry.travelBlocked(squad, other));
            assertFalse(SquadSectorRegistry.travelBlocked(squad, squad));
            assertFalse(SquadSectorRegistry.travelBlocked(null, other));
        }finally{
            squad.squadSeed = previous;
        }
    }

    /** Star map availability: one open Quatia sector per group of up to 4 players. */
    @Test
    void quatiaOpensOneSectorPerFourPlayers(){
        assertEquals(1, SquadSectorRegistry.openSectors(1));
        assertEquals(1, SquadSectorRegistry.openSectors(4));
        assertEquals(2, SquadSectorRegistry.openSectors(5));
        assertEquals(2, SquadSectorRegistry.openSectors(8));
    }

    @Test
    void quatiaBlocksSectorsThatBelongToNoSquad(){
        Sector start = Planets.qatia.sectors.get(Planets.qatia.startSector);
        Sector other = Planets.qatia.sectors.get(1);

        assertTrue(SquadSectorRegistry.quatiaOpen(start), "the start sector must stay reachable");
        assertEquals(other.id == Planets.qatia.startSector,
            SquadSectorRegistry.quatiaOpen(other),
            "a second sector must stay blocked while it belongs to no squad");
    }
}
