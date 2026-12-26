package orbital.game.moba;

import java.util.ArrayList;
import java.util.List;

/**
 * Data for the 5v5 MOBA mode: the champions the player can use, lane troops, structures, jungle
 * camps, jungle monsters and shop items. Every combat unit names one of the ground units modelled
 * in 3D ({@code core/assets/models/units3d.json}) so the match can be drawn with the same catalogue.
 *
 * <p>The roster follows the tier of the ground units:</p>
 * <ul>
 *   <li>T1 — the lane minions (melee, ranged, siege and super waves);</li>
 *   <li>T2 — the jungle camps (packs of neutral creeps);</li>
 *   <li>T4 — the five champions for the player to use, one per role;</li>
 *   <li>T5 — the jungle monsters; whoever defeats one earns it as a lane reinforcement.</li>
 * </ul>
 * <p>T0 (neoplasma) and T3 are not part of the MOBA roster.</p>
 */
public final class MobaRoster{
    private MobaRoster(){
    }

    public enum Role{
        tanque("Tanque"), lutador("Lutador"), mago("Mago"), atirador("Atirador"), suporte("Suporte");

        public final String label;

        Role(String label){
            this.label = label;
        }
    }

    /** Lane assignment of each team slot: 0 top, 1 jungle, 2 mid, 3 bottom (carry), 4 bottom (support). */
    public static final Role[] composition = {Role.tanque, Role.lutador, Role.mago, Role.atirador, Role.suporte};
    public static final int[] compositionLane = {0, 1, 1, 2, 2};

    // ---- ground unit tiers used by the mode ----------------------------------------------------
    /** T1: lane minions. */
    public static final String[] tier1 = {"dagger", "nova", "crawler", "stell", "merui", "elude"};
    /** T2: jungle creeps. */
    public static final String[] tier2 = {"mace", "pulsar", "atrax", "locus", "cleroi"};
    /** T4: champions for the player. */
    public static final String[] tier4 = {"scepter", "vela", "arkyid", "vanquish", "tecta"};
    /** T5: jungle monsters that become lane reinforcements. */
    public static final String[] tier5 = {"reign", "corvus", "toxopid", "conquer", "collaris"};

    public static final class ChampionDef{
        public final String unit;
        public final Role role;
        public final int tier;
        public final float hp, damage, armor, range, interval, speed;

        ChampionDef(String unit, Role role, int tier, float hp, float damage, float armor, float range, float interval, float speed){
            this.unit = unit;
            this.role = role;
            this.tier = tier;
            this.hp = hp;
            this.damage = damage;
            this.armor = armor;
            this.range = range;
            this.interval = interval;
            this.speed = speed;
        }

        public String label(){
            return Character.toUpperCase(unit.charAt(0)) + unit.substring(1);
        }
    }

    public static final class MinionDef{
        public final String type;
        /** T1 units that can show up as this minion; the first one is the default. */
        public final String[] variants;
        /** Default ground unit of this minion ({@code variants[0]}). */
        public final String unit;
        public final float hp, damage, armor, range, interval, speed, gold, xp, structureBonus;

        MinionDef(String type, String[] variants, float hp, float damage, float armor, float range, float interval, float speed, float gold, float xp, float structureBonus){
            this.type = type;
            this.variants = variants;
            this.unit = variants[0];
            this.hp = hp;
            this.damage = damage;
            this.armor = armor;
            this.range = range;
            this.interval = interval;
            this.speed = speed;
            this.gold = gold;
            this.xp = xp;
            this.structureBonus = structureBonus;
        }

        /** T1 unit of the variant at {@code index}, cycling through {@link #variants}. */
        public String unitFor(int index){
            return variants[Math.floorMod(index, variants.length)];
        }
    }

    public static final class StructureDef{
        public final String kind;
        public final float hp, damage, armor, range, interval, gold, xp;

        StructureDef(String kind, float hp, float damage, float armor, float range, float interval, float gold, float xp){
            this.kind = kind;
            this.hp = hp;
            this.damage = damage;
            this.armor = armor;
            this.range = range;
            this.interval = interval;
            this.gold = gold;
            this.xp = xp;
        }
    }

