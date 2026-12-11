import orbital.gen.Groups;
import orbital.content.Blocks;
import orbital.content.Planets;
import orbital.maps.generators.BlackHoleGenerator;
import orbital.content.UnitTypes;
import orbital.world.blocks.environment.BlackHoleBlock;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Gargantua sector: maximum size, black hole at the centre, Eclipse Herald fleet spawned. */
class BlackHoleSectorTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void gargantuaSectorIsMaximumSizeWithHoleAtCentre(){
        assertEquals(BlackHoleGenerator.size, Planets.gargantua.sectors.first().getSize());
        world.loadSector(Planets.gargantua.sectors.first());
        assertEquals(Blocks.blackHole, world.tile(world.width() / 2, world.height() / 2).block(),
            "black hole must sit at the sector centre");
        assertTrue(world.tile(world.width() / 2 + 55, world.height() / 2).build != null,
            "player core shelf must be placed east of the hole");
    }

    @Test
    void gargantuaSectorHasOreBandsByDepth(){
        world.loadSector(Planets.gargantua.sectors.first());
        int yellow = 0, green = 0, red = 0;
        for(var tile : world.tiles){
            if(tile.overlay() == Blocks.orePetronioYellow) yellow++;
            else if(tile.overlay() == Blocks.orePetronioGreen) green++;
            else if(tile.overlay() == Blocks.orePetronioRed) red++;
        }
        assertTrue(yellow > 0, "outer band: yellow petronio ore missing");
        assertTrue(green > 0, "mid band: green petronio ore missing");
        assertTrue(red > 0, "inner band: red petronio ore missing");
    }

    @Test
    void diveUpgradeCostsGrowQuadratically(){
        //4 * (level+1)^2: 4, 16, 36, 64, 100 for levels 0..4
        assertEquals(4, BlackHoleBlock.upgradeCost(0));
        assertEquals(16, BlackHoleBlock.upgradeCost(1));
        assertEquals(100, BlackHoleBlock.upgradeCost(4));
        assertTrue(BlackHoleBlock.maxUpgradeLevel == 5);
    }

    @Test
    void orbitalFragmentsInhabitTheSector(){
        world.loadSector(Planets.gargantua.sectors.first());
        int fragments = 0;
        for(var unit : Groups.unit){
            if(unit.type.name.equals("orbital-fragment")) fragments++;
        }
        assertTrue(fragments >= 12, "expected at least 12 orbital fragments, found " + fragments);
        //band thresholds by distance to the centre
        assertEquals(0, BlackHoleBlock.fragmentTier(500f));
        assertEquals(1, BlackHoleBlock.fragmentTier(800f));
        assertEquals(2, BlackHoleBlock.fragmentTier(1200f));
    }

    private int countFragments(){
        int n = 0;
        for(var unit : Groups.unit){
            if(unit.type == UnitTypes.orbitalFragment) n++;
        }
        return n;
    }

    @Test
    void maintainFragmentsRespawnsMinedFragments() throws Exception{
        world.loadSector(Planets.gargantua.sectors.first());
        //simulate a loaded (pre-fragment) sector: no fragments, runtime maintenance must replace them
        var victims = new arc.struct.Seq<orbital.gen.Unit>();
        Groups.unit.each(u -> {
            if(u.type == UnitTypes.orbitalFragment) victims.add(u);
        });
        victims.each(u -> u.remove());
        assertEquals(0, countFragments());

        var maintain = BlackHoleBlock.class.getDeclaredMethod("maintainFragments", float.class, float.class);
        maintain.setAccessible(true);
        maintain.invoke(null, world.unitWidth() / 2f, world.unitHeight() / 2f);

        assertTrue(countFragments() >= 12, "runtime maintenance must keep four fragments per band");
    }

    @Test
    void phase3StreakAndUnstableRules(){
        //unstable singularity: one deterministic day per week
        assertTrue(BlackHoleBlock.unstableOn(5));
        assertTrue(BlackHoleBlock.unstableOn(12));
        assertFalse(BlackHoleBlock.unstableOn(6));
        //streak: first dive = 1, consecutive day extends, same day keeps, gap restarts
        assertEquals(1, BlackHoleBlock.nextStreak(0, -1, 100));
        assertEquals(4, BlackHoleBlock.nextStreak(3, 99, 100));
        assertEquals(3, BlackHoleBlock.nextStreak(3, 100, 100));
        assertEquals(1, BlackHoleBlock.nextStreak(3, 95, 100));
        //bonus: capped at 7/day, doubled while unstable
        assertEquals(7, BlackHoleBlock.streakEchoBonus(10, false));
        assertEquals(14, BlackHoleBlock.streakEchoBonus(10, true));
        assertEquals(0, BlackHoleBlock.streakEchoBonus(0, true));
    }

    @Test
    void eclipseHeraldsInhabitTheSector(){
        world.loadSector(Planets.gargantua.sectors.first());
        long heralds = Groups.unit.count(u -> u.type.name.contains("eclipse-herald"));
        assertTrue(heralds >= 20, "expected the full herald fleet, found " + heralds);
    }
}
