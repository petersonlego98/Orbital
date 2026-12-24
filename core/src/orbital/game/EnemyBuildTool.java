package orbital.game;

import arc.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.Nullable;
import orbital.content.*;
import orbital.entities.*;
import orbital.entities.units.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.world.*;

import static orbital.Vars.*;

/** Structure-placement tools of the Novidades test mode: manual player building and enemy-structure placement/removal. */
public final class EnemyBuildTool{
    /** Opt-in setting for the enemy-building tools in the test-mode HUD. Hidden by default. */
    public static final String enemyBuildMenuKey = "testfeatures.enemybuildmenu";

    /** Team that receives structures placed with the enemy-building tool. */
    public static Team enemyTeam = Team.crux;
    /** Block armed by the enemy-building tool; null means nothing is selected. */
    public static @Nullable Block enemyBlock;
    /** When true, the enemy-building tool removes whatever is under the cursor instead of placing. */
    public static boolean enemyRemoving;
    /** Structure chosen in the test tools for the player to place by hand. */
    public static @Nullable Block playerBuildBlock;

    /**
     * @return every team that can hold enemy structures: all editor base teams except the player's
     * own and the derelicts. On a planet map these normally include the campaign enemies.
     */
    public static Seq<Team> enemyTeams(){
        Seq<Team> result = new Seq<>();
        for(Team team : Team.baseTeams){
            if(team == Team.derelict || (player != null && !player.dead() && team == player.team())) continue;
            result.add(team);
        }
        return result;
    }

    /**
     * @return every structure that can actually be built, sorted by category and name, for the
     * shared units/structures catalogue.
     *
     * <p>{@link Block#inEditor} is deliberately not used as a filter: it controls the map editor
     * palette, not construction itself, so using it here hid valid custom structures. The real
     * build checks are used instead. Floors and cliffs are left out because this tool places
     * structures, while hidden/debug-only and module-only content cannot be built as base
     * blocks.</p>
     */
    public static Seq<Block> enemyBlocks(){
        Seq<Block> result = content.blocks().select(block ->
            block.canBeBuilt()
            && block.placeablePlayer
            && !block.moduleOnly
            && !block.isAir() && !block.isFloor() && block != Blocks.cliff
        );
        result.sort((a, b) -> {
            int category = Integer.compare(a.category.ordinal(), b.category.ordinal());
            return category != 0 ? category : a.localizedName.compareToIgnoreCase(b.localizedName);
        });
        return result;
    }

    /** @return whether the player is currently placing a structure by hand. */
    public static boolean playerBuildToolArmed(){
        return TestNewFeaturesMode.active() && playerBuildBlock != null;
    }

    /** Arms a visible structure for manual placement by the player; never queues anything. */
    public static void armPlayerBuildBlock(Block block){
        if(!TestNewFeaturesMode.active() || block == null) return;
        playerBuildBlock = block;
        enemyBlock = null;
        enemyRemoving = false;
    }

    /** Clicking the same structure again clears the selection instead of re-arming it. */
    public static void togglePlayerBuildBlock(Block block){
        if(!TestNewFeaturesMode.active() || block == null) return;
        if(playerBuildBlock == block){
            playerBuildBlock = null;
        }else{
            armPlayerBuildBlock(block);
        }
    }

    /**
     * Places the selected player structure through the normal build queue. This is strictly
     * manual: the player picks the tile, and no routes or supply chains are generated.
     *
     * <p>With the build multiplier above 1, one click queues a line of copies in the facing
     * direction: multiblocks advance by their full size, single blocks by one tile. Occupied or
     * invalid tiles are skipped; the click only fails when nothing could be queued.</p>
     */
    public static boolean queuePlayerBuild(Block block, int x, int y, int rotation, @Nullable Object config){
        if(!TestNewFeaturesMode.active() || block == null) return false;

        Unit unit = TestNewFeaturesMode.playerUnit();
        if(unit == null) return false;

        int count = TestFeaturePrefs.buildMultiplier();
        int stride = block.isMultiblock() ? block.size : 1;
        Point2 direction = Geometry.d4[rotation & 3];
        int placed = 0;

        for(int k = 0; k < count; k++){
            int nx = x + (k == 0 ? 0 : direction.x * stride * k);
            int ny = y + (k == 0 ? 0 : direction.y * stride * k);

            //multiblocks are anchored at their center tile, so pull the cursor back into the map
            if(block.isMultiblock()){
                nx = Mathf.clamp(nx, (block.size - 1) / 2, world.width() - block.size / 2 - 1);
                ny = Mathf.clamp(ny, (block.size - 1) / 2, world.height() - block.size / 2 - 1);
            }

            //progression checks (planet, visibility, core radius) are off in the showcase;
            //floor and overlap rules are still enforced so the ghost matches what gets built
            if(!Build.validPlaceIgnoreUnits(block, player.team(), nx, ny, rotation, false, false)) continue;
            unit.addBuild(new BuildPlan(nx, ny, rotation, block, config));
            placed++;
        }

        if(placed == 0) return false;
        //the tool is cleared after the click, same as the single-structure behaviour
        playerBuildBlock = null;
        return true;
    }

