import orbital.content.*;
import orbital.game.Team;
import orbital.world.blocks.storage.Unloader.UnloaderBuild;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class UnloaderNeighborTest{
    @Test
    void petronioNextToWall(){
        ApplicationTests.launchApplication(false);
        var wall = Blocks.copperWall.newBuilding().create(Blocks.copperWall, Team.sharded);
        assertNull(wall.items);
        for(int i = 0; i < 4; i++){
            var loader = (UnloaderBuild)Blocks.unloader.newBuilding().create(Blocks.unloader, Team.sharded);
            assertFalse(wall.acceptItem(loader, Items.petronio));
            loader.proximity.add(wall, Blocks.container.newBuilding().create(Blocks.container, Team.sharded));
            loader.unloadTimer = 60f;
            loader.onProximityUpdate();
            loader.sortItem = Items.petronio;
            loader.updateTile();
        }
    }
}
