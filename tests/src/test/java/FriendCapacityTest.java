import arc.util.Time;
import orbital.content.Blocks;
import orbital.game.Team;
import orbital.ui.FriendCapacity;
import orbital.ui.Friends;
import org.junit.jupiter.api.*;
import static orbital.Vars.world;
import static org.junit.jupiter.api.Assertions.*;

class FriendCapacityTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void onlyHighestCompletedFriendlyMicroLevelCounts(){
        world.resize(32, 32);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        Team team = Team.sharded;
        world.tile(4, 4).setBlock(Blocks.microProcessor, Team.crux);
        world.tile(4, 4).build.setLevel(90);
        world.tile(14, 14).setBlock(Blocks.logicProcessor, team);
        world.tile(14, 14).build.setLevel(70);
        assertEquals(0, FriendCapacity.highestLevel(team));
        assertEquals(2, Friends.slotsFor(FriendCapacity.highestLevel(team)));

        world.tile(8, 8).setBlock(Blocks.microProcessor, team);
        var first = world.tile(8, 8).build;
        first.setLevel(2);
        world.tile(10, 10).setBlock(Blocks.microProcessor, team);
        var second = world.tile(10, 10).build;
        second.setLevel(2);
        second.startEvolution(3, 1f);
        assertEquals(4, Friends.slotsFor(FriendCapacity.highestLevel(team)));
        float delta = Time.delta;
        try{
            Time.delta = 1f;
            second.updateEvolution();
        }finally{
            Time.delta = delta;
        }
        assertEquals(6, Friends.slotsFor(FriendCapacity.highestLevel(team)));
        world.tile(10, 10).setBlock(Blocks.air, Team.derelict);
        //levels are shared by block type: the remaining micro already carries level 3
        assertEquals(6, Friends.slotsFor(FriendCapacity.highestLevel(team)));
        world.tile(8, 8).setBlock(Blocks.air, Team.derelict);
        assertEquals(2, Friends.slotsFor(FriendCapacity.highestLevel(team)));
        world.tile(8, 8).setBlock(Blocks.microProcessor, team);
        first = world.tile(8, 8).build;
        first.setLevel(100);
        assertEquals(200, Friends.slotsFor(FriendCapacity.highestLevel(team)));
    }
}