    /** @return whether the enemy-building tools are enabled in settings. */
    public static boolean enemyBuildMenuEnabled(){
        return Core.settings.getBool(enemyBuildMenuKey, false);
    }

    /** @return whether the enemy-building tool is armed, either placing or removing. */
    public static boolean enemyToolArmed(){
        return TestNewFeaturesMode.active() && enemyBuildMenuEnabled() && (enemyBlock != null || enemyRemoving);
    }

    /** Arms the enemy tool with a structure. */
    public static void armEnemyBlock(Block block){
        enemyBlock = block;
        enemyRemoving = false;
    }

    /** Disarms every structure tool of the test panel. */
    public static void disarmStructureTools(){
        enemyBlock = null;
        enemyRemoving = false;
        playerBuildBlock = null;
    }

    /**
     * Places one enemy structure at this tile.
     *
     * <p>Unlike the normal build path, the campaign restrictions (enemy core build radius,
     * placement overlap, darkness) are skipped: the test map only has the player's own core, and
     * the point of the tool is to put an enemy base <b>anywhere</b> it is needed to aim at, not
     * inside a protected radius around a core that does not exist.</p>
     *
     * @return whether the structure was placed.
     */
    public static boolean placeEnemyBuilding(Block block, Team team, int x, int y, int rotation, @Nullable Object config){
        if(block == null || team == null || !TestNewFeaturesMode.active()) return false;

        //multiblocks are anchored at their center tile, so pull the cursor back into the map
        if(block.isMultiblock()){
            x = Mathf.clamp(x, (block.size - 1) / 2, world.width() - block.size / 2 - 1);
            y = Mathf.clamp(y, (block.size - 1) / 2, world.height() - block.size / 2 - 1);
        }

        Tile tile = world.tile(x, y);
        if(tile == null) return false;

        tile.setBlock(block, team, rotation);

        if(tile.build != null){
            tile.build.health = tile.build.maxHealth;
            //power links and other proximity-dependent state are resolved from here; in a local
            //session this is the same call a regular instant build ends up performing
            tile.build.placed();
            if(config != null) tile.build.configured(null, config);
        }

        block.placeEnded(tile, null, rotation, config);
        Events.fire(new BlockBuildEndEvent(tile, null, team, false, config));

        //the normal path plays the placement effect when the tile is visible to the team; do the
        //same here so placing a structure feels like the regular instant build
        if(!headless && state.isGame() && fogControl.isVisibleTile(team, tile.x, tile.y)){
            block.placeEffect.at(tile.drawx(), tile.drawy(), block.size);
        }
        return true;
    }

    /** Removes the structure at this tile, however big or whose team it is. @return whether one was removed. */
    public static boolean removeEnemyBuilding(int x, int y){
        if(!TestNewFeaturesMode.active()) return false;
        Tile tile = world.tile(x, y);
        if(tile == null || tile.build == null || tile.block() == Blocks.air) return false;
        tile.remove();
        return true;
    }

    /** Removes every structure of one team from the test map. @return how many were removed. */
    public static int clearEnemyBuildings(Team team){
        if(!TestNewFeaturesMode.active() || team == null) return 0;

        Seq<Tile> targets = new Seq<>();
        //collect first: removing a multiblock silently clears its neighbors while iterating
        for(Tile tile : world.tiles){
            if(tile.build != null && tile.isCenter() && tile.build.team == team && tile.block() != Blocks.air){
                targets.add(tile);
            }
        }
        for(Tile tile : targets){
            tile.remove();
        }
        return targets.size;
    }

}
