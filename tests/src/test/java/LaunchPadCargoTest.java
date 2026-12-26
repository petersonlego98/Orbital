import arc.util.Time;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.io.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.campaign.LaunchPad;
import orbital.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import orbital.world.blocks.environment.Floor;
import orbital.world.blocks.storage.CoreBlock.CoreBuild;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Launch pads take a chosen resource and amount from the sector core and send it to any sector. */
class LaunchPadCargoTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    static void flatWorld(int size){
        world.tiles = new Tiles(size, size);
        world.beginMapLoad();
        world.tiles.fill();
        for(Tile tile : world.tiles) tile.setFloor((Floor)Blocks.stone);
        world.endMapLoad();
    }

    @Test
    void chosenCargoLeavesTheCoreAndReachesASectorWithoutBase(){
        var previous = state.rules;
        Sector origin = Planets.lumen.sectors.get(0), target = Planets.lumen.sectors.get(1);
        var oldOrigin = origin.info;
        var oldTarget = target.info;
        var oldTargetSave = target.save;
        try{
            state.rules = new Rules();
            state.rules.sector = origin;
            state.rules.waves = false;
            state.rules.attackMode = false;
            origin.info = new SectorInfo();
            origin.info.destination = target;
            target.info = new SectorInfo();
            target.save = null;
            flatWorld(40);

            Team team = state.rules.defaultTeam;
            world.tile(10, 10).setBlock(Blocks.coreShard, team, 0);
            CoreBuild core = team.core();
            core.items.clear();
            core.items.add(Items.copper, 300);

            world.tile(20, 20).setBlock(Blocks.advancedLaunchPad, team, 0);
            LaunchPadBuild pad = (LaunchPadBuild)world.tile(20, 20).build;

            ItemSeq chosen = new ItemSeq();
            chosen.add(Items.copper, 40);
            ItemSeq loaded = pad.applyCargo(chosen);

            assertEquals(40, loaded.get(Items.copper), "the pad loads the chosen amount");
            assertEquals(260, core.items.get(Items.copper), "the chosen amount leaves the core");
            assertEquals(40, pad.items.get(Items.copper), "the cargo waits in the pad buffer");
            assertEquals(40, pad.launchThreshold(), "the pad launches with the chosen amount instead of a full buffer");
            assertFalse(pad.acceptItem(null, Items.copper), "a chosen cargo reserves the pad buffer");

            Time.setDeltaProvider(() -> 1f);
            pad.efficiency = 1f;
            pad.launchCounter = ((LaunchPad)pad.block).launchTime;
            pad.updateTile();

            assertEquals(0, pad.items.total(), "the pad empties after launching");
            assertFalse(pad.hasCargo(), "the chosen cargo is consumed by the launch");

            LaunchPayload payload = null;
            for(Entityc e : Groups.all){
                if(e instanceof LaunchPayload p){
                    payload = p;
                    break;
                }
            }
            assertNotNull(payload, "the launch creates a payload");
            assertTrue(payload.manual, "chosen cargo is delivered straight to the destination");
            payload.remove();

            assertFalse(target.hasBase(), "the destination still has no base");
            assertEquals(40, target.info.items.get(Items.copper), "the cargo waits in the destination sector");
            assertNull(origin.info.export.get(Items.copper), "chosen cargo must not feed the abstract export rate");
        }finally{
            origin.info = oldOrigin;
            target.info = oldTarget;
            target.save = oldTargetSave;
            state.rules = previous;
        }
    }

    @Test
    void multiItemTerminalAcceptsSeveralResourcesAndSingleItemPadsOnlyTheFirst(){
        var previous = state.rules;
        Sector origin = Planets.lumen.sectors.get(0), target = Planets.lumen.sectors.get(1);
        var oldOrigin = origin.info;
        var oldTarget = target.info;
        var oldTargetSave = target.save;
        try{
            state.rules = new Rules();
            state.rules.sector = origin;
            origin.info = new SectorInfo();
            origin.info.destination = target;
            target.info = new SectorInfo();
            target.save = null;
            flatWorld(40);

            Team team = state.rules.defaultTeam;
            world.tile(10, 10).setBlock(Blocks.coreShard, team, 0);
            CoreBuild core = team.core();
            core.items.clear();
            core.items.add(Items.copper, 300);
            core.items.add(Items.lead, 300);

            world.tile(20, 20).setBlock(Blocks.intersectorTerminal, team, 0);
            LaunchPadBuild terminal = (LaunchPadBuild)world.tile(20, 20).build;
            ItemSeq chosen = new ItemSeq();
            chosen.add(Items.copper, 20);
            chosen.add(Items.lead, 10);
            ItemSeq loaded = terminal.applyCargo(chosen);
            assertEquals(20, loaded.get(Items.copper));
            assertEquals(10, loaded.get(Items.lead));
            assertEquals(30, terminal.launchThreshold());
            assertEquals(280, core.items.get(Items.copper));
            assertEquals(290, core.items.get(Items.lead));

            world.tile(30, 30).setBlock(Blocks.exportMatrix, team, 0);
            LaunchPadBuild matrix = (LaunchPadBuild)world.tile(30, 30).build;
            ItemSeq both = new ItemSeq();
            both.add(Items.copper, 15);
            both.add(Items.lead, 15);
            ItemSeq single = matrix.applyCargo(both);
            assertEquals(15, single.get(Items.copper), "single-item pads keep the first resource");
            assertEquals(0, single.get(Items.lead), "single-item pads ignore a second resource");
            assertEquals(265, core.items.get(Items.copper));
            assertEquals(290, core.items.get(Items.lead), "the second resource stays in the core");
        }finally{
            origin.info = oldOrigin;
            target.info = oldTarget;
            target.save = oldTargetSave;
            state.rules = previous;
        }
    }

    @Test
    void droppingTheCargoReturnsItToTheCore(){
        var previous = state.rules;
        Sector origin = Planets.lumen.sectors.get(0), target = Planets.lumen.sectors.get(1);
        var oldOrigin = origin.info;
        var oldTarget = target.info;
        var oldTargetSave = target.save;
        try{
            state.rules = new Rules();
            state.rules.sector = origin;
            origin.info = new SectorInfo();
            origin.info.destination = target;
            target.info = new SectorInfo();
            target.save = null;
            flatWorld(40);

            Team team = state.rules.defaultTeam;
            world.tile(10, 10).setBlock(Blocks.coreShard, team, 0);
            CoreBuild core = team.core();
            core.items.clear();
            core.items.add(Items.copper, 300);

            world.tile(20, 20).setBlock(Blocks.advancedLaunchPad, team, 0);
            LaunchPadBuild pad = (LaunchPadBuild)world.tile(20, 20).build;

            ItemSeq chosen = new ItemSeq();
            chosen.add(Items.copper, 40);
            pad.applyCargo(chosen);

            ItemSeq smaller = new ItemSeq();
            smaller.add(Items.copper, 10);
            ItemSeq kept = pad.applyCargo(smaller);
            assertEquals(10, kept.get(Items.copper));
            assertEquals(10, pad.items.get(Items.copper));
            assertEquals(290, core.items.get(Items.copper), "the dropped part goes back to the core");

            pad.applyCargo(new ItemSeq());
            assertFalse(pad.hasCargo());
            assertEquals(0, pad.items.total());
            assertEquals(300, core.items.get(Items.copper), "clearing the cargo returns everything to the core");
        }finally{
            origin.info = oldOrigin;
            target.info = oldTarget;
            target.save = oldTargetSave;
            state.rules = previous;
        }
    }

    @Test
    void cargoWaitingInASectorIsDeliveredToTheCoreOnLanding(){
        var previous = state.rules;
        Sector sector = Planets.lumen.sectors.get(1);
        var oldInfo = sector.info;
        var oldSave = sector.save;
        try{
            state.rules = new Rules();
            state.rules.sector = sector;
            sector.info = new SectorInfo();
            sector.info.items.add(Items.copper, 40);
            sector.save = null;
            flatWorld(20);

            Team team = state.rules.defaultTeam;
            world.tile(10, 10).setBlock(Blocks.coreShard, team, 0);
            CoreBuild core = team.core();
            core.items.clear();
            core.items.add(Items.lead, 5);
            core.storageCapacity = 1000;

            sector.info.deliverWaitingCargo(core);

            assertEquals(40, core.items.get(Items.copper), "the waiting cargo is in the core");
            assertEquals(5, core.items.get(Items.lead), "existing core items are kept");
            assertEquals(0, sector.info.items.total, "the waiting cargo is consumed by the transfer");
        }finally{
            sector.info = oldInfo;
            sector.save = oldSave;
            state.rules = previous;
        }
    }

    @Test
    void chosenCargoSurvivesAMapSave() throws Exception{
        var previous = state.rules;
        Sector origin = Planets.lumen.sectors.get(0), target = Planets.lumen.sectors.get(1);
        var oldOrigin = origin.info;
        var oldTarget = target.info;
        var oldTargetSave = target.save;
        try{
            state.rules = new Rules();
            state.rules.sector = origin;
            origin.info = new SectorInfo();
            origin.info.destination = target;
            target.info = new SectorInfo();
            target.save = null;
            flatWorld(40);

            Team team = state.rules.defaultTeam;
            world.tile(10, 10).setBlock(Blocks.coreShard, team, 0);
            CoreBuild core = team.core();
            core.items.clear();
            core.items.add(Items.copper, 300);

            world.tile(20, 20).setBlock(Blocks.advancedLaunchPad, team, 0);
            LaunchPadBuild pad = (LaunchPadBuild)world.tile(20, 20).build;
            ItemSeq chosen = new ItemSeq();
            chosen.add(Items.copper, 40);
            pad.applyCargo(chosen);

            var writer = SaveIO.getSaveWriter();
            var bytes = new java.io.ByteArrayOutputStream();
            writer.writeMap(new java.io.DataOutputStream(bytes));

            LaunchPadBuild reloaded = (LaunchPadBuild)world.tile(20, 20).build;
            writer.readMap(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray())),
                new SaveReadState(world.makeSectorContext(origin)));

            reloaded = (LaunchPadBuild)world.tile(20, 20).build;
            assertEquals(40, reloaded.cargo.get(Items.copper), "the chosen cargo is saved with the pad");
            assertEquals(40, reloaded.items.get(Items.copper), "the loaded cargo is saved in the buffer");
        }finally{
            origin.info = oldOrigin;
            target.info = oldTarget;
            target.save = oldTargetSave;
            state.rules = previous;
        }
    }
}
