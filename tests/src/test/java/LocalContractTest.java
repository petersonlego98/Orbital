import arc.Core;
import orbital.content.*;
import orbital.core.GameState.State;
import orbital.game.*;
import orbital.gen.Building;
import orbital.type.Sector;
import orbital.world.blocks.storage.CoreBlock.CoreBuild;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static orbital.game.LocalContract.*;
import static orbital.game.SectorContracts.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class LocalContractTest{
    private final long start = 100000;
    private Sector sector;
    private SectorInfo old;
    private Rules rules;
    private State previous;
    private Building command;
    private CoreBuild core;
    private ContractBoard board;

    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
        Core.settings.setJson(orbital.io.JsonIO.json);
    }

    @BeforeEach void prepare(){
        rules = state.rules;
        previous = state.isMenu() ? State.menu : state.isPlaying() ? State.playing : State.paused;
        state.rules = new Rules();
        sector = state.rules.sector = Planets.qatia.getStartSector();
        old = sector.info;
        sector.info = new SectorInfo();
        world.resize(32, 32);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        world.tile(6, 6).setBlock(Blocks.coreShard, Team.sharded);
        world.tile(20, 20).setBlock(Blocks.colonyCommand, Team.sharded);
        command = world.tile(20, 20).build;
        core = Team.sharded.core();
        core.items.clear();
        core.storageCapacity = 1000;
        state.set(State.paused);
        board = new ContractBoard(sector, command);
    }

    @AfterEach void restore(){
        state.set(previous);
        state.rules = rules;
        sector.info = old;
        sector.saveInfo();
    }

    void reload(){
        sector.loadInfo();
        core.items.clear();
        core.items.add(sector.info.items);
        board = new ContractBoard(sector, command);
    }

    @Test void partialDeliveryAndReceiptSurviveReload(){
        int global = GlobalInventory.items().total;
        core.items.set(Items.copper, 400);
        assertTrue(board.accept(supply, start));
        assertFalse(board.accept(supply, start + 1));
        assertTrue(board.deliver(supply, 50, start));
        var stale = board;
        reload();
        assertFalse(stale.deliver(supply, 50, start));
        assertEquals(350, board.stock(supply));
        assertEquals(50, board.progress(supply).delivered);
        assertFalse(board.claim(supply));
        assertFalse(board.deliver(supply, 251, start));
        assertTrue(board.deliver(supply, 250, start + supply.duration() - 1));
        reload();
        assertEquals(ready, board.progress(supply).status(supply, Long.MAX_VALUE));
        assertTrue(board.claim(supply));
        reload();
        assertFalse(board.claim(supply));
        assertFalse(board.accept(supply, start + supply.duration()));
        assertEquals(100, board.stock(supply));
        assertEquals(75, core.items.get(Items.lead));
        assertEquals(global, GlobalInventory.items().total);
    }

    @Test void deadlineRefundIsBoundedAndRetryIsSafe(){
        core.items.set(Items.lead, 150);
        assertTrue(board.accept(urgent, start));
        assertTrue(board.deliver(urgent, 50, start));
        long end = start + urgent.duration();
        assertFalse(board.deliver(urgent, 100, end));
        reload();
        assertFalse(board.deliver(urgent, 100, start + 1));
        core.items.set(Items.lead, 1000);
        assertFalse(board.recover(urgent, end));
        core.items.set(Items.lead, 980);
        assertTrue(board.recover(urgent, end));
        reload();
        assertEquals(1000, board.stock(urgent));
        assertEquals(30, board.progress(urgent).delivered);
        core.items.set(Items.lead, 900);
        assertTrue(board.recover(urgent, end));
        assertEquals(930, board.stock(urgent));
        assertFalse(board.recover(urgent, end));
        assertTrue(board.accept(urgent, end));
        assertTrue(board.deliver(urgent, 150, end));
        assertTrue(board.claim(urgent));
        assertEquals(100, core.items.get(Items.copper));
    }

    @Test void researchWaitsForRewardSpace(){
        core.items.set(Items.graphite, 100);
        core.items.set(Items.copper, 801);
        assertTrue(board.accept(research, start));
        assertTrue(board.deliver(research, 100, start));
        assertFalse(board.claim(research));
        assertEquals(801, core.items.get(Items.copper));
        assertFalse(board.recover(research, Long.MAX_VALUE));
        core.items.set(Items.copper, 800);
        assertTrue(board.claim(research));
        assertEquals(1000, core.items.get(Items.copper));
        assertFalse(board.claim(research));
    }

    @Test void invalidActionsNeverDebit(){
        core.items.set(Items.copper, 20);
        assertFalse(board.deliver(supply, 10, start));
        assertTrue(board.accept(supply, start));
        assertFalse(board.deliver(supply, -1, start));
        assertFalse(board.deliver(supply, 0, start));
        assertFalse(board.deliver(supply, 21, start));
        assertFalse(board.deliver(supply, 10, start - 1));
        world.tile(20, 20).setBlock(Blocks.air);
        assertFalse(board.deliver(supply, 10, start));
        assertEquals(20, board.stock(supply));
    }

    @Test void independentTimersAndEmptyExpiry(){
        assertTrue(board.accept(supply, start));
        assertTrue(board.accept(urgent, start));
        long end = start + urgent.duration();
        board.expire(end);
        assertEquals(active, board.progress(supply).status(supply, end));
        assertEquals(expired, board.progress(urgent).status(urgent, end));
        assertEquals(available, board.progress(research).status(research, end));
        assertTrue(board.recover(urgent, end));
        assertEquals(available, board.progress(urgent).status(urgent, end));
    }
}
