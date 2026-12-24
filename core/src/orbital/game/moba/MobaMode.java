package orbital.game.moba;

import arc.Core;
import arc.struct.StringMap;
import orbital.content.Blocks;
import orbital.game.Gamemode;
import orbital.game.Rules;
import orbital.game.Rules.TeamRule;
import orbital.game.Team;
import orbital.maps.Map;
import orbital.world.Tiles;
import orbital.world.blocks.environment.Floor;
import static orbital.Vars.*;

/**
 * Entry point of the 5v5 MOBA mode: the rules preset, the mode name, the sector map generated
 * from {@link MobaMap} and the factory for a new match. The rules engine itself lives in
 * {@link MobaMatch} and is independent from the world simulation; {@link MobaRuntime} is the
 * bridge that runs a match inside the game world.
 */
public final class MobaMode{
    public static final String rulesName = "moba";
    public static final int teamSize = 5;
    public static final int lanes = MobaMap.laneCount;

    private static Map mobaMap;

    private MobaMode(){
    }

    /** The {@link Gamemode} entry of this mode. */
    public static Gamemode gamemode(){
        return Gamemode.moba;
    }

    /**
     * Rules for the MOBA mode: no sector waves or core victory (the Núcleo and the lanes are driven
     * by {@link MobaMatch}), attack mode so non-default teams are flagged as AI, and no RTS AI.
     */
    public static void applyRules(Rules rules){
        rules.modeName = rulesName;
        rules.attackMode = true;
        rules.waves = false;
        rules.waveTimer = false;
        rules.pvp = false;
        rules.defaultTeam = Team.sharded;
        rules.enemyCoreBuildRadius = 600f;
        rules.buildCostMultiplier = 1f;
        rules.unitCostMultiplier = 1f;
        rules.disableUnitCap = true;
        rules.canGameOver = false;
        rules.possessionAllowed = false;
        for(Team team : Team.baseTeams){
            TeamRule rule = rules.teams.get(team);
            rule.rtsAi = false;
            rule.aiCoreSpawn = false;
        }
    }

    /** New local match with the default 5v5 picks. */
    public static MobaMatch newMatch(long seed){
        return new MobaMatch(MobaMap.standard(), seed);
    }

    public static MobaMatch newMatch(long seed, String[] blueUnits, String[] redUnits){
        return new MobaMatch(MobaMap.standard(), seed, blueUnits, redUnits);
    }

    /** The shared map object of the mode; its loader generates the sector from {@link MobaMap}. */
    public static Map map(){
        if(mobaMap == null){
            mobaMap = new Map(StringMap.of(
                "name", Core.bundle == null ? "MOBA 5v5" : Core.bundle.get("mode.moba.map", "MOBA 5v5"),
                "author", "Orbital"
            ));
            mobaMap.width = MobaMap.size;
            mobaMap.height = MobaMap.size;
            world.addMapLoader(mobaMap, () -> {
                state.map = mobaMap;
                world.loadGenerator(MobaMap.size, MobaMap.size, MobaMode::generate);
            });
        }
        return mobaMap;
    }

    private static Floor floorFor(MobaMap.Tile tile){
        return switch(tile){
            case lane -> (Floor)Blocks.metalFloor;
            case jungle -> (Floor)Blocks.grass;
            case base -> (Floor)Blocks.metalFloorDamaged;
            default -> (Floor)Blocks.dirt;
        };
    }

    /**
     * Writes the three lanes, the jungle, the bases and the walls of {@link MobaMap} into the
     * world tiles. No ores are placed: the mode has no mining.
     */
    public static void generate(Tiles tiles){
        MobaMap map = MobaMap.standard();
        tiles.fill();
        for(int x = 0; x < MobaMap.size; x++){
            for(int y = 0; y < MobaMap.size; y++){
                if(!tiles.in(x, y)) continue;
                MobaMap.Tile kind = map.tileAt(x, y);
                orbital.world.Tile tile = tiles.getn(x, y);
                tile.setFloor(floorFor(kind));
                tile.setOverlay(Blocks.air);
                tile.setBlock(kind == MobaMap.Tile.wall ? Blocks.stoneWall : Blocks.air);
            }
        }
        orbital.engine.world.SectorResources.invalidate();
    }
}
