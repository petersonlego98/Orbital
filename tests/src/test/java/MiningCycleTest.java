import arc.math.geom.Vec2;
import arc.util.Time;
import orbital.ai.MiningCycle;
import orbital.ai.types.CommandAI;
import orbital.ai.UnitCommand;
import orbital.ai.ItemUnitStance;
import orbital.content.Blocks;
import orbital.content.Items;
import orbital.content.UnitTypes;
import orbital.engine.world.OreReserves;
import orbital.game.Team;
import orbital.gen.Unit;
import orbital.world.Tile;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class MiningCycleTest{
    private Tile first, second, lead;

    @BeforeAll
    static void init(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void loadDeposits(){
        world.loadGenerator(24, 24, tiles -> {
            tiles.fill();
            for(Tile tile : tiles) tile.setFloor(Blocks.stone.asFloor());
            first = tiles.get(6, 5);
            second = tiles.get(8, 5);
            lead = tiles.get(7, 5);
            first.setOverlay(Blocks.oreCopper);
            second.setOverlay(Blocks.oreCopper);
            lead.setOverlay(Blocks.oreLead);
            tiles.get(4, 5).setBlock(Blocks.coreShard, Team.sharded);
        });
    }

    @Test
    void continuesToTheNextDepositAndDeliversTheLastLoad(){
        Unit unit = UnitTypes.mono.create(Team.sharded);
        unit.set(first.worldx(), first.worldy());
        var cycle = new MiningCycle();
        var movement = new Vec2();
        var core = world.tile(4, 5).build;
        int before = core.items.get(Items.copper);

        assertFalse(cycle.update(unit, item -> item == Items.copper, movement));
        assertSame(first, unit.mineTile);
        OreReserves.consume(first, Integer.MAX_VALUE);

        assertFalse(cycle.update(unit, item -> item == Items.copper, movement));
        assertSame(second, unit.mineTile);
        OreReserves.consume(second, Integer.MAX_VALUE);
        unit.addItem(Items.copper, 3);

        assertFalse(cycle.update(unit, item -> item == Items.copper, movement));
        assertEquals(before + 3, core.items.get(Items.copper));
        assertTrue(cycle.update(unit, item -> item == Items.copper, movement));
        assertNull(unit.mineTile);
        assertSame(Blocks.oreLead, lead.overlay());
        assertFalse(indexer.hasOre(Items.copper));
    }

    @Test
    void groundUnitCanStartMiningAnIndexedDeposit(){
        Unit unit = UnitTypes.dagger.create(Team.sharded);
        unit.set(first.worldx(), first.worldy());
        assertTrue(unit.controller() instanceof CommandAI);
        CommandAI ai = (CommandAI)unit.controller();
        ai.command(UnitCommand.mineCommand);
        ai.updateUnit();
        assertSame(first, unit.mineTile);
    }

    @Test
    void eludeDrainsBothDepositsAndCarriesOreToTheCore(){
        first.extraData = second.extraData = 1;
        Unit unit = UnitTypes.elude.create(Team.sharded);
        unit.set(first.worldx(), first.worldy());
        CommandAI ai = (CommandAI)unit.controller();
        ai.command(UnitCommand.mineCommand);
        ai.setStance(ItemUnitStance.getByItem(Items.copper));
        var core = world.tile(4, 5).build;
        int before = core.items.get(Items.copper);
        float previousDelta = Time.delta;
        Time.delta = 1f;
        try{
            for(int frame = 0; frame < 180; frame++) unit.update();
        }finally{
            Time.delta = previousDelta;
        }

        assertSame(Blocks.air, first.overlay());
        assertSame(Blocks.air, second.overlay());
        assertSame(Blocks.oreLead, lead.overlay());
        assertEquals(before + 2, core.items.get(Items.copper));
    }
}
