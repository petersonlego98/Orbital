import arc.*;
import arc.files.Fi;
import orbital.content.*;
import orbital.game.*;
import orbital.game.EventType.FunnelEvent;
import orbital.game.metrics.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.util.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class CampaignFunnelTest{
    @TempDir File dir;
    private static final long day = 86_400_000L;

    private CampaignFunnel reopen() throws IOException{
        return new CampaignFunnel(new FunnelStore(new Fi(new File(dir, "report"))));
    }

    @Test void founderInterestIsLocalAndDeduplicatedAcrossRestarts() throws Exception{
        CampaignFunnel f = reopen();
        f.open(1, false);
        f.record(FunnelEvent.founderPreview, 2);
        assertFalse(reopen().report().contains("founderInterest"));
        f.record(FunnelEvent.founderInterest, 3);
        reopen().record(FunnelEvent.founderInterest, 4);
        assertTrue(reopen().report().contains("new.founderInterest = 3"));
        assertTrue(reopen().report().contains("new.founderPreview = 2"));
        assertTrue(reopen().recorded(FunnelEvent.founderInterest));
        reopen().record(FunnelEvent.restored, 5);
        assertFalse(reopen().recorded(FunnelEvent.founderInterest));
    }

    @Test void utcDaysSurviveRestartAndIgnoreRepeatedOpens() throws Exception{
        CampaignFunnel f = reopen();
        f.open(day - 1, false);
        for(int d : new int[]{1, 7, 30, 31}){
            f = reopen();
            f.open(day * d, true);
            f.open(day * d + 10, true);
        }
        String report = reopen().report();
        assertTrue(report.contains("cohort = new"));
        assertEquals(4, report.lines().filter(s -> s.startsWith("D")).count());
        assertTrue(report.contains("D0 = " + (day - 1) + "\n"));
        for(int d : new int[]{1, 7, 30}) assertTrue(report.contains("D" + d + " = " + day * d + "\n"));
    }

    @Test void milestonesAreFirstOnlyAndRestoreSeparatesHistory() throws Exception{
        CampaignFunnel f = reopen();
        f.open(0, true);
        f.record(FunnelEvent.sent, 1);
        f.record(FunnelEvent.blocked, 2);
        assertFalse(reopen().report().contains("delivered"));
        f.record(FunnelEvent.delivered, 3);
        f = reopen();
        f.record(FunnelEvent.delivered, 4);
        f.record(FunnelEvent.restored, 5);
        f.record(FunnelEvent.restored, 6);
        f.record(FunnelEvent.delivered, 7);
        String report = reopen().report();
        assertTrue(report.contains("existing.delivered = 3\n"));
        assertTrue(report.contains("restored.delivered = 7\n"));
        assertTrue(report.contains("restored.restored = 5\n"));
        assertTrue(report.contains("cohort = restored"));
    }

    @Test void repeatRequiresSameDirectionAndModeWithinObservation() throws Exception{
        ApplicationTests.launchApplication(false);
        var a = orbital.content.Planets.lumen.sectors.get(0);
        var b = orbital.content.Planets.lumen.sectors.get(1);
        var f = reopen();
        f.open(1, false);
        f.delivery(a, b, "direct", 2);
        f.delivery(b, a, "direct", 3);
        f.delivery(b, a, "corridor", 4);
        assertFalse(f.recorded(FunnelEvent.routeRepeated));
        f.record(FunnelEvent.restored, 5);
        f.delivery(b, a, "corridor", 6);
        assertFalse(f.recorded(FunnelEvent.routeRepeated));
        f = reopen();
        f.open(7, false);
        f.delivery(b, a, "corridor", 8);
        assertFalse(f.recorded(FunnelEvent.routeRepeated));
        f.delivery(b, a, "corridor", 9);
        assertTrue(reopen().report().contains("restored.routeRepeated = 9"));
        assertTrue(reopen().report().contains("reviewStart = 1"));
    }

    @Test void optInAndDisablePreserveEconomy() throws Exception{
        ApplicationTests.launchApplication(false);
        Fi previous = orbital.Vars.dataDirectory;
        boolean enabled = Core.settings.getBool(FunnelTracker.preference, false);
        try{
            orbital.Vars.dataDirectory = new Fi(dir);
            Core.settings.put(FunnelTracker.preference, false);
            FunnelTracker.init();
            FunnelTracker.open();
            List<Number> baseline = sequence();
            ColonyNetworkTest.transportSurvivesReloadAndWaitsForSpace(() -> {});
            Fi report = orbital.Vars.dataDirectory.child("local-funnel.properties");
            assertFalse(report.exists());
            Core.settings.put(FunnelTracker.preference, true);
            FunnelTracker.open();
            assertEquals(baseline, sequence());
            assertTrue(FunnelTracker.report().contains(".automation = "));
            ColonyNetworkTest.transportSurvivesReloadAndWaitsForSpace(() -> {
                assertTrue(FunnelTracker.report().contains(".sent = "));
                assertTrue(FunnelTracker.report().contains(".blocked = "));
                assertFalse(FunnelTracker.report().contains(".delivered = "));
            });
            assertTrue(FunnelTracker.report().contains(".delivered = "));
            byte[] original = report.readBytes();
            Core.settings.put(FunnelTracker.preference, false);
            FunnelTracker.open();
            Events.fire(FunnelEvent.expedition);
            FunnelTracker.open();
            assertArrayEquals(original, report.readBytes());
        }finally{
            orbital.Vars.dataDirectory = previous;
            Core.settings.put(FunnelTracker.preference, enabled);
            FunnelTracker.open();
        }
    }

    private List<Number> sequence(){
        Rules previous = state.rules;
        var sector = Planets.qatia.getStartSector();
        var info = sector.info;
        try{
            state.rules = new Rules();
            state.rules.sector = sector;
            sector.info = new SectorInfo();
            world.resize(16, 16);
            world.beginMapLoad();
            world.tiles.fill();
            world.endMapLoad();
            world.tile(5, 5).setBlock(Blocks.coreShard, Team.sharded);
            world.tile(7, 5).setBlock(Blocks.conveyor, Team.sharded);
            var core = world.tile(5, 5).build;
            core.items.clear();
            core.handleStack(Items.copper, 1, null);
            assertFalse(FunnelTracker.report().contains(".automation = "));
            core.handleItem(world.tile(7, 5).build, Items.copper);
            assertEquals(2, core.items.get(Items.copper));
            return List.of(GlobalInventory.items().total, BuildingLevels.upgradeCost(Blocks.duo, 2)[0].amount,
                BuildingLevels.evolutionDuration(2), Planets.gier.unlocked() ? 1 : 0, core.items.get(Items.copper));
        }finally{
            state.rules = previous;
            sector.info = info;
        }
    }
}