    /** One creep of a jungle camp; a camp is a pack of T2 creeps that share a spot and respawn together. */
    public static final class CampDef{
        public final String unit;
        public final boolean big;
        public final float hp, damage, armor, range, interval, gold, xp, respawn;

        CampDef(String unit, boolean big, float hp, float damage, float armor, float range, float interval, float gold, float xp, float respawn){
            this.unit = unit;
            this.big = big;
            this.hp = hp;
            this.damage = damage;
            this.armor = armor;
            this.range = range;
            this.interval = interval;
            this.gold = gold;
            this.xp = xp;
            this.respawn = respawn;
        }
    }

    /** A T5 jungle monster: neutral until attacked; defeating it grants the killer's team a reinforcement. */
    public static final class MonsterDef{
        public final String unit;
        public final float hp, damage, armor, range, interval, speed, gold, xp, respawn;

        MonsterDef(String unit, float hp, float damage, float armor, float range, float interval, float speed, float gold, float xp, float respawn){
            this.unit = unit;
            this.hp = hp;
            this.damage = damage;
            this.armor = armor;
            this.range = range;
            this.interval = interval;
            this.speed = speed;
            this.gold = gold;
            this.xp = xp;
            this.respawn = respawn;
        }
    }

    public static final class ItemDef{
        public final String name;
        public final int cost;
        public final float hp, damage, armor, attackSpeed;

        ItemDef(String name, int cost, float hp, float damage, float armor, float attackSpeed){
            this.name = name;
            this.cost = cost;
            this.hp = hp;
            this.damage = damage;
            this.armor = armor;
            this.attackSpeed = attackSpeed;
        }
    }

    // ---- champions: the five T4 ground units, one per role ------------------------------------
    public static final ChampionDef[] champions = {
        // tanque (topo), lutador (selva), mago (meio), atirador e suporte (inferior)
        champ("vanquish", Role.tanque, 4),
        champ("arkyid", Role.lutador, 4),
        champ("vela", Role.mago, 4),
        champ("scepter", Role.atirador, 4),
        champ("tecta", Role.suporte, 4)
    };

    private static ChampionDef champ(String unit, Role role, int tier){
        float hp, damage, armor, range, interval, speed;
        switch(role){
            case tanque -> { hp = 720; damage = 52; armor = 42; range = 2.6f; interval = 1.15f; speed = 3.9f; }
            case lutador -> { hp = 630; damage = 62; armor = 32; range = 2.8f; interval = 1.0f; speed = 4.2f; }
            case mago -> { hp = 520; damage = 68; armor = 22; range = 12.5f; interval = 1.1f; speed = 4.0f; }
            case atirador -> { hp = 540; damage = 66; armor = 24; range = 11.5f; interval = 0.95f; speed = 4.0f; }
            default -> { hp = 570; damage = 46; armor = 27; range = 10.0f; interval = 1.1f; speed = 4.0f; }
        }
        return new ChampionDef(unit, role, tier, hp + tier * 12f, damage + tier * 2f, armor + tier * 1.5f, range, interval, speed + tier * 0.03f);
    }

    public static ChampionDef champion(String unit){
        for(ChampionDef c : champions) if(c.unit.equals(unit)) return c;
        throw new IllegalArgumentException("unidade fora do elenco do MOBA: " + unit);
    }

    public static List<ChampionDef> championsOf(Role role){
        List<ChampionDef> out = new ArrayList<>();
        for(ChampionDef c : champions) if(c.role == role) out.add(c);
        return out;
    }

    // ---- lane troops: T1 ground units ----------------------------------------------------------
    public static final MinionDef melee = new MinionDef("melee", new String[]{"dagger", "crawler"}, 480f, 28f, 5f, 1.8f, 1.0f, 3.0f, 20f, 35f, 0.7f);
    public static final MinionDef ranged = new MinionDef("ranged", new String[]{"stell", "nova"}, 300f, 24f, 0f, 7.5f, 1.0f, 3.0f, 18f, 30f, 0.7f);
    public static final MinionDef siege = new MinionDef("siege", new String[]{"merui"}, 850f, 55f, 10f, 9.0f, 1.2f, 2.8f, 45f, 60f, 1.6f);
    public static final MinionDef superMinion = new MinionDef("super", new String[]{"elude"}, 1900f, 80f, 20f, 2.2f, 1.0f, 3.0f, 60f, 90f, 1.2f);
    public static final MinionDef[] minions = {melee, ranged, siege, superMinion};

