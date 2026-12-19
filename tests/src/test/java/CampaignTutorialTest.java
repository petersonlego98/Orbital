import arc.Core;
import arc.files.Fi;
import arc.struct.StringMap;
import orbital.ai.UnitCommand;
import orbital.ai.types.CommandAI;
import orbital.content.Planets;
import orbital.content.UnitTypes;
import orbital.game.Rules;
import orbital.game.Team;
import orbital.gen.Groups;
import orbital.gen.Unit;
import orbital.io.SaveMeta;
import orbital.type.Sector;
import orbital.type.UnitType;
import orbital.ui.fragments.HintsFragment;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Acceptance criteria for the campaign tutorial: every text must exist in the shipped bundles in
 * plain language, the hints must bypass the playtime gate, and the sector-0 showcase / assault
 * groups must stay strictly T1 flying hulls. Bundle files are read directly, like
 * {@code ModuleTutorialTest} does.
 */
public class CampaignTutorialTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    private static final String[] files = {
        "bundles/bundle.properties", "bundles/bundle_pt_BR.properties"
    };

    private static final String[] keys = {
        "hint.skipAll",
        "hint.campaignMove", "hint.campaignMove.mobile",
        "hint.campaignMine", "hint.campaignMine.mobile",
        "hint.campaignDeposit",
        "hint.campaignBuild", "hint.campaignBuild.mobile",
        "hint.campaignNext", "quatia.discover", "quatia.explore",
        "quatia.research", "quatia.research.empty",
        "hint.campaignWeapon", "hint.campaignWeapon.mobile",
        "hint.campaignDefend", "hint.campaignDefend.mobile",
        "hint.campaignMap", "hint.campaignMap.mobile",
        "command.defend",
        "tablet.sent.defend",
        "planet.firstHint"
    };

    @Test
    void everyCampaignTextExistsInBothBundles() throws Exception{
        for(String file : files){
            String content = java.nio.file.Files.readString(java.nio.file.Path.of(file));
            assertFalse(content.isEmpty(), "bundle must be readable: " + file);

            for(String key : keys){
                assertTrue(content.contains("\n" + key + " =") || content.startsWith(key + " ="),
                    "missing " + key + " in " + file);
            }
        }
    }

    /** text() looks up "hint." + enum name, so a renamed constant silently shows ???hint.x???. */
    @Test
    void everyCampaignHintNameHasItsBundleKey() throws Exception{
        for(String file : files){
            String content = java.nio.file.Files.readString(java.nio.file.Path.of(file));

            for(HintsFragment.CampaignHint hint : HintsFragment.CampaignHint.values()){
                String key = "hint." + hint.name();
                assertTrue(content.contains("\n" + key + " =") || content.startsWith(key + " ="),
                    "missing " + key + " in " + file + " (enum constant must match the bundle key)");
            }
        }
    }

    /** The tutorial exists for the very first minutes: no playtime gate, before generic hints. */
    @Test
    void campaignHintsAreImmediateAndFirstInLine(){
        for(HintsFragment.CampaignHint hint : HintsFragment.CampaignHint.values()){
            assertTrue(hint.immediate(), hint + " must bypass the generic playtime threshold");
            assertTrue(hint.valid(), hint + " must be valid on both platforms");
            assertTrue(hint.order() < 0, hint + " must precede the generic hints");
        }
    }

    /** Only T1 combat hulls: the showcase by the core and the red assault group alike. */
    @Test
    void showcaseAndAssaultGroupsAreOnlyT1FlyingHulls(){
        for(UnitType type : HintsFragment.showcaseTypes()){
            assertTrue(type.flying, type + " must fly");
            assertEquals(1, type.tier, type + " must be T1");
            assertFalse(type.isHidden(), type + " must not be hidden content");
        }
        for(UnitType type : HintsFragment.enemyTypes()){
            assertTrue(type.flying, type + " must fly");
            assertEquals(1, type.tier, type + " must be T1");
            assertFalse(type.isHidden(), type + " must not be hidden content");
        }
        assertTrue(HintsFragment.showcaseTypes().contains(UnitTypes.mono));
        assertTrue(HintsFragment.enemyTypes().contains(UnitTypes.flare));
        assertTrue(HintsFragment.enemyTypes().contains(UnitTypes.elude));
    }

    /** Attack hulls can receive the DEFENDER order; builders without weapons cannot. */
    @Test
    void attackHullsAcceptTheDefendCommand(){
        assertTrue(UnitTypes.flare.commands.contains(UnitCommand.defendCommand));
        assertTrue(UnitTypes.elude.commands.contains(UnitCommand.defendCommand));
    }

    /** The Quatia reset must forget a half-finished tutorial, cache included. */
    @Test
    void resetClearsTutorialFlags(){
        Core.settings.put("orbital.campaign-tutorial-done", true);
        HintsFragment.CampaignHint.campaignWeapon.finish();
        assertTrue(HintsFragment.CampaignHint.campaignWeapon.finished());

        HintsFragment.resetCampaignTutorialFlags();

        assertFalse(Core.settings.getBool("orbital.campaign-tutorial-done", false));
        assertFalse(HintsFragment.CampaignHint.campaignWeapon.finished(),
            "the cached finished state must be cleared too, not just the setting");
    }

    /**
     * Existing saves: the one-time reset deletes the Quatia start-sector save, clears its info
     * and the tutorial flags, then never runs again.
     */
    @Test
    void quatiaResetDeletesExistingStartSectorSaveOnce(){
        //the headless test app has no Control instance, so drive a standalone Saves directly
        if(Core.assets == null) Core.assets = new arc.assets.AssetManager();
        var saves = new orbital.game.Saves();
        Sector sector = Planets.qatia.sectors.get(Planets.qatia.startSector);
        Fi file = saveDirectory.child("orbital-test-reset-save.msav");
        file.writeString("fake save");
        try{
            Rules rules = new Rules();
            rules.sector = sector;
            var slot = saves.new SaveSlot(file);
            slot.meta = new SaveMeta(0, 0, 0, 0, "", 0, rules, new StringMap());
            sector.info.hasCore = true;
            var oldInfo = sector.info;
            sector.save = slot;
            saves.getSaveSlots().add(slot);

            Core.settings.remove("orbital.quatia-tutorial-reset");
            Core.settings.put("orbital.campaign-tutorial-done", true);

            saves.resetQuatiaForTutorial();

            assertFalse(file.exists(), "the old sector-0 save file must be deleted");
            assertFalse(saves.getSaveSlots().contains(slot));
            assertNotSame(oldInfo, sector.info, "sector info must be cleared");
            assertFalse(sector.hasBase(), "no base may remain without a save");
            assertNull(sector.save);
            assertTrue(Core.settings.getBool("orbital.quatia-tutorial-reset", false));
            assertFalse(Core.settings.getBool("orbital.campaign-tutorial-done", false),
                "the fresh sector must run the tutorial again");

            //second run is a no-op: a later save of the fresh sector survives
            Fi file2 = saveDirectory.child("orbital-test-reset-save2.msav");
            file2.writeString("fresh save");
            try{
                var slot2 = saves.new SaveSlot(file2);
                slot2.meta = new SaveMeta(0, 0, 0, 0, "", 0, rules, new StringMap());
                saves.getSaveSlots().add(slot2);
                saves.resetQuatiaForTutorial();
                assertTrue(file2.exists(), "the reset must run only once");
            }finally{
                file2.delete();
                saves.getSaveSlots().removeAll(s -> s.file == file2);
            }
        }finally{
            file.delete();
            sector.save = null;
        }
    }

    /**
     * A fresh Quatia start sector: showcase parked by the core, red assault hunting the core.
     * Uses loadGenerator on purpose: the full loadSector path also serializes the sector info,
     * which overflows in the headless test sandbox (pre-existing, unrelated to the tutorial).
     */
    @Test
    void freshStartSectorSpawnsShowcaseAndAssault(){
        HintsFragment.resetCampaignTutorialFlags();
        Sector sector = Planets.qatia.sectors.get(Planets.qatia.startSector);
        state.rules.sector = sector;
        if(player == null) player = orbital.gen.Player.create();
        player.team(Team.sharded);
        world.loadGenerator(orbital.maps.generators.QuatiaSectorGenerator.size, orbital.maps.generators.QuatiaSectorGenerator.size,
            tiles -> new orbital.maps.generators.QuatiaSectorGenerator(sector).generate(tiles, new orbital.world.WorldParams()));
        assertTrue(HintsFragment.inFirstQuatiaSector());

        HintsFragment.spawnShowcase();
        int mono = 0, alliedFlare = 0, alliedElude = 0;
        for(Unit unit : Groups.unit){
            if(unit.team != Team.sharded || unit.dead) continue;
            if(unit.type == UnitTypes.mono) mono++;
            if(unit.type == UnitTypes.flare) alliedFlare++;
            if(unit.type == UnitTypes.elude) alliedElude++;
        }
        assertEquals(1, mono, "one T1 Mono parked by the core");
        assertEquals(1, alliedFlare, "one T1 Flare parked by the core");
        assertEquals(1, alliedElude, "one T1 Elude parked by the core");

        HintsFragment.spawnEnemies();
        int cruxFlare = 0, cruxElude = 0;
        boolean huntingCore = false;
        for(Unit unit : Groups.unit){
            if(unit.team != Team.crux || unit.dead) continue;
            if(unit.type == UnitTypes.flare) cruxFlare++;
            if(unit.type == UnitTypes.elude) cruxElude++;
            if(unit.controller() instanceof CommandAI ai && ai.attackTarget != null) huntingCore = true;
        }
        assertEquals(2, cruxFlare, "red assault: two T1 Flares");
        assertEquals(1, cruxElude, "red assault: one T1 Elude");
        assertTrue(huntingCore, "the assault group must be ordered onto the core");
    }

    /** The walkthrough must stay free of implementation vocabulary, in both languages. */
    @Test
    void theCampaignWalkthroughUsesPlainLanguage() throws Exception{
        String[] portugueseJargon = {
            "fuselagem", "dorsal", "módulo", "orçamento", "loadout", "pool",
            "validação", "unidades aéreas", "instale"
        };
        String[] englishJargon = {
            "hull", "dorsal", "module", "loadout", "pool", "validation", "air units"
        };

        String pt = java.nio.file.Files.readString(java.nio.file.Path.of(files[1]));
        String en = java.nio.file.Files.readString(java.nio.file.Path.of(files[0]));

        checkJargon(pt, portugueseJargon);
        checkJargon(en, englishJargon);
    }

    /** Only the text after " = " counts: the keys themselves are developer-facing identifiers. */
    private static void checkJargon(String bundle, String[] jargon){
        for(String line : bundle.split("\n")){
            int eq = line.indexOf(" = ");
            if(eq < 0 || !isTutorialKey(line.substring(0, eq))) continue;

            String value = line.substring(eq + 3).toLowerCase();
            for(String word : jargon){
                assertFalse(value.contains(word), "technical term '" + word + "' in: " + line);
            }
        }
    }

    private static boolean isTutorialKey(String key){
        return key.startsWith("hint.campaign") || key.equals("hint.skipAll")
            || key.equals("command.defend") || key.equals("planet.firstHint");
    }
}
