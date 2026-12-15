import arc.Events;
import orbital.content.*;
import orbital.game.*;
import orbital.game.EventType.*;
import orbital.game.cloud.CampaignProfile;
import orbital.world.*;
import orbital.world.blocks.environment.Floor;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class KriosAccessTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void onlyCompletedFriendlyCampaignPadDiscoversSystem() throws Exception{
        var previous = state.rules;
        boolean known = Planets.krios0.unlocked(), gier = Planets.gier.unlocked(), gargantua = Planets.gargantua.unlocked();
        try{
            state.rules = new Rules();
            Planets.gier.clearUnlock();
            Planets.gargantua.clearUnlock();
            Planets.krios0.clearUnlock();
            world.tiles = new Tiles(20, 20);
            world.beginMapLoad();
            world.tiles.fill();
            for(Tile tile : world.tiles) tile.setFloor((Floor)Blocks.stone);
            world.endMapLoad();
            Tile pad = world.tile(10, 10);
            Team team = state.rules.defaultTeam;
            assertTrue(LaunchPadProgression.visible(Planets.qatia));
            assertFalse(LaunchPadProgression.visible(Planets.krios));
            pad.setBlock(Blocks.advancedLaunchPad, team, 0);
            Events.fire(new BlockBuildEndEvent(pad, null, team, false, null));
            assertFalse(LaunchPadProgression.visible(Planets.krios0));
            state.rules.sector = Planets.qatia.sectors.first();
            pad.setBlock(Blocks.launchPad, team, 0);
            Events.fire(new BlockBuildEndEvent(pad, null, team, false, null));
            pad.build.setLevel(3);
            assertFalse(Planets.gier.visible());
            pad.setBlock(Blocks.advancedLaunchPad, Team.crux, 0);
            pad.build.setLevel(3);
            assertFalse(Planets.gargantua.visible());
            Events.fire(new BlockBuildEndEvent(pad, null, Team.crux, false, null));
            pad.setBlock(Blocks.advancedLaunchPad, team, 0);
            Events.fire(new BlockBuildEndEvent(pad, null, team, true, null));
            assertFalse(LaunchPadProgression.visible(Planets.krios0));
            Events.fire(new BlockBuildEndEvent(pad, null, team, false, null));
            assertTrue(LaunchPadProgression.visible(Planets.krios));
            assertTrue(LaunchPadProgression.visible(Planets.krios0));
            Planets.krios0.clearUnlock();
            LaunchPadProgression.onSectorLoad();
            assertTrue(Planets.krios0.unlocked());
            assertFalse(Planets.gier.visible());
            assertFalse(Planets.gargantua.visible());
            pad.build.startEvolution(2, 60f);
            assertFalse(Planets.gier.visible());
            pad.build.evolveTimer = pad.build.evolveDuration;
            pad.build.updateEvolution();
            assertEquals(2, pad.build.level);
            assertTrue(Planets.gier.visible());
            assertFalse(Planets.gargantua.visible());
            pad.build.startEvolution(3, 60f);
            assertFalse(Planets.gargantua.visible());
            pad.build.evolveTimer = pad.build.evolveDuration;
            pad.build.updateEvolution();
            assertEquals(3, pad.build.level);
            assertTrue(Planets.gargantua.visible());
            Planets.gier.clearUnlock();
            Planets.gargantua.clearUnlock();
            LaunchPadProgression.onSectorLoad();
            pad.setAir();
            state.rules.sector = null;
            assertTrue(LaunchPadProgression.visible(Planets.krios0));
            assertTrue(Planets.gier.visible());
            assertTrue(Planets.gargantua.visible());
            var profile = CampaignProfile.read(CampaignProfile.capture(CampaignProfile.unlocks));
            assertTrue(profile.containsKey("planet/krios-0"));
            assertTrue(profile.containsKey("planet/gier"));
            assertTrue(profile.containsKey("planet/gargantua"));
        }finally{
            state.rules = previous;
            if(!known) Planets.krios0.clearUnlock();
            if(!gier) Planets.gier.clearUnlock();
            if(!gargantua) Planets.gargantua.clearUnlock();
        }
    }
}