    // ---- structures ----------------------------------------------------------------------------
    public static final StructureDef tower = new StructureDef("tower", 4200f, 160f, 35f, 16f, 1.0f, 250f, 150f);
    public static final StructureDef inhibitor = new StructureDef("inhibitor", 3200f, 0f, 30f, 0f, 0f, 150f, 100f);
    public static final StructureDef core = new StructureDef("core", 6500f, 0f, 25f, 0f, 0f, 0f, 0f);

    public static StructureDef structure(String kind){
        return switch(kind){
            case "tower" -> tower;
            case "inhibitor" -> inhibitor;
            case "core" -> core;
            default -> throw new IllegalArgumentException(kind);
        };
    }

    // ---- neutral jungle camps: packs of T2 ground units ---------------------------------------
    /** Big camp: cleroi (leader), atrax and locus. Totals: 1550 hp, 90 gold, 140 xp. */
    public static final CampDef[] bigCamp = {
        new CampDef("cleroi", true, 700f, 40f, 20f, 2.4f, 1.2f, 45f, 70f, 70f),
        new CampDef("atrax", true, 450f, 24f, 12f, 2.2f, 1.1f, 25f, 40f, 70f),
        new CampDef("locus", true, 400f, 22f, 15f, 8.0f, 1.3f, 20f, 30f, 70f)
    };
    /** Small camp: mace and pulsar. Totals: 680 hp, 45 gold, 70 xp. */
    public static final CampDef[] smallCamp = {
        new CampDef("mace", false, 380f, 16f, 6f, 2.0f, 1.2f, 25f, 40f, 60f),
        new CampDef("pulsar", false, 300f, 14f, 4f, 6.0f, 1.2f, 20f, 30f, 60f)
    };

    // ---- jungle monsters: the five T5 ground units ---------------------------------------------
    /**
     * The five T5 jungle monsters. They share the same combat stats, so the unit only changes the
     * look of the monster and of the reinforcement it becomes; the six pits are three mirrored
     * pairs in the jungle, and every pit is equally fair to both teams.
     */
    public static final MonsterDef[] monsters = {
        monster("reign"), monster("corvus"), monster("conquer"), monster("collaris"), monster("toxopid")
    };

    private static MonsterDef monster(String unit){
        return new MonsterDef(unit, 3000f, 170f, 32f, 5.5f, 1.15f, 2.4f, 240f, 280f, 150f);
    }

    /** Monster definition of the pit with this index. */
    public static MonsterDef monsterAt(int spotIndex){
        return monsters[Math.floorMod(spotIndex, monsters.length)];
    }

    // ---- shop ----------------------------------------------------------------------------------
    public static final ItemDef[] items = {
        new ItemDef("Lamina de Aco", 350, 0f, 25f, 0f, 0f),
        new ItemDef("Placas de Casco", 400, 300f, 0f, 0f, 0f),
        new ItemDef("Nucleo de Blindagem", 450, 0f, 0f, 35f, 0f),
        new ItemDef("Propulsor Leve", 500, 0f, 0f, 0f, 0.15f),
        new ItemDef("Cristal Rubro", 600, 0f, 40f, 0f, 0f),
        new ItemDef("Condensador", 650, 150f, 20f, 20f, 0f),
        new ItemDef("Reator de Energia", 800, 400f, 15f, 0f, 0f),
        new ItemDef("Nucleo Colossal", 1000, 600f, 0f, 30f, 0f)
    };

    public static final int itemSlots = 6;
    public static final int maxLevel = 18;
    public static final int abilitySlots = 4;
    /** Maximum rank of each ability: three basic abilities and the ultimate. */
    public static final int[] abilityMaxRank = {5, 5, 5, 3};
    /** Level needed for each rank of each ability. */
    public static final int[][] abilityLevel = {
        {1, 3, 5, 7, 9},
        {1, 3, 5, 7, 9},
        {1, 3, 5, 7, 9},
        {6, 11, 16}
    };
}
