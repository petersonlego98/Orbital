import arc.struct.ObjectSet;
import orbital.content.Blocks;
import orbital.game.*;
import orbital.gen.*;
import orbital.world.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;

/** Verifies the coreless 8x8 battle-royale sector: eight team regions and combat-AI rules. */
class BattleRoyaleModeTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void playerCountIsConfigurableFromOneToEight(){
        try{
            for(int count = 1; count <= 8; count++){
                BattleRoyaleMode.setPlayers(count);
                assertEquals(count, BattleRoyaleMode.teams().length, "the number is players, not teams");
                assertEquals(1, BattleRoyaleMode.squadSize, "one hull per player");
                assertTrue(BattleRoyaleMode.regionColumns * BattleRoyaleMode.regionRows >= count);
            }
        }finally{
            BattleRoyaleMode.setPlayers(8);
        }
    }

    @Test
    void sectorShrinksWithPlayerCountButEachPocketKeepsItsSize(){
        try{
            int soloWidth = 0, soloHeight = 0;
            for(int count = 1; count <= 8; count++){
                BattleRoyaleMode.setPlayers(count);
                assertEquals(BattleRoyaleMode.regionColumns * BattleRoyaleMode.pocketWidth,
                    BattleRoyaleMode.mapWidth(), "sector width must follow the region layout");
                assertEquals(BattleRoyaleMode.regionRows * BattleRoyaleMode.pocketHeight,
                    BattleRoyaleMode.mapHeight(), "sector height must follow the region layout");

                float[] first = BattleRoyaleMode.regionCenter(0);
                if(BattleRoyaleMode.regionColumns > 1){
                    float[] next = BattleRoyaleMode.regionCenter(1);
                    assertEquals(BattleRoyaleMode.pocketWidth * tilesize, next[0] - first[0],
                        "neighbouring pockets keep the same width");
                }
                if(BattleRoyaleMode.regionRows > 1){
                    float[] below = BattleRoyaleMode.regionCenter(BattleRoyaleMode.regionColumns);
                    assertEquals(BattleRoyaleMode.pocketHeight * tilesize, below[1] - first[1],
                        "neighbouring pockets keep the same height");
                }
                if(count == 1){
                    soloWidth = BattleRoyaleMode.mapWidth();
                    soloHeight = BattleRoyaleMode.mapHeight();
                }
            }
            assertEquals(BattleRoyaleMode.pocketWidth, soloWidth);
            assertEquals(BattleRoyaleMode.pocketHeight, soloHeight);
            assertTrue(soloWidth < 512 && soloHeight < 512,
                "a solo match must not load the full 8-player arena");
        }finally{
            BattleRoyaleMode.setPlayers(8);
        }
    }

    @Test
    void preSetupFollowsTheSameClosePatternAsTheOtherMenus() throws Exception{
        File src = source("core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java");
        assumeTrue(src != null, "pre-setup source not reachable from this working directory");
        String text = java.nio.file.Files.readString(src.toPath());

        assertTrue(text.contains("header.button(Icon.cancel"), "close stays in the header");
        assertTrue(text.contains("addCloseListener()"), "Escape/back closes the dialog");
        assertTrue(text.contains("BattleRoyaleMode.setPlayers(players)"), "the chosen count is applied");
        assertTrue(text.contains("i <= 8"), "the selector offers 1x1 through 8x8");
    }

    @Test
    void multiplayerNameAndPlayerKeysExistInTheBundles() throws Exception{
        String[][] files = {
            {"bundles/bundle.properties", "Battle Royale Multiplayer", "Players"},
            {"bundles/bundle_pt_BR.properties", "Batalha Real", "Jogadores"},
            {"bundles/bundle_pt_PT.properties", "Batalha Real", "Jogadores"}
        };
        for(String[] entry : files){
            String content = java.nio.file.Files.readString(java.nio.file.Path.of(entry[0]));
            assertTrue(content.contains("mode.battleRoyale.name = " + entry[1]), "missing mode name in " + entry[0]);
            assertTrue(content.contains("mode.battleRoyale.setup.players = " + entry[2]),
                "missing player selector label in " + entry[0]);
        }
    }

    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }

    @Test
    void mapHasEightTeamRegionsAndNoCores(){
        assertEquals(8, BattleRoyaleMode.grid);
        assertEquals(8, BattleRoyaleMode.teams().length);
        assertEquals(64, BattleRoyaleMode.grid * BattleRoyaleMode.grid);
        assertEquals(512, BattleRoyaleMode.mapWidth());
        assertEquals(512, BattleRoyaleMode.mapHeight());
        assertEquals(8, BattleRoyaleMode.regionColumns * BattleRoyaleMode.regionRows);

        Tiles tiles = new Tiles(BattleRoyaleMode.mapWidth(), BattleRoyaleMode.mapHeight());
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        BattleRoyaleMode.generate(tiles);
        world.endMapLoad();

        int cores = 0, scars = 0, rubble = 0;
        for(Tile t : tiles){
            if(t.build != null && t.build.block == Blocks.coreShard
                && t.build.tileX() == t.x && t.build.tileY() == t.y){
                cores++;
            }
            if(t.floor() == Blocks.craters.asFloor() || t.floor() == Blocks.charr.asFloor()
                || t.floor() == Blocks.metalFloorDamaged.asFloor()) scars++;
            if(t.block() == Blocks.boulder) rubble++;
        }
        assertEquals(0, cores, "the battle-royale map must not contain cores");
        assertTrue(scars > tiles.width * tiles.height / 4, "the sector must read as a battlefield");
        assertTrue(rubble > 0, "the arena needs rubble left by the fighting");

        ObjectSet<String> regions = new ObjectSet<>();
        for(int i = 0; i < BattleRoyaleMode.teams().length; i++){
            float[] centre = BattleRoyaleMode.regionCenter(i);
            assertTrue(centre[0] > 0f && centre[0] < BattleRoyaleMode.mapWidth() * tilesize);
            assertTrue(centre[1] > 0f && centre[1] < BattleRoyaleMode.mapHeight() * tilesize);
            Tile spawn = tiles.getn((int)centre[0] / tilesize, (int)centre[1] / tilesize);
            assertNotEquals(Blocks.boulder, spawn.block(), "spawn pockets must stay clear");
            regions.add((int)centre[0] + ":" + (int)centre[1]);
        }
        assertEquals(8, regions.size, "each team must have its own spawn region");
    }

    @Test
    void multiplayerRulesGiveEightHumanTeams(){
        Rules rules = Gamemode.battleRoyale.apply(new Rules());
        BattleRoyaleMode.applyRules(rules, false);

        assertTrue(rules.pvp, "multiplayer must disable AI-controlled teams");
        assertTrue(rules.attackMode, "attack mode keeps non-default teams flagged as AI");
        assertFalse(rules.canGameOver, "the vanilla core-based victory check must stay off");
        assertTrue(rules.disableUnitCap, "squads need a cap because there are no cores");
        assertFalse(rules.possessionAllowed, "multiplayer pilots must not possess other hulls");
        for(Team team : BattleRoyaleMode.teams()){
            assertFalse(rules.teams.get(team).rtsAi, team + " must be human-controlled");
            assertFalse(rules.teams.get(team).infiniteResources, team + " must not get free resources");
        }
    }

    @Test
    void rulesConfigureCombatAiAndUnitVictory(){
        Rules rules = Gamemode.battleRoyale.apply(new Rules());

        assertEquals(BattleRoyaleMode.rulesName, rules.modeName);
        assertTrue(rules.attackMode, "attack mode keeps non-default teams AI-controlled");
        assertFalse(rules.waves);
        assertFalse(rules.pvp, "pvp must stay off so the combat AI keeps working");
        assertEquals(Team.sharded, rules.defaultTeam);
        assertFalse(rules.canGameOver, "victory is decided by living units in BattleRoyaleMode");
        assertTrue(rules.disableUnitCap, "there is no core to raise the unit cap");
        assertFalse(rules.possessionAllowed, "no pilot may take over another hull in 8x8");

        //AI squads use the built-in combat controller, which attacks units without buildings.
        for(Team team : BattleRoyaleMode.teams()){
            assertFalse(rules.teams.get(team).rtsAi, team + " must use the combat controller");
            assertFalse(rules.teams.get(team).aiCoreSpawn, "there are no cores to spawn from");
        }
    }
}
