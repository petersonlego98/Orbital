import arc.util.Time;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.Building;
import orbital.world.Block;
import orbital.world.blocks.payloads.BuildPayload;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class PayloadLoaderTest{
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

    Building place(Block block, int x, int y){
        world.tile(x, y).setBlock(block, Team.sharded);
        return world.tile(x, y).build;
    }

    @Test void loadsLiquidIntoConduitPayloadsWithoutCrashing(){
        //the payload building sits on Vars.emptyTile, not a real tile; conduit
        //acceptLiquid implementations must tolerate that
        for(Block block : new Block[]{Blocks.conduit, Blocks.platedConduit}){
            Building loader = place(Blocks.payloadLoader, 12, 12);
            loader.efficiency = 1f;
            BuildPayload payload = new BuildPayload(block, Team.sharded);
            loader.handlePayload(loader, payload);
            loader.liquids.add(Liquids.water, 10f);

            loader.updateTile();

            assertTrue(payload.build.liquids.get(Liquids.water) > 0f,
                block.name + " payload should receive liquid from the loader");
            assertTrue(loader.liquids.get(Liquids.water) < 10f,
                "loader should have given up some liquid to the " + block.name + " payload");

            world.tile(12, 12).setBlock(Blocks.air);
        }
    }

    @Test void unloadsLiquidFromTankPayloadWithoutCrashing(){
        Building unloader = place(Blocks.payloadUnloader, 12, 12);
        unloader.efficiency = 1f;
        BuildPayload payload = new BuildPayload(Blocks.liquidTank, Team.sharded);
        payload.build.liquids.add(Liquids.water, 100f);
        unloader.handlePayload(unloader, payload);

        unloader.updateTile();

        assertTrue(unloader.liquids.get(Liquids.water) > 0f,
            "unloader should receive liquid from the tank payload");
        assertTrue(payload.build.liquids.get(Liquids.water) < 100f,
            "tank payload should have given up some liquid");
    }
}
