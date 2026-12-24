import arc.util.Time;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.Building;
import orbital.type.Liquid;
import orbital.world.Block;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class LiquidReactionTest{
    Rules rules;
    float delta;

    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach void prepare(){
        rules = state.rules;
        state.rules = new Rules();
        delta = Time.delta;
        Time.delta = 1;
        world.resize(40, 40);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
    }

    @AfterEach void restore(){
        Time.delta = delta;
        state.rules = rules;
    }

    Building place(Block block, int x){
        world.tile(x, 12).setBlock(block, Team.sharded);
        return world.tile(x, 12).build;
    }

    /** Source conduit holding the incoming liquid, facing a multi-liquid router. */
    Building[] setup(Liquid incoming, float incomingAmount){
        Building source = place(Blocks.conduit, 10);
        Building dest = place(Blocks.liquidRouter, 11);
        source.liquids.add(incoming, incomingAmount);
        return new Building[]{source, dest};
    }

    @Test void reactsWithSlagEvenWhenAnotherLiquidWasTouchedLast(){
        //router holds mostly slag, but a trace of water was added last, so
        //liquids.current() is water and the old currentAmount() gate missed the reaction
        Building[] pair = setup(Liquids.hydrogen, 15f);
        Building source = pair[0], dest = pair[1];
        dest.liquids.add(Liquids.slag, 60f);
        dest.liquids.add(Liquids.water, 1f);

        source.moveLiquid(dest, Liquids.hydrogen);

        assertTrue(source.health < source.maxHealth, "hydrogen against stored slag should burn the source");
        assertTrue(dest.health < dest.maxHealth, "hydrogen against stored slag should burn the destination");
    }

    @Test void fireTakesPriorityOverSteamInMultiLiquidDestination(){
        //slag arriving at oil + water: oil should catch fire instead of the
        //water merely steaming the slag away, regardless of touch order
        Building[] pair = setup(Liquids.slag, 15f);
        Building source = pair[0], dest = pair[1];
        dest.liquids.add(Liquids.oil, 60f);
        dest.liquids.add(Liquids.water, 60f);

        source.moveLiquid(dest, Liquids.slag);

        assertTrue(source.health < source.maxHealth, "slag against stored oil should burn");
        assertEquals(15f, source.liquids.get(Liquids.slag), 0.001f, "fire does not consume the incoming liquid");
    }

    @Test void traceReactiveLiquidDoesNotReact(){
        //a trace of slag below 10% of capacity is not a meaningful amount
        Building[] pair = setup(Liquids.hydrogen, 15f);
        Building source = pair[0], dest = pair[1];
        dest.liquids.add(Liquids.water, 60f);
        dest.liquids.add(Liquids.slag, 1f);

        source.moveLiquid(dest, Liquids.hydrogen);

        assertEquals(source.maxHealth, source.health, 0.001f);
        assertEquals(dest.maxHealth, dest.health, 0.001f);
        assertEquals(15f, source.liquids.get(Liquids.hydrogen), 0.001f);
    }
}
