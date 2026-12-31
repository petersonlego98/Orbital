package orbital.game.moba;

/**
 * Real 2D attack range of every MOBA shooter, in tiles, copied from the game definitions in
 * {@code UnitTypes.java} and {@code Blocks.java} the same way {@link MobaShots} copies the shot
 * look. The MOBA tile is the 2D tile (8 world units), so each value is the 2D range divided by 8:
 * {@code speed * lifetime} of the main weapon's bullet (with drag where it applies),
 * {@code length} for lasers and railguns, {@code (lightningLength + rand/2) * 6} for lightning,
 * and the explicit {@code range} of the turret blocks.
 *
 * <p>Range is per unit, not per role: dagger and crawler share the melee minion definition but
 * shoot at 18.75 and 5 tiles in the 2D game. Kept pure Java so headless tests stay independent
 * of graphics, like {@link MobaShots}.</p>
 */
public final class MobaRanges{
    private MobaRanges(){
    }

    /** Attack range in tiles of a ground unit's main weapon, as in the 2D game. */
    public static float of(String unit){
        if(unit == null) return 0f;
        return switch(unit){
            //T1 lane minions
            case "dagger" -> 150f / 8f;          //BasicBulletType 2.5 * 60
            case "crawler" -> 40f / 8f;          //explicit unit range (suicide)
            case "stell" -> 160f / 8f;           //4 * 40
            case "nova" -> 156f / 8f;            //5.2 * 30
            case "merui" -> 138f / 8f;           //3 * 46
            case "elude" -> 150f / 8f;           //5 * 30
            //T2 jungle creeps
            case "mace" -> 54.6f / 8f;           //4.2 * 13 (flamethrower)
            case "pulsar" -> 69f / 8f;           //(8 + 7/2) * 6 (lightning)
            case "atrax" -> 111.9f / 8f;         //2.5 with drag 0.009 over 57
            case "locus" -> 160f / 8f;           //rail length
            case "cleroi" -> 140f / 8f;          //3.5 * 40
            //T4 champions
            case "vanquish" -> 128f / 8f;        //main cannon flight 8 * 16 (190 is only the aiming cap)
            case "arkyid" -> 140f / 8f;          //2 * 70 (artillery mount)
            case "vela" -> 180f / 8f;            //continuous laser length
            case "scepter" -> 216f / 8f;         //8 * 27
            case "tecta" -> 231f / 8f;           //4.2 * 55 (missiles)
            //T5 jungle monsters / reinforcements
            case "reign" -> 195f / 8f;           //13 * 15
            case "corvus" -> 460f / 8f;          //laser length
            case "conquer" -> 280f / 8f;         //8 * 35
            case "collaris" -> 330f / 8f;        //shell flight 5.5 * 60 (385 is only the aiming range)
            case "toxopid" -> 240f / 8f;         //3 * 80 (cannon)
            default -> 0f;
        };
    }

    /**
     * Attack range in tiles of a tower tier, from Blocks.java: tier 1 is the outer swarmer,
     * tier 2 the salvo and tier 3 the spectre next to the core, so leaving the core the order
     * is spectre, salvo, swarmer on every lane.
     */
    public static float tower(int tier){
        return switch(tier){
            case 1 -> 240f / 8f;   //swarmer range
            case 2 -> 190f / 8f;   //salvo range
            case 3 -> 260f / 8f;   //spectre range
            default -> 0f;
        };
    }

    /**
     * Movement speed in tiles per second: the 2D unit {@code speed} (world units per tick)
     * converted with {@code * 60 / 8}. Elude and collaris really are that fast in the 2D game.
     */
    public static float moveSpeed(String unit){
        if(unit == null) return 0f;
        return switch(unit){
            case "dagger" -> 0.5f * 60f / 8f;
            case "crawler" -> 1f * 60f / 8f;
            case "stell" -> 0.75f * 60f / 8f;
            case "nova" -> 0.55f * 60f / 8f;
            case "merui" -> 0.72f * 60f / 8f;
            case "elude" -> 1.8f * 60f / 8f;
            case "mace" -> 0.5f * 60f / 8f;
            case "pulsar" -> 0.7f * 60f / 8f;
            case "atrax" -> 0.6f * 60f / 8f;
            case "locus" -> 0.7f * 60f / 8f;
            case "cleroi" -> 0.6f * 60f / 8f;
            case "vanquish" -> 0.63f * 60f / 8f;
            case "arkyid" -> 0.62f * 60f / 8f;
            case "vela" -> 0.44f * 60f / 8f;
            case "scepter" -> 0.36f * 60f / 8f;
            case "tecta" -> 0.6f * 60f / 8f;
            case "reign" -> 0.4f * 60f / 8f;
            case "corvus" -> 0.3f * 60f / 8f;
            case "conquer" -> 0.48f * 60f / 8f;
            case "collaris" -> 1.1f * 60f / 8f;
            case "toxopid" -> 0.5f * 60f / 8f;
            default -> 0f;
        };
    }

    /**
     * Shot speed in tiles per second: the 2D bullet {@code speed} converted with
     * {@code * 60 / 8}. Instant weapons in the 2D game (laser, railgun, lightning, the
     * crawler's suicide blast) get a near-instant travel time instead of a bullet speed.
     */
    public static float shotSpeed(String unit){
        if(unit == null) return 0f;
        return switch(unit){
            case "dagger" -> 2.5f * 60f / 8f;
            case "stell" -> 4f * 60f / 8f;
            case "nova" -> 5.2f * 60f / 8f;
            case "merui" -> 3f * 60f / 8f;
            case "elude" -> 5f * 60f / 8f;
            case "mace" -> 4.2f * 60f / 8f;
            case "atrax" -> 2.5f * 60f / 8f;
            case "cleroi" -> 3.5f * 60f / 8f;
            case "vanquish" -> 8f * 60f / 8f;
            case "arkyid" -> 2f * 60f / 8f;
            case "scepter" -> 8f * 60f / 8f;
            case "tecta" -> 4.2f * 60f / 8f;
            case "reign" -> 13f * 60f / 8f;
            case "conquer" -> 8f * 60f / 8f;
            case "collaris" -> 5.5f * 60f / 8f;
            case "toxopid" -> 3f * 60f / 8f;
            //crawler, pulsar, locus, vela, corvus: instant in the 2D game
            default -> 240f;
        };
    }

    /** Shot speed of a tower tier: swarmer missile, salvo and spectre thorium bullets. */
    public static float towerShotSpeed(int tier){
        return switch(tier){
            case 1 -> 3.7f * 60f / 8f;  //swarmer missile
            case 2 -> 4f * 60f / 8f;    //salvo thorium bullet
            case 3 -> 8f * 60f / 8f;    //spectre thorium bullet
            default -> 0f;
        };
    }
}
