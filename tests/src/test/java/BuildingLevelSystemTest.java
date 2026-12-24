import arc.util.Time;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.io.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.ConstructBlock;
import orbital.world.blocks.ConstructBlock.ConstructBuild;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies per-building levels, their stat curves, upgrades and save persistence. */
public class BuildingLevelSystemTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void map(){
        world.resize(32, 32);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
    }

    @Test
    void levelStartsAtOneAndClampsToTheAllowedRange(){
        Building duo = place(Blocks.duo, 10, 10);

        assertEquals(1, duo.level);

        duo.setLevel(1000);
        assertEquals(BuildingLevels.maxLevel, duo.level);

        duo.setLevel(-5);
        assertEquals(1, duo.level);
    }

    @Test
    void levelScalesHealthAndKeepsTheCurrentHealthRatio(){
        Building duo = place(Blocks.duo, 10, 10);
        float baseMax = duo.maxHealth;

        duo.setLevel(100);
        assertEquals(baseMax * BuildingLevels.healthMultiplier(100), duo.maxHealth, 0.5f);

        duo.health = duo.maxHealth / 2f;
        duo.setLevel(50);
        assertEquals(duo.maxHealth / 2f, duo.health, 1f);
        assertTrue(duo.health <= duo.maxHealth);
    }

    @Test
    void levelImprovesProgressSpeedAndCapacity(){
        Time.setDeltaProvider(() -> 1f);
        Building duo = place(Blocks.duo, 10, 10);
        duo.efficiency = 1f;

        float baseProgress = duo.getProgressIncrease(60f);
        duo.setLevel(100);
        assertTrue(duo.getProgressIncrease(60f) > baseProgress * 2.5f,
            "level 100 must produce noticeably faster than level 1");

        Building vault = place(Blocks.vault, 12, 12);
        int baseCapacity = vault.getMaximumAccepted(Items.copper);
        vault.setLevel(100);
        assertTrue(vault.getMaximumAccepted(Items.copper) > baseCapacity);
    }

    @Test
    void upgradeSpendsCoreResourcesAndStopsAtMaxLevel(){
        Building core = place(Blocks.coreShard, 5, 5);
        assertNotNull(Team.sharded.core());
        core.items.add(Items.copper, 100000);
        core.items.add(Items.lead, 100000);

        Building duo = place(Blocks.duo, 10, 10);
        assertTrue(BuildingLevels.canUpgrade(duo, Team.sharded));

        int copperBefore = core.items.get(Items.copper);
        assertTrue(BuildingLevels.upgrade(duo, Team.sharded));
        //resources are spent immediately and the timed evolution begins
        assertTrue(core.items.get(Items.copper) < copperBefore, "the upgrade must spend copper from the core");
        assertTrue(duo.evolving, "a timed evolution must start");
        assertEquals(2, duo.evolveTarget);
        assertEquals(1, duo.level, "the level only changes when the evolution finishes");
        assertFalse(BuildingLevels.canUpgrade(duo, Team.sharded), "cannot stack upgrades while evolving");

        //advance time until the evolution completes
        Time.setDeltaProvider(() -> 1f);
        for(int i = 0; i < 1000 && duo.evolving; i++) duo.update();
        assertFalse(duo.evolving);
        assertEquals(2, duo.level, "the new level applies when the timer completes");

        duo.setLevel(BuildingLevels.maxLevel);
        assertFalse(BuildingLevels.canUpgrade(duo, Team.sharded));
        assertFalse(BuildingLevels.upgrade(duo, Team.sharded));
    }

    @Test
    void levelAndScaledHealthSurviveSaveLoad(){
        Building duo = place(Blocks.duo, 10, 10);
        duo.setLevel(42);
        duo.health = duo.maxHealth * 0.5f;

        float expectedMax = duo.maxHealth;
        float expectedHealth = duo.health;

        SaveIO.write(saveDirectory.child("building-level.msav"));
        logic.reset();
        SaveIO.load(saveDirectory.child("building-level.msav"));

        Building loaded = world.tile(10, 10).build;
        assertNotNull(loaded, "the leveled building must exist after loading");
        assertEquals(42, loaded.level);
        assertEquals(expectedMax, loaded.maxHealth, 0.5f);
        assertEquals(expectedHealth, loaded.health, 0.5f);
    }

    @Test
    void sameBuildingsShareTheSameLevelUpgrade(){
        Groups.build.clear();
        place(Blocks.coreShard, 5, 5);
        //the group pays from the team core, once for the shared block-type level
        Building core = Team.sharded.core();
        core.items.add(Items.copper, 100000);
        core.items.add(Items.graphite, 100000);

        Building a = place(Blocks.duo, 10, 10), b = place(Blocks.duo, 12, 10), c = place(Blocks.duo, 14, 10);
        c.setLevel(3);
        assertEquals(3, a.level, "identical buildings share the same level");
        assertEquals(3, b.level, "identical buildings share the same level");
        assertEquals(3, c.level);

        BuildingGroup group = BuildingGroup.of(Blocks.duo, Team.sharded);
        assertNotNull(group);
        assertEquals(3, group.count(), "one group holds every copy of the block");
        assertEquals(3, group.lowestLevel);
        assertEquals(3, group.highestLevel);
        assertEquals(3, group.targetLevel);
        assertEquals(3, group.targetCount, "all copies share the evolution");

        ItemStack[] unit = BuildingLevels.upgradeCost(Blocks.duo, 4);
        ItemStack[] total = group.totalCost();
        for(int i = 0; i < unit.length; i++){
            assertEquals(unit[i].amount, total[i].amount, "the shared level costs once for the block type");
        }

        //a newly placed copy inherits the shared level
        Building copy = place(Blocks.duo, 16, 10);
        assertEquals(3, copy.level);
        copy.tile.remove();

        int copper = core.items.get(Items.copper);
        assertEquals(3, group.evolve());
        assertEquals(copper - unit[0].amount, core.items.get(Items.copper), "the whole group is charged once");
        assertTrue(a.evolving && b.evolving && c.evolving, "every copy evolves together");
        assertEquals(4, a.evolveTarget);

        //the evolving copies count at the next level: nothing idle sits at level 3, so nothing more evolves
        assertEquals(4, group.targetLevel);
        assertEquals(0, group.targetCount);
        assertEquals(0, group.evolve(), "copies already evolving are left out, without charging anything");
        assertEquals(copper - unit[0].amount, core.items.get(Items.copper));

        Time.setDeltaProvider(() -> 1f);
        for(int i = 0; i < 1000 && (a.evolving || b.evolving || c.evolving); i++){
            a.update();
            b.update();
            c.update();
        }
        group.refresh();
        assertEquals(4, a.level);
        assertEquals(4, b.level);
        assertEquals(4, c.level);
        assertEquals(4, group.lowestLevel);
        assertEquals(4, group.targetLevel);
        assertEquals(3, group.targetCount);
    }

    @Test
    void sharedEvolutionIsAtomicWhenTheCoreCannotPayTheSharedCost(){
        Groups.build.clear();
        place(Blocks.coreShard, 5, 5);
        Building core = Team.sharded.core();
        core.items.clear();

        Building a = place(Blocks.duo, 10, 10), b = place(Blocks.duo, 12, 10), c = place(Blocks.duo, 14, 10);
        ItemStack[] unit = BuildingLevels.upgradeCost(Blocks.duo, 2);
        //one short of the single shared cost
        core.items.add(unit[0].item, unit[0].amount - 1);

        BuildingGroup group = BuildingGroup.of(Blocks.duo, Team.sharded);
        assertFalse(group.canEvolve());
        assertFalse(group.missing().isEmpty(), "the missing amounts are reported");
        assertEquals(1, group.missing().first().amount, "exactly one item is missing");

        int copper = core.items.get(Items.copper);
        assertEquals(0, group.evolve());
        assertEquals(copper, core.items.get(Items.copper), "nothing is charged when the cost is not covered");
        assertFalse(a.evolving || b.evolving || c.evolving, "no timer starts on a partial payment");

        core.items.add(unit[0].item, 1);
        assertTrue(group.canEvolve());
        assertEquals(3, group.evolve());
        assertEquals(0, core.items.get(Items.copper));
    }

    @Test
    void maxLevelGroupsHaveNothingToEvolve(){
        Groups.build.clear();
        place(Blocks.coreShard, 5, 5);
        //the group pays from the team core, exactly like a single upgrade
        Building core = Team.sharded.core();
        core.items.add(Items.copper, 100000);
        core.items.add(Items.graphite, 100000);
        Building a = place(Blocks.duo, 10, 10), b = place(Blocks.duo, 12, 10);
        a.setLevel(BuildingLevels.maxLevel);
        b.setLevel(BuildingLevels.maxLevel);

        BuildingGroup group = BuildingGroup.of(Blocks.duo, Team.sharded);
        assertTrue(group.maxed());
        assertEquals(0, group.targetCount);
        assertFalse(group.canEvolve());
        assertEquals(0, group.evolve());
    }

    @Test
    void largeGroupsAreCollectedInOnePass(){
        Groups.build.clear();
        place(Blocks.coreShard, 2, 2);
        int placed = 0;
        for(int x = 6; x < 30; x++){
            for(int y = 6; y < 30; y++){
                place(Blocks.conveyor, x, y);
                placed++;
            }
        }
        BuildingGroup conveyors = BuildingGroup.collect(Team.sharded).find(g -> g.block == Blocks.conveyor);
        assertNotNull(conveyors);
        assertEquals(placed, conveyors.count(), "hundreds of conveyors make a single card");
        assertEquals(placed, conveyors.targetCount);
    }

    @Test
    void finishedConstructionKeepsTheLevelScaledHealth(){
        Groups.build.clear();
        Building existing = place(Blocks.duo, 12, 10);
        existing.setLevel(50);
        float scaledBase = Blocks.duo.health * BuildingLevels.healthMultiplier(50);

        Tile tile = world.tile(10, 10);
        tile.setBlock(ConstructBlock.get(Blocks.duo.size), Team.sharded, 0);
        ConstructBuild site = (ConstructBuild)tile.build;
        site.setConstruct(Blocks.air, Blocks.duo);
        ConstructBlock.constructed(tile, Blocks.duo, null, (byte)0, Team.sharded, null);

        Building built = tile.build;
        assertEquals(Blocks.duo, built.block);
        assertEquals(50, built.level);
        assertEquals(scaledBase, built.maxHealth, 0.5f);
        assertEquals(built.maxHealth, built.health, 0.5f, "a finished building must start at full level-scaled health");

        //damage taken by the construction site carries over as the same fraction of the scaled max
        Tile damagedTile = world.tile(14, 10);
        damagedTile.setBlock(ConstructBlock.get(Blocks.duo.size), Team.sharded, 0);
        ConstructBuild damaged = (ConstructBuild)damagedTile.build;
        damaged.setConstruct(Blocks.air, Blocks.duo);
        damaged.health = damaged.maxHealth * 0.5f;
        ConstructBlock.constructed(damagedTile, Blocks.duo, null, (byte)0, Team.sharded, null);

        assertEquals(damagedTile.build.maxHealth * 0.5f, damagedTile.build.health, 0.5f);
    }

    private static Building place(Block block, int x, int y){
        Tile tile = world.tile(x, y);
        tile.setBlock(block, Team.sharded);
        return tile.build;
    }
}
