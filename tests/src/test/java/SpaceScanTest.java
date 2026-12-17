import arc.struct.*;
import arc.util.io.*;
import orbital.content.*;
import orbital.ctype.*;
import orbital.game.*;
import orbital.maps.generators.QuatiaSectorGenerator;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.logic.*;
import org.junit.jupiter.api.*;

import java.io.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** The micro-processor's space scan reveals a real sector with data read from the game. */
class SpaceScanTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void hopsFollowSectorAdjacency(){
        Sector origin = Planets.qatia.sectors.first();
        int[] hops = SpaceScan.hops(origin);
        assertEquals(0, hops[origin.id]);
        for(Sector near : origin.near().copy()) assertEquals(1, hops[near.id]);
        for(int value : hops) assertTrue(value >= 0, "Quatia's sector grid is connected");
    }

    @Test
    void scansRotateThroughTheNearestUncapturedSectors(){
        Sector origin = Planets.qatia.sectors.first();
        Seq<Sector> candidates = SpaceScan.candidates(origin);
        assertFalse(candidates.isEmpty());
        assertTrue(candidates.size <= SpaceScan.nearestPool);

        int[] hops = SpaceScan.hops(origin);
        int last = 0;
        for(Sector sector : candidates){
            assertNotSame(origin, sector, "never the sector you are in");
            assertFalse(sector.hasBase(), "never a captured sector");
            assertTrue(hops[sector.id] >= last, "closest first");
            last = hops[sector.id];
        }

        assertEquals(candidates.get(0).id, SpaceScan.pickTarget(origin, 0));
        assertEquals(SpaceScan.pickTarget(origin, 0), SpaceScan.pickTarget(origin, candidates.size), "repeated scans cycle");
        if(candidates.size > 1){
            assertNotEquals(SpaceScan.pickTarget(origin, 0), SpaceScan.pickTarget(origin, 1), "a repeated scan shows another sector");
        }
    }

    @Test
    void quatiaResourcesMatchTheRealGenerator(){
        Sector sector = Planets.qatia.sectors.find(s -> s.preset == null && s.id != Planets.qatia.startSector && s.squadSeed < 0);
        assertNotNull(sector);

        Seq<UnlockableContent> scanned = SpaceScan.generateQuatia(sector, false);
        assertEquals(scanned, SpaceScan.generateQuatia(sector, false), "the generator is deterministic per sector");

        //what landing there really produces (the test world has no darkness)
        var previous = state.rules;
        try{
            logic.reset();
            state.rules.sector = sector;
            int size = QuatiaSectorGenerator.size;
            world.loadGenerator(size, size, tiles -> new QuatiaSectorGenerator(sector).generate(tiles, new WorldParams()));
            ObjectSet<UnlockableContent> real = new ObjectSet<>();
            for(Tile tile : world.tiles){
                if(tile.block().isStatic()) continue;
                if(tile.floor().itemDrop != null) real.add(tile.floor().itemDrop);
                if(tile.overlay().itemDrop != null) real.add(tile.overlay().itemDrop);
                if(tile.floor().liquidDrop != null) real.add(tile.floor().liquidDrop);
            }
            assertFalse(scanned.isEmpty());
            assertEquals(real.size, scanned.size, "scan " + scanned + " vs landing " + real.toSeq());
            for(UnlockableContent content : scanned) assertTrue(real.contains(content), content + " is not really there");

            //the darkness cut only ever removes entries
            for(UnlockableContent content : SpaceScan.generateQuatia(sector, true)) assertTrue(real.contains(content));
        }finally{
            logic.reset();
            state.rules = previous;
        }
    }

    @Test
    void finishedScanIsRealAndSurvivesASave() throws Exception{
        var previous = state.rules;
        try{
            state.rules = new Rules();
            Sector origin = Planets.qatia.sectors.first();
            state.rules.sector = origin;

            LogicBlock.LogicBuild build = (LogicBlock.LogicBuild)Blocks.microProcessor.newBuilding().create(Blocks.microProcessor, state.rules.defaultTeam);
            build.scanStartMillis = System.currentTimeMillis() - LogicBlock.scanDurationMillis - 1000L;
            build.finishScanIfDone();

            assertTrue(build.scanDone());
            assertEquals(SpaceScan.pickTarget(origin, 0), build.scanTargetSectorId);
            assertEquals(1, build.scanCount);
            assertEquals("", build.scanTargetPlayer, "alone: no invented player");
            String report = SpaceScan.report(build.scanTargetSectorId, build.scanTargetPlayer);
            //the test bundle has no strings, so check which report lines were produced
            assertFalse(report.contains("scan.result.notarget"), report);
            assertTrue(report.contains("scan.result.sector") && report.contains("scan.result.distance") && report.contains("scan.result.resources"), report);
            assertFalse(report.contains("scan.result.resources.unknown"), "Quatia resources are computed: " + report);

            //no logic monitor in this world: a new scan does not start and the result stays
            int first = build.scanTargetSectorId;
            build.startScan();
            assertTrue(build.scanDone());
            assertEquals(first, build.scanTargetSectorId);

            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            build.write(new Writes(new DataOutputStream(bytes)));
            LogicBlock.LogicBuild loaded = (LogicBlock.LogicBuild)Blocks.microProcessor.newBuilding().create(Blocks.microProcessor, state.rules.defaultTeam);
            loaded.read(new Reads(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))), build.version());
            assertEquals(first, loaded.scanTargetSectorId);
            assertEquals(1, loaded.scanCount);
            assertEquals(build.scanStartMillis, loaded.scanStartMillis);
        }finally{
            state.rules = previous;
        }
    }
}
