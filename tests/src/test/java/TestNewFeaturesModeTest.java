import arc.Core;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.Sounds;
import orbital.ui.Friends;
import orbital.world.blocks.logic.LogicBlock;
import orbital.world.blocks.logic.LogicDisplay;
import orbital.ui.dialogs.TestFeaturesCatalogDialog;
import orbital.world.*;
import org.junit.jupiter.api.*;

import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies that the isolated feature-test mode cannot leak into the regular gamemodes. */
public class TestNewFeaturesModeTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void modeIsHiddenAndDoesNotShiftExistingOrdinals(){
        assertTrue(Gamemode.testFeatures.hidden);
        //Gamemode ordinals are serialized in network data; existing modes must keep their slots.
        assertEquals(5, Gamemode.testFeatures.ordinal());
        assertEquals(6, Gamemode.battleRoyale.ordinal());
        assertEquals(0, Gamemode.survival.ordinal());
        assertEquals(1, Gamemode.sandbox.ordinal());
        assertEquals(2, Gamemode.attack.ordinal());
        assertEquals(3, Gamemode.pvp.ordinal());
        assertEquals(4, Gamemode.editor.ordinal());
    }

    @Test
    void musicPlayerIsExclusiveToTheLargeMonitor(){
        assertTrue(((LogicDisplay)Blocks.largeLogicDisplay).musicPlayer, "the large logic display carries the music player");
        assertFalse(((LogicDisplay)Blocks.logicDisplay).musicPlayer, "the small logic display must not carry the music player");
        assertFalse(((LogicDisplay)Blocks.tileLogicDisplay).musicPlayer, "the tile logic display must not carry the music player");
    }

    @Test
    void rulesUseFiniteResourcesAndKeepTheUnitCap(){
        Rules rules = Gamemode.testFeatures.apply(new Rules());

        assertEquals(TestNewFeaturesMode.rulesName, rules.modeName);
        assertEquals(Gamemode.testFeatures, rules.mode());
        assertFalse(rules.waves);
        assertFalse(rules.waveTimer);
        assertFalse(rules.infiniteResources, "the test loadout must be spent, not refilled for free");
        assertFalse(rules.isInfiniteResources(Team.sharded));
        assertEquals(1f, rules.unitCostMultiplier, 0.0001f);
        assertEquals(1f, rules.buildCostMultiplier, 0.0001f);
        assertFalse(rules.disableUnitCap);
    }

    @Test
    void showcaseBuildingsCostNothingWithoutBecomingSandbox(){
        Rules rules = Gamemode.testFeatures.apply(new Rules());
        TestNewFeaturesMode.applyFreeBuild(rules);

        assertTrue(rules.isInfiniteResources(rules.defaultTeam), "player constructions must be free");
        assertFalse(rules.infiniteResources, "the global sandbox flag must stay off");
        assertEquals(Gamemode.testFeatures, rules.mode(), "the mode must not change to sandbox");
    }

    @Test
    void otherModesDoNotReportTestMode(){
        assertNotEquals(Gamemode.testFeatures, new Rules().mode());
        assertNotEquals(Gamemode.testFeatures, Gamemode.sandbox.apply(new Rules()).mode());
        assertNotEquals(Gamemode.testFeatures, Gamemode.editor.apply(new Rules()).mode());
    }

    @Test
    void aerialCatalogOnlyContainsVisibleFlyingUnits(){
        var types = TestNewFeaturesMode.aerialTypes();
        assertFalse(types.isEmpty());
        for(var type : types){
            assertTrue(type.flying);
            //the only hidden exception is the terminus boss, listed for showcase testing
            assertTrue(!type.isHidden() || type == UnitTypes.terminusBroodmother, type.name + " is hidden but listed");
        }
    }

    @Test
    void sectorHasFourIsolatedPlayerZones(){
        assertEquals(256, TestNewFeaturesMode.mapSize,
            "the test sector must be the purpose-built 4-player size");

        Team[] teams = TestNewFeaturesMode.sectorTeams();
        arc.math.geom.Point2[] cells = TestNewFeaturesMode.sectorCoreCells();
        assertEquals(4, teams.length, "one zone per player");
        assertEquals(4, cells.length);

        //Every player owns a distinct team, so cores and resources cannot be shared.
        Set<Team> unique = new HashSet<>();
        for(Team team : teams) unique.add(team);
        assertEquals(4, unique.size(), "each player must have its own team");

        //The four cores sit at the centers of a 2x2 grid of 128-tile quadrants.
        int[] expectedX = {64, 192, 64, 192};
        int[] expectedY = {64, 64, 192, 192};
        for(int i = 0; i < cells.length; i++){
            assertEquals(expectedX[i], cells[i].x, "wrong core X for player " + i);
            assertEquals(expectedY[i], cells[i].y, "wrong core Y for player " + i);
        }
    }

    @Test
    void generatedSectorHasFourCoresWithSeparateTeamsAndOwnedOre(){
        Tiles tiles = new Tiles(256, 256);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();
        TestNewFeaturesMode.generateFourPlayerSector(tiles);
        world.endMapLoad();

        arc.math.geom.Point2[] cells = TestNewFeaturesMode.sectorCoreCells();
        Team[] teams = TestNewFeaturesMode.sectorTeams();
        for(int i = 0; i < cells.length; i++){
            Tile coreTile = tiles.getn(cells[i].x, cells[i].y);
            assertEquals(Blocks.coreShard, coreTile.block(), "player " + i + " must own a core");
            assertEquals(teams[i], coreTile.team(), "core " + i + " must be on its own team");
        }

        //Each quadrant has its own coal deposit within mining range of its core.
        for(int i = 0; i < cells.length; i++){
            int cx = cells[i].x, cy = cells[i].y;
            boolean hasCoal = false;
            for(int y = cy - 40; y <= cy + 40 && !hasCoal; y++){
                for(int x = cx - 40; x <= cx + 40; x++){
                    if(!tiles.in(x, y)) continue;
                    Tile t = tiles.getn(x, y);
                    if(t.drop() == Items.coal){ hasCoal = true; break; }
                }
            }
            assertTrue(hasCoal, "quadrant " + i + " must contain its own mineable coal");
        }

        //the space-scan example sits by the player core, already receiving
        var micro = world.tile(68, 66).build;
        assertNotNull(micro, "scan example micro-processor is missing");
        assertEquals(Blocks.microProcessor, micro.block);
        assertTrue(((LogicBlock.LogicBuild)micro).scanStartMillis > 0, "scan example must start already scanning");
        assertEquals(Blocks.logicDisplay, world.tile(71, 66).build.block, "scan example logic monitor is missing");

        //The terrain is natural, not a flat green plane: several distinct floors and liquids.
        Set<Block> floors = new HashSet<>();
        boolean hasLiquid = false;
        for(Tile t : tiles){
            floors.add(t.floor());
            if(t.floor().isLiquid) hasLiquid = true;
        }
        assertTrue(floors.size() >= 4, "sector must have varied natural biomes, got " + floors.size());
        assertTrue(hasLiquid, "sector must contain natural water bodies for pumps");
    }

    @Test
    void fixedCameraControlStartsCleanAndToggles(){
        orbital.input.FixedCameraControl.clear();
        assertFalse(orbital.input.FixedCameraControl.awaitingDestination());
        assertNull(orbital.input.FixedCameraControl.selected());

        boolean was = orbital.input.FixedCameraControl.enabled();
        orbital.input.FixedCameraControl.toggle();
        assertEquals(!was, orbital.input.FixedCameraControl.enabled(),
            "toggle must flip the persisted fixed-camera preference");
        //restore
        orbital.input.FixedCameraControl.toggle();
        assertEquals(was, orbital.input.FixedCameraControl.enabled());
        orbital.input.FixedCameraControl.clear();
    }

    @Test
    void aerialCatalogIncludesZenith(){
        assertTrue(UnitTypes.zenith.flying, "Zenith must be an aerial unit");
        assertFalse(UnitTypes.zenith.isHidden(), "Zenith must not be hidden");
        assertTrue(TestNewFeaturesMode.aerialTypes().contains(UnitTypes.zenith),
            "Zenith is missing from the tablet unit catalogue");
        assertTrue(TestNewFeaturesMode.aerialTypes().contains(UnitTypes.terminusBroodmother),
            "the terminus boss is missing from the tablet unit catalogue");
        //3 copied eclipse weapons + 2 claw lances + 2 pod missile racks
        assertTrue(UnitTypes.terminusBroodmother.weapons.size >= 7,
            "the terminus boss must carry its custom donor weapons, got " + UnitTypes.terminusBroodmother.weapons.size);
        assertTrue(UnitTypes.terminusBroodmother.weapons.contains(w -> w.bullet != null && w.bullet.lifetime == 160f && w.reload == 155f),
            "the boss lances must keep the vela firing time (160-tick beam, 155 reload)");
        assertTrue(UnitTypes.terminusBroodmother.weapons.contains(w -> w.bullet != null && w.bullet.splashDamage >= 100f),
            "the boss flak shells must carry the exaggerated splash");
        assertTrue(UnitTypes.terminusBroodmother.weapons.contains(w -> w.bullet != null && w.bullet.hitShake >= 10f && w.bullet.hitVibrate > 0f && w.bullet.hitSound == Sounds.bossBoom),
            "the boss shells must kick the screen, buzz the phone and boom on impact");
        assertFalse(TestNewFeaturesMode.takeControl(null), "taking control of nothing must fail");
        TestNewFeaturesMode.testShoot = true;
        assertTrue(TestNewFeaturesMode.testShoot, "the shoot toggle must latch on");
        TestNewFeaturesMode.testShoot = false;

        //space scan timing: 30 real minutes, signal boost caps the rest at 60s
        long start = 1_000_000L, half = start + LogicBlock.scanDurationMillis / 2;
        assertEquals(0f, LogicBlock.scanProgress(0, 0, half), 0.001f);
        assertEquals(0f, LogicBlock.scanProgress(start, 0, start), 0.001f);
        assertEquals(0.5f, LogicBlock.scanProgress(start, 0, half), 0.01f);
        assertEquals(1f, LogicBlock.scanProgress(start, 0, start + LogicBlock.scanDurationMillis), 0.001f);
        long boostAt = start + LogicBlock.scanDurationMillis - 120_000L;
        assertEquals(1f, LogicBlock.scanProgress(start, boostAt, boostAt + LogicBlock.scanBoostMillis), 0.001f);
        assertTrue(LogicBlock.scanProgress(start, boostAt, boostAt + 30_000L) < 1f, "boost must not finish instantly");

        //target: first connected other player wins; alone means nobody
        assertEquals("amigo", LogicBlock.pickScanTargetPlayer(java.util.List.of("eu", "amigo", "outro"), "eu"));
        assertEquals("", LogicBlock.pickScanTargetPlayer(java.util.List.of("eu"), "eu"));
        assertEquals("", LogicBlock.pickScanTargetPlayer(java.util.List.of(), "eu"));

        //monitor status color: green with players online, blue when alone
        assertSame(LogicDisplay.scanGreen, LogicDisplay.onlineStatusColor(2));
        assertSame(LogicDisplay.scanOfflineBlue, LogicDisplay.onlineStatusColor(0));

        //Two slots per level of the highest-level micro-processor.
        assertEquals(2, Friends.slotsFor(0));
        assertEquals(2, Friends.slotsFor(1));
        assertEquals(6, Friends.slotsFor(3));
        var friendList = new arc.struct.Seq<Friends.Friend>();
        friendList.add(new Friends.Friend("Ana"));
        friendList.add(new Friends.Friend("bruno"));
        var connected = new arc.struct.Seq<String>();
        connected.add("eu");
        connected.add("BRUNO");
        connected.add("carlos");
        assertTrue(Friends.isOnline("bruno", connected));
        assertFalse(Friends.isOnline("ana", connected));
        assertEquals(1, Friends.onlineCount(friendList, connected, new String[0]));
        assertTrue(Friends.canAdd(friendList, Friends.slotsFor(2)));
        assertFalse(Friends.canAdd(friendList, Friends.slotsFor(1)));
        //a captured PUID in the current lobby counts as online even without a name match here
        var puidFriend = new Friends.Friend("puid-ana", "Ana");
        assertTrue(Friends.isOnline(puidFriend, connected, new String[]{"puid-ana"}));
        assertFalse(Friends.isOnline(puidFriend, connected, new String[]{"puid-outro"}));
        //once a PUID is linked the name alone proves nothing: a namesake in the match does not count
        var puidBruno = new Friends.Friend("puid-bruno", "bruno");
        assertFalse(Friends.isOnline(puidBruno, connected, new String[0]));
        assertTrue(Friends.isOnline(puidBruno, connected, new String[]{"puid-bruno"}));

        //favorite survives a save/load round-trip
        //the list now also lives in friends.txt, which outlives a test run: start from an empty one
        Friends.clear();
        var favFriend = new Friends.Friend("FavAmigo");
        favFriend.favorite = true;
        var favList = new arc.struct.Seq<Friends.Friend>();
        favList.add(favFriend);
        Friends.save(favList);
        assertTrue(Friends.load().contains(f -> f.name.equals("FavAmigo") && f.favorite), "favorite flag must persist");

        //cloud merge unions by name/PUID and keeps the freshest last-seen
        var remote = new arc.struct.Seq<Friends.Friend>();
        var remoteAna = new Friends.Friend("puid-ana", "ana");
        remoteAna.lastSeenMillis = 123456L;
        remote.add(remoteAna);
        remote.add(new Friends.Friend("carlos"));
        Friends.mergeRemote(remote);
        var merged = Friends.load();
        assertTrue(Friends.containsIgnoreCase(merged, "carlos"), "merge must add the remote-only friend");
        assertTrue(merged.contains(f -> f.name.equalsIgnoreCase("ana") && f.puid.equals("puid-ana") && f.lastSeenMillis == 123456L),
            "merge must fill PUID and last-seen on the matched friend");

        //voice/chat packets are peeled off by magic; plain game bytes are left untouched
        var chatPacket = java.nio.ByteBuffer.wrap(concatBytes(orbital.net.FriendsChat.magic, "oi".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertTrue(orbital.net.FriendsChat.tryReceive("puid-ana", chatPacket));
        assertEquals(1, orbital.net.FriendsChat.history("puid-ana").size);
        var voicePacket = java.nio.ByteBuffer.wrap(concatBytes(orbital.net.VoiceChat.magic, new byte[]{1, 2, 3}));
        assertTrue(orbital.net.VoiceChat.tryReceive("puid-ana", voicePacket));
        var gamePacket = java.nio.ByteBuffer.wrap(new byte[]{9, 9, 9, 9, 9, 9, 9, 9, 9});
        assertFalse(orbital.net.FriendsChat.tryReceive("puid-ana", gamePacket));

        //emoji display: known emoji become shortcodes, plain text is untouched
        assertEquals("oi :fire:!", Friends.displayText("oi 🔥!"));
        //the atlas segmenter splits emoji codepoints out for pictographic drawing
        var segments = orbital.ui.EmojiAtlas.segment("oi 🔥!");
        assertEquals(3, segments.size);
        assertEquals("oi ", segments.get(0));
        assertEquals(0x1F525, segments.get(1));
        assertEquals("!", segments.get(2));
        assertEquals(":heart:", Friends.displayText("❤️"));
        assertEquals("sem emoji", Friends.displayText("sem emoji"));
        assertEquals(0, gamePacket.position(), "non-chat packets must not be consumed");

        //chat history persists locally only: reload from settings, export to a text file
        orbital.net.FriendsChat.addHistory("puid-ana", "linha salva 🔥");
        orbital.net.FriendsChat.flush();
        orbital.net.FriendsChat.clearMemory();
        assertTrue(orbital.net.FriendsChat.history("puid-ana").contains(m -> m.text.equals("linha salva 🔥")), "history must reload from local settings");
        var exported = orbital.net.FriendsChat.export("puid-ana", "Ana");
        assertNotNull(exported);
        assertTrue(exported.file().isFile(), "export must create the text file");
        orbital.net.FriendsChat.clear();

        //v2 packets: text with reply link, reactions tally once per sender
        var textPacket = orbital.net.FriendsChat.textPacket(77, 42, "oi react");
        assertTrue(orbital.net.FriendsChat.tryReceive("puid-ana", java.nio.ByteBuffer.wrap(textPacket)));
        var received = orbital.net.FriendsChat.history("puid-ana");
        assertEquals(1, received.size);
        assertEquals(77, received.get(0).id);
        assertEquals(42, received.get(0).replyTo);
        var reactPacket = orbital.net.FriendsChat.reactionPacket(77, 1, true);
        assertTrue(orbital.net.FriendsChat.tryReceive("puid-ana", java.nio.ByteBuffer.wrap(reactPacket)));
        assertTrue(orbital.net.FriendsChat.tryReceive("puid-ana", java.nio.ByteBuffer.wrap(reactPacket)));
        assertEquals(1, received.get(0).reactionCounts[1]);
        assertEquals(1, orbital.net.FriendsChat.totalUnread());
        orbital.net.FriendsChat.clear();

        //offline queue: message waits pending locally, survives a reload, flush cannot deliver without a route
        var queuedFriend = new Friends.Friend("Fora");
        var queued = orbital.net.FriendsChat.queueMessage(Friends.convKey(queuedFriend), "te mando depois", 0);
        assertTrue(queued.pending);
        assertEquals(1, orbital.net.FriendsChat.pendingCount());
        orbital.net.FriendsChat.flush();
        orbital.net.FriendsChat.saveNow();
        orbital.net.FriendsChat.clearMemory();
        var reloaded = orbital.net.FriendsChat.history(Friends.convKey(queuedFriend));
        assertEquals(1, reloaded.size);
        assertTrue(reloaded.get(0).pending, "queued message must stay pending while offline");
        assertEquals("te mando depois", reloaded.get(0).text);
        orbital.net.FriendsChat.clear();
    }

    private static byte[] concatBytes(byte[] a, byte[] b){
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    @Test
    void everyAerialUnitCanBuild(){
        for(var type : content.units()){
            if(!type.flying) continue;
            assertTrue(type.buildSpeed > 0f, type.name + " is an aerial unit and must be able to build");
        }
    }

    @Test
    void enemyStructureCatalogOnlyHasStructures(){
        var blocks = EnemyBuildTool.enemyBlocks();
        assertFalse(blocks.isEmpty());
        for(var block : blocks){
            assertFalse(block.isFloor(), block.name + " is a floor, not a structure");
            assertFalse(block.isAir(), block.name + " is air");
            assertNotEquals(Blocks.cliff, block);
            assertFalse(block.localizedName.isEmpty());
        }
    }

    @Test
    void enemyStructureCatalogCoversEveryBuildableStructure(){
        var blocks = EnemyBuildTool.enemyBlocks();
        for(var block : content.blocks()){
            boolean eligible = block.canBeBuilt()
                && block.placeablePlayer
                && !block.moduleOnly
                && !block.isAir() && !block.isFloor() && block != Blocks.cliff;
            assertEquals(eligible, blocks.contains(block),
                "buildable structure " + block.name + " does not match the catalogue filter");
        }
    }

    @Test
    void enemyTeamsNeverContainThePlayerTeam(){
        var teams = EnemyBuildTool.enemyTeams();
        assertFalse(teams.isEmpty());
        for(var team : teams){
            assertNotEquals(Team.derelict, team);
            if(player != null && !player.dead()){
                assertNotEquals(player.team(), team, "the player's own team is not an enemy");
            }
        }
    }

    @Test
    void enemyStructuresCanBePlacedAnywhereOnTheMap(){
        createFlatMap(12, 12);

        Rules previous = state.rules;
        state.rules = Gamemode.testFeatures.apply(new Rules());
        try{
            assertTrue(TestNewFeaturesMode.active());

            //far away from the player core: a normal build would refuse this, the tool does not
            assertTrue(EnemyBuildTool.placeEnemyBuilding(Blocks.duo, Team.crux, 2, 2, 0, null));
            assertEquals(Team.crux, world.tile(2, 2).team());
            assertEquals(Blocks.duo, world.tile(2, 2).block());

            //another team can take the same spot over
            assertTrue(EnemyBuildTool.placeEnemyBuilding(Blocks.scatter, Team.malis, 2, 2, 0, null));
            assertEquals(Team.malis, world.tile(2, 2).team());
            assertEquals(Blocks.scatter, world.tile(2, 2).block());

            //a multiblock near an edge is pulled back into the map instead of failing
            assertTrue(EnemyBuildTool.placeEnemyBuilding(Blocks.ripple, Team.green, 11, 11, 0, null));
            assertEquals(Blocks.ripple, world.tile(10, 10).block());
            assertEquals(Team.green, world.tile(9, 9).team());
            assertEquals(world.tile(10, 10).build, world.tile(9, 9).build);

            //out of bounds is still a no-op
            assertFalse(EnemyBuildTool.placeEnemyBuilding(Blocks.duo, Team.crux, -5, -5, 0, null));

            //removal and bulk clearing
            assertTrue(EnemyBuildTool.placeEnemyBuilding(Blocks.duo, Team.crux, 6, 6, 0, null));
            assertTrue(EnemyBuildTool.removeEnemyBuilding(2, 2));
            assertEquals(Blocks.air, world.tile(2, 2).block());
            assertFalse(EnemyBuildTool.removeEnemyBuilding(2, 2));
            assertEquals(1, EnemyBuildTool.clearEnemyBuildings(Team.crux));
            assertEquals(Blocks.air, world.tile(6, 6).block());
            assertEquals(0, EnemyBuildTool.clearEnemyBuildings(Team.crux));
            assertEquals(Team.green, world.tile(10, 10).team());
        }finally{
            state.rules = previous;
        }

        assertFalse(TestNewFeaturesMode.active(), "the rules must be restored so other modes are unaffected");
    }

    @Test
    void enemyToolIsOnlyArmedInTestModeAndWhenEnabled(){
        Rules previous = state.rules;
        boolean previousSetting = Core.settings.getBool(EnemyBuildTool.enemyBuildMenuKey, false);
        try{
            state.rules = Gamemode.testFeatures.apply(new Rules());
            EnemyBuildTool.enemyBlock = Blocks.duo;

            //the tools stay hidden until the player enables them in settings
            Core.settings.put(EnemyBuildTool.enemyBuildMenuKey, false);
            assertFalse(EnemyBuildTool.enemyToolArmed());

            Core.settings.put(EnemyBuildTool.enemyBuildMenuKey, true);
            assertTrue(EnemyBuildTool.enemyToolArmed());

            state.rules = Gamemode.sandbox.apply(new Rules());
            assertFalse(EnemyBuildTool.enemyToolArmed(), "the tools never leave the test mode");

            state.rules = Gamemode.testFeatures.apply(new Rules());
            EnemyBuildTool.enemyBlock = null;
            EnemyBuildTool.enemyRemoving = true;
            assertTrue(EnemyBuildTool.enemyToolArmed());
        }finally{
            state.rules = previous;
            EnemyBuildTool.enemyBlock = null;
            EnemyBuildTool.enemyRemoving = false;
            Core.settings.put(EnemyBuildTool.enemyBuildMenuKey, previousSetting);
        }
    }

    @Test
    void resourceLoadoutCoversBothPlanetsWithoutHiddenItems(){
        var loadout = TestNewFeaturesMode.resourceLoadout();
        assertFalse(loadout.isEmpty());

        for(var stack : loadout){
            assertTrue(stack.amount > 0, stack.item.name + " has a non-positive amount");
            assertFalse(stack.item.isHidden(), stack.item.name + " is hidden but was added to the loadout");
        }

        for(var item : Items.serpuloItems){
            if(!item.isHidden()){
                assertTrue(loadout.contains(stack -> stack.item == item), "missing Serpulo item " + item.name);
            }
        }
        for(var item : Items.erekirItems){
            if(!item.isHidden()){
                assertTrue(loadout.contains(stack -> stack.item == item), "missing Erekir item " + item.name);
            }
        }
    }

    @Test
    void airWaveGroupsOnlyContainFlyingUnits(){
        var groups = WaveSetup.airWaveGroups();
        assertFalse(groups.isEmpty());
        for(var group : groups){
            assertNotNull(group.type);
            assertTrue(group.type.flying, group.type.name + " is not an air unit");
        }

        //both planets' air fleets must be represented, otherwise the validation is incomplete
        assertTrue(groups.contains(group -> group.type instanceof orbital.type.unit.ErekirUnitType),
            "the Erekir air fleet is missing from the wave progression");
        assertTrue(groups.contains(group -> !(group.type instanceof orbital.type.unit.ErekirUnitType)),
            "the Serpulo air fleet is missing from the wave progression");
    }

    @Test
    void setupIntervalsArePositiveAndWavesStayDisabledUntilStarted(){
        assertTrue(WaveSetup.waveSpacing > 0f);
        assertEquals(0.55f, WaveSetup.waveDifficulty, 0.0001f);

        //beginWaves must refuse to run outside the test environment
        assertFalse(WaveSetup.beginWaves());
    }

    @Test
    void wavesNeverStartOnTheirOwn(){
        Rules rules = new Rules();
        WaveSetup.configureWaveRules(rules);

        assertTrue(rules.waves, "the wave groups must be ready");
        assertTrue(rules.waveSending, "the player still needs the manual wave button");
        assertFalse(rules.waveTimer, "the timer would send enemy groups without the player asking");
        assertEquals(WaveSetup.waveSpacing, rules.waveSpacing, 0.0001f);
    }

    /**
     * The shared catalogue grid has to stay clear of the vertical scrollbar at every Android
     * scale. Raw pixels are converted to ui units before the columns are calculated, otherwise
     * the tablet grid is counted in the wrong unit and the last icons slide under the scrollbar.
     */
    @Test
    void catalogGridStaysClearOfTheScrollbarAtEveryScale(){
        float[] desktop = TestFeaturesCatalogDialog.catalogGridLayout(800f, 52f, 24f);
        assertTrue((int)desktop[0] >= 1);
        assertTrue((int)desktop[0] * desktop[1] <= 800f - 24f + 0.01f,
            "the desktop grid must stay clear of the vertical scrollbar");

        //on mobile the ui is scaled up, so the same 24 raw pixels take fewer ui units
        float mobileScroll = 24f / 2.5f;
        float mobileWidth = 1200f / 2.5f;
        float[] mobile = TestFeaturesCatalogDialog.catalogGridLayout(mobileWidth, 56f, mobileScroll);
        assertTrue((int)mobile[0] * mobile[1] <= mobileWidth - mobileScroll + 0.01f,
            "the mobile grid must stay clear of the vertical scrollbar");

        //a narrow screen still gets one usable cell instead of an overflowing grid
        float[] narrow = TestFeaturesCatalogDialog.catalogGridLayout(80f, 56f, 12f);
        assertEquals(1, (int)narrow[0]);
        assertTrue(narrow[1] <= 80f - 12f + 0.01f);
    }

    @Test
    void catalogGrowsTheIconsOnWideScreens(){
        float[] wide = TestFeaturesCatalogDialog.catalogGridLayout(1900f, 84f, 24f);

        assertEquals(10, (int)wide[0], "wide panes keep at most ten columns");
        assertTrue(wide[1] > 84f, "the cells must grow past the preferred size instead of leaving empty space");
        assertTrue(wide[1] <= TestFeaturesCatalogDialog.maxCell + 0.01f, "cells must not grow beyond the readable maximum");
        assertTrue((int)wide[0] * wide[1] <= 1900f - 24f + 0.01f,
            "grown cells must still stay clear of the vertical scrollbar");
    }

    /**
     * The rotating ore layer is generated from the local date. The permanent layer must stay
     * byte-for-byte identical, and the same date must always reproduce the same deposits.
     */
    @Test
    void oreCatalogCoversEveryVisibleGroundAndWallDeposit(){
        Block[] ores = SandboxTerrain.oreBlocks();

        assertEquals(25, ores.length);
        for(Block ore : ores){
            assertTrue(ore.isOverlay(), ore.name + " is not an overlay");
            assertTrue(ore.inEditor, ore.name + " is not part of the visible world content");
            assertFalse(ore.synthetic(), ore.name + " is synthetic");
            assertNotNull(ore.itemDrop, ore.name + " has no item drop");
        }

        Block[] expected = {
            Blocks.oreCopper, Blocks.oreLead, Blocks.oreScrap, Blocks.oreCoal,
            Blocks.oreTitanium, Blocks.oreThorium, Blocks.oreCrystalThorium,
            Blocks.oreBeryllium, Blocks.oreTungsten,
            Blocks.oreGraphite, Blocks.oreSilicon, Blocks.oreMetaglass, Blocks.orePlastanium,
            Blocks.orePhaseFabric, Blocks.oreSurgeAlloy, Blocks.orePyratite, Blocks.oreBlastCompound,
            Blocks.oreOxide, Blocks.oreCarbide, Blocks.oreSporePod, Blocks.orePetronio,
            Blocks.wallOreThorium, Blocks.wallOreBeryllium, Blocks.wallOreGraphite, Blocks.wallOreTungsten
        };
        for(Block ore : expected){
            assertTrue(java.util.Arrays.asList(ores).contains(ore), "missing ore " + ore.name);
        }
    }

    @Test
    void dailyOreSeedUsesTheLocalCalendarDate(){
        Calendar calendar = Calendar.getInstance();
        int year = calendar.get(Calendar.YEAR);
        int month = calendar.get(Calendar.MONTH) + 1;
        int day = calendar.get(Calendar.DAY_OF_MONTH);

        int expected = year * 10000 + month * 100 + day;

        assertEquals(expected, SandboxTerrain.dailyOreSeed());
        assertEquals(expected, SandboxTerrain.dailyOreSeed(year, month, day));
        assertNotEquals(expected, year * 10000 + month * 100 + day + 1,
            "consecutive local dates must have different seeds");
    }

    @Test
    void fixedOreLayerIsDeterministic(){
        Tiles first = createOreTiles(96);
        Tiles second = createOreTiles(96);

        SandboxTerrain.placeFixedOreLayers(first);
        SandboxTerrain.placeFixedOreLayers(second);

        assertEquals(oreMap(first), oreMap(second));
    }

    @Test
    void dailyOreLayerIsDeterministicAndChangesWithTheDate(){
        Tiles first = createOreTiles(96);
        Tiles sameDay = createOreTiles(96);
        Tiles nextDay = createOreTiles(96);

        int firstSeed = SandboxTerrain.dailyOreSeed(2026, 11, 20);
        int nextSeed = SandboxTerrain.dailyOreSeed(2026, 11, 21);

        SandboxTerrain.placeDailyOreLayers(first, firstSeed);
        SandboxTerrain.placeDailyOreLayers(sameDay, firstSeed);
        SandboxTerrain.placeDailyOreLayers(nextDay, nextSeed);

        assertEquals(oreMap(first), oreMap(sameDay), "the same local date must reproduce the same deposits");
        assertNotEquals(oreMap(first), oreMap(nextDay), "a new local date must move the daily deposits");
    }

    @Test
    void dailyOreLayerDoesNotOverwritePermanentDeposits(){
        Tiles tiles = createOreTiles(96);
        SandboxTerrain.placeFixedOreLayers(tiles);

        HashMap<String, Block> fixed = oreMap(tiles);
        assertFalse(fixed.isEmpty(), "the permanent layer must actually place ores");

        SandboxTerrain.placeDailyOreLayers(tiles, 20261120);
        HashMap<String, Block> combined = oreMap(tiles);

        for(var entry : fixed.entrySet()){
            assertEquals(entry.getValue(), combined.get(entry.getKey()),
                "daily generation changed a permanent deposit at " + entry.getKey());
        }
        assertTrue(combined.size() > fixed.size(), "the daily layer must add new deposits");
    }

    private static Tiles createOreTiles(int size){
        //world.resize() reuses the Tiles instance when the size is unchanged; each generation
        //case needs its own map or the comparisons would all read the very same object.
        Tiles tiles = new Tiles(size, size);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();

        //every supported ridge type gets exposed wall tiles, so wall ores can be generated too
        for(Tile tile : tiles){
            if(tile.x % 3 != 0 || tile.y % 3 != 0) continue;
            if(tile.x < size / 2){
                tile.setBlock(tile.y < size / 2 ? Blocks.stoneWall : Blocks.carbonWall);
            }else{
                tile.setBlock(tile.y < size / 2 ? Blocks.beryllicStoneWall : Blocks.crystallineStoneWall);
            }
        }
        world.endMapLoad();
        return tiles;
    }

    private static HashMap<String, Block> oreMap(Tiles tiles){
        HashMap<String, Block> result = new HashMap<>();
        for(Tile tile : tiles){
            if(tile.overlay() != Blocks.air) result.put(tile.x + "," + tile.y, tile.overlay());
        }
        return result;
    }

    private static void createFlatMap(int width, int height){
        world.resize(width, height);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
    }
}
