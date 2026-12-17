package orbital.ui;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

import orbital.core.DpiPreference;
import orbital.core.RendererPreference;
import orbital.core.UiLayoutPreference;
import orbital.core.WindowPreference;

import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the Settings > Advanced Graphics area: the bundle entries the renderer row displays and
 * the dialog wiring that registers it.
 *
 * <p>The dialog can only be built with a live scene and atlas, both of which the headless test
 * harness does not have, so - like the other dialog tests here - this one verifies the source and
 * the bundle instead.</p>
 */
class AdvancedGraphicsSettingsTest{
    private static final Path bundles = Paths.get("../../core/assets/bundles");
    private static final Path dialog = Paths.get("../../core/src/orbital/ui/dialogs/SettingsMenuDialog.java");

    private static Set<String> keys;

    @BeforeAll
    static void loadBundles() throws Exception{
        keys = new HashSet<>();

        for(String locale : new String[]{"", "_pt_BR", "_pt_PT"}){
            Path file = bundles.resolve("bundle" + locale + ".properties");
            assertTrue(Files.isRegularFile(file), "missing bundle " + file);

            for(String line : Files.readAllLines(file, StandardCharsets.UTF_8)){
                int split = line.indexOf('=');
                if(split > 0) keys.add(line.substring(0, split).trim());
            }
        }
    }

    @Test
    void theAreaExistsInEveryBundle(){
        for(String locale : new String[]{"", "_pt_BR", "_pt_PT"}){
            assertTrue(keys.contains("settings.advancedgraphics"), "settings.advancedgraphics is missing from bundle" + locale);
        }
    }

    @Test
    void everyRendererRowEntryExistsInEveryBundle(){
        List<String> required = List.of(
        "setting." + RendererPreference.key + ".name",
        "setting." + RendererPreference.key + ".description",
        "setting." + RendererPreference.key + ".opengl",
        "setting." + RendererPreference.key + ".vulkan",
        "setting." + RendererPreference.key + ".available",
        "setting." + RendererPreference.key + ".unavailable",
        "settings." + RendererPreference.key + ".restart"
        );

        for(String key : required){
            assertTrue(keys.contains(key), "missing bundle entry: " + key);
        }
    }

    @Test
    void everyDisplayPreferenceEntryExistsInEveryBundle(){
        List<String> required = List.of(
        "setting." + WindowPreference.key + ".name",
        "setting." + WindowPreference.key + ".description",
        "setting." + WindowPreference.key + ".auto",
        "setting." + WindowPreference.key + ".option",
        "setting." + WindowPreference.key + ".refresh",
        "setting." + WindowPreference.key + ".current",
        "settings." + WindowPreference.key + ".failed",
        "setting." + DpiPreference.key + ".name",
        "setting." + DpiPreference.key + ".description",
        "settings." + DpiPreference.key + ".restart"
        );

        for(String locale : new String[]{"", "_pt_BR", "_pt_PT"}){
            Set<String> localeKeys = keysFor(locale);
            for(String key : required){
                assertTrue(localeKeys.contains(key), "missing bundle entry in bundle" + locale + ": " + key);
            }
        }
    }

    @Test
    void theDialogRegistersTheDisplayPreferences(){
        String source = read(dialog);

        assertTrue(source.contains("Seq<WindowResolution> resolutions = WindowPreference.available()"),
            "the resolution row must list only modes reported by the desktop provider");
        assertTrue(source.contains("new SettingsTable.DropdownSetting(WindowPreference.key"),
            "the resolution row must use the shared preference key");
        assertTrue(source.contains("WindowPreference.apply(WindowResolution.parse(value))"),
            "choosing a resolution must apply it through the desktop provider");
        //automatic DPI is mandatory: Vars forces autodpi=true on launch, so the dialog must not
        //register a manual toggle for it (no checkPref row, no availability guard)
        assertFalse(source.contains("checkPref(DpiPreference.key"),
            "automatic DPI is mandatory: the settings dialog must not register a manual autodpi toggle");
        assertTrue(Pattern.compile("if\\(!mobile && WindowPreference\\.provider != null\\)", Pattern.DOTALL)
            .matcher(source).find(), "the resolution row must be desktop-only and require a provider");
    }

    //the label of each button is "setting.<key>.<value>", so the stored values must match the
    //bundle suffixes exactly or the row shows raw keys
    @Test
    void bothOptionLabelsResolveFromTheStoredValues(){
        for(String value : new String[]{RendererPreference.opengl, RendererPreference.vulkan}){
            String key = "setting." + RendererPreference.key + "." + value;
            assertTrue(keys.contains(key), "the option value '" + value + "' has no label at '" + key + "'");
        }
    }

    //The row label is the short renderer name; the long warnings live in the change dialog, not in
    //the table - a wide label stretches the row and paints its text over the controls beside it.
    @Test
    void theRowLabelStaysShort(){
        String name = value("setting." + RendererPreference.key + ".name");

        assertFalse(name.isEmpty(), "the row label must not be empty");
        assertTrue(name.length() <= 40,
            "the row label must stay short enough for the table cell, but was " + name.length()
                + " characters: '" + name + "'");
    }

    @Test
    void theChangeDialogCarriesTheLongWarnings(){
        // Same reason as above: these strings are only shown in a scrollable info dialog.
        for(String key : new String[]{
            "setting." + RendererPreference.key + ".available",
            "setting." + RendererPreference.key + ".unavailable"
        }){
            assertTrue(value(key).length() > nameLength(),
                "the warning at '" + key + "' should explain what experimental means");
        }
    }

    private static int nameLength(){
        return value("setting." + RendererPreference.key + ".name").length();
    }

    @Test
    void layoutSwitchHasLabelsInEveryBundle(){
        List<String> required = List.of(
        "setting." + UiLayoutPreference.key + ".name",
        "setting." + UiLayoutPreference.key + ".description",
        "setting." + UiLayoutPreference.key + ".auto",
        "setting." + UiLayoutPreference.key + ".arm",
        "setting." + UiLayoutPreference.key + ".landscape",
        "setting." + UiLayoutPreference.key + ".x86",
        "settings." + UiLayoutPreference.key + ".restart"
        );

        for(String locale : new String[]{"", "_pt_BR", "_pt_PT"}){
            Set<String> localeKeys = keysFor(locale);
            for(String key : required){
                assertTrue(localeKeys.contains(key), "missing bundle entry in bundle" + locale + ": " + key);
            }
        }
    }

    @Test
    void layoutValuesNormalizeToKnownChoices(){
        assertEquals(UiLayoutPreference.auto, UiLayoutPreference.normalize(null));
        assertEquals(UiLayoutPreference.auto, UiLayoutPreference.normalize("vulkan"));
        assertEquals(UiLayoutPreference.arm, UiLayoutPreference.normalize(" ARM "));
        assertEquals(UiLayoutPreference.x86, UiLayoutPreference.normalize("X86"));
        assertEquals(UiLayoutPreference.landscape, UiLayoutPreference.normalize("Landscape"));
    }

    @Test
    void bloomAtmosphereAndWeatherShipOnAndPlanetViewKeepsItsAtmosphere(){
        String vars = read(Paths.get("../../core/src/orbital/Vars.java"));
        assertTrue(vars.contains("settings.put(\"bloom\", true)"), "bloom is re-enabled by default");
        assertTrue(vars.contains("settings.put(\"atmosphere\", true)"), "atmosphere is re-enabled by default");
        assertTrue(vars.contains("settings.put(\"showweather\", true)"), "weather is re-enabled by default");

        String planet = read(Paths.get("../../core/src/orbital/ui/dialogs/PlanetDialog.java"));
        assertTrue(planet.contains("state.alwaysDrawAtmosphere = true"),
            "the planet seen from outside always draws its atmosphere");
    }

    @Test
    void oreNamesAtMaxZoomAreOffByDefault(){
        String source = read(dialog);
        assertTrue(source.contains("graphics.checkPref(\"showorenames\", false)"),
            "the ore-name toggle must default to off in Graphics");

        String renderer = read(Paths.get("../../core/src/orbital/graphics/OreMapRenderer.java"));
        assertTrue(renderer.contains("getBool(\"showorenames\", false)"),
            "the max-zoom ore map must not draw names unless the toggle is on");

        for(String locale : new String[]{"", "_pt_BR", "_pt_PT"}){
            Set<String> localeKeys = keysFor(locale);
            assertTrue(localeKeys.contains("setting.showorenames.name"), "missing showorenames name in bundle" + locale);
            assertTrue(localeKeys.contains("setting.showorenames.description"), "missing showorenames description in bundle" + locale);
        }
    }

    @Test
    void planetDrillPopupKeepsIconsBesideNames(){
        String drill = read(Paths.get("../../core/src/orbital/world/blocks/production/PlanetDrill.java"));
        assertTrue(drill.contains("table.background(Tex.button)"), "the drill popup needs a readable panel background");
        assertTrue(drill.contains("new ScrollPane(list)"), "a long resource list must scroll instead of overflowing");
        assertTrue(drill.contains("new Bar("), "the scanning state needs a progress bar");
        assertTrue(drill.contains("Draw.rect(region, x, y);"), "the drill sprite is drawn static like the old accelerator");
        assertFalse(drill.contains("Draw.rect(region, x, y, rotateSpeed"), "the drill sprite must not spin like the Radar parent");

        String interplanetary = read(Paths.get("../../core/src/orbital/world/blocks/production/InterplanetaryDrill.java"));
        assertTrue(interplanetary.contains("Lines.square("), "the old accelerator's rotating squares are back");

        assertTrue(drill.contains("planetdrill.activate"), "the drill popup needs an activate toggle");
        assertTrue(drill.contains("[green]+"), "revealed resource amounts are shown green with a plus");
        assertTrue(interplanetary.contains("planetdrill.full"), "a full recharge area must warn it does not fit (toast)");
        assertTrue(drill.contains("glowRegion.found()"), "the missing glow sprite must not draw the oh-no placeholder");
        assertTrue(interplanetary.contains("activeTimer") && interplanetary.contains("cooldownEndsAt"), "the drill needs its activation/cooldown timers");
        assertTrue(interplanetary.contains("revealValue(Item"), "the green value must follow the drill level");
        assertTrue(interplanetary.contains("platform.notifyDrillReady()"), "a finished cooldown must notify on Android");

        String platform = read(Paths.get("../../core/src/orbital/core/Platform.java"));
        assertTrue(platform.contains("notifyDrillReady()"), "Platform needs the drill-ready notification hook");
        String android = read(Paths.get("../../android/src/orbital/android/AndroidLauncher.java"));
        assertTrue(android.contains("notifyDrillReady()"), "Android must post the drill-ready notification");

        String mobileInput = read(Paths.get("../../core/src/orbital/input/MobileInput.java"));
        //a building answers only taps on its own tiles (player report: buildings answered taps on the map)
        assertFalse(mobileInput.contains("nearbyConfigurable()"), "no nearest-building search around a map tap");
        assertTrue(mobileInput.contains("tapBuilding(worldx, worldy)"), "mobile taps must hit the building's own tiles");
        assertTrue(mobileInput.contains("config.hideConfig()"), "tapping outside while a popup is open must close it");
        assertTrue(read(Paths.get("../../core/src/orbital/input/InputHandler.java")).contains("config.getSelected() == build"),
            "tapping the open block again must close its popup");
        assertFalse(read(Paths.get("../../core/src/orbital/input/InputHandler.java")).contains("tilesize * 7f"),
            "no building, the drill included, gets a tap margin past its footprint");
        assertTrue(read(Paths.get("../../core/src/orbital/input/InputHandler.java")).contains("tapBuilding(float"), "the footprint hit test must exist on the input handler");
        assertTrue(interplanetary.contains("+ \"h\""), "cooldown hours are appended in code (bundle @h stays literal)");
        assertTrue(interplanetary.contains("planetdrill.cooldown"), "the popup must show the remaining cooldown in hours");
        String input = read(Paths.get("../../core/src/orbital/input/InputHandler.java"));
        assertFalse(input.contains("nearbyConfigurable()"), "taps beside a block must not select it");
        assertTrue(interplanetary.contains("rechargeAmount * Math.max(1, level)"), "recharge grows with drill level");
        assertTrue(interplanetary.contains("tile.build != null"), "recharge must never overlap buildings");

        for(String locale : new String[]{"_pt_BR", "_pt_PT"}){
            Set<String> localeKeys = keysFor(locale);
            assertTrue(localeKeys.contains("planetdrill.full"), "missing planetdrill full warning in bundle" + locale);
        }

        for(String locale : new String[]{"_pt_BR", "_pt_PT"}){
            Set<String> localeKeys = keysFor(locale);
            assertTrue(localeKeys.contains("planetdrill.title"), "missing planetdrill title in bundle" + locale);
        }
    }

    @Test
    void unitSelectionNeedsNoShiftOrDoubleClick(){
        String desktop = read(Paths.get("../../core/src/orbital/input/DesktopInput.java"));
        assertFalse(desktop.contains("Binding.commandMode"), "desktop must not read the Shift command-mode key anymore");
        assertFalse(desktop.contains("selectTypedUnits"), "double-click must not select by type anymore");
        assertTrue(desktop.contains("selected.build == null && !canMine(selected)"), "dragging from empty ground starts rect selection (mining keeps its branch)");

        String mobile = read(Paths.get("../../core/src/orbital/input/MobileInput.java"));
        assertFalse(mobile.contains("Call.unitControl(player, unitTapped)"), "double-tap possession is disabled on mobile too");
        assertTrue(mobile.contains("selectedCommandUnit(worldx, worldy) != null"), "a single tap on a commandable unit selects it on mobile");

        String handler = read(Paths.get("../../core/src/orbital/input/InputHandler.java"));
        assertFalse(handler.contains("selectTypedUnits"), "the typed-selection helper is gone");
    }

    @Test
    void holdToShootIsOffAndSelectionOpensTheModuleBar(){
        String desktop = read(Paths.get("../../core/src/orbital/input/DesktopInput.java"));
        assertFalse(desktop.contains("player.shooting = shouldShoot"), "holding the left mouse must not shoot on desktop");

        String mobile = read(Paths.get("../../core/src/orbital/input/MobileInput.java"));
        assertFalse(mobile.contains("manualShooting = true"), "touch-and-hold must not manual-shoot on mobile");

        String handler = read(Paths.get("../../core/src/orbital/input/InputHandler.java"));
        assertTrue(handler.contains("openModuleBarFor(unit)"), "selecting a unit must open its HUD module bar");

        String control = read(Paths.get("../../core/src/orbital/input/TestFeaturesMoveControl.java"));
        assertTrue(control.contains("openModuleBarFor"), "the module bar needs a per-unit open entry point");

        String core = read(Paths.get("../../core/src/orbital/world/blocks/storage/CoreBlock.java"));
        assertTrue(core.contains("shouldSpawnUncontrolled"), "the first core spawn must stay uncontrolled");
        assertTrue(core.contains("awaitingFirstControl"), "respawn must wait while the first unit is untaken");
        String playerComp = read(Paths.get("../../core/src/orbital/entities/comp/PlayerComp.java"));
        assertTrue(playerComp.contains("awaitingFirstControl(self())"), "auto-respawn must pause while awaiting first control");
        assertTrue(read(Paths.get("../../core/src/orbital/ui/fragments/UnitCommandTablet.java")).contains("\"ship-take\""), "the command tablet's ship row needs the take-control button");
        assertFalse(read(Paths.get("../../core/src/orbital/ui/fragments/HudFragment.java")).contains("unit-control-compact"), "take-control comes only from the tablet's ship row (laid out in the unit bar on touch)");

        String hud = read(Paths.get("../../core/src/orbital/ui/fragments/HudFragment.java"));
        String panel = read(Paths.get("../../core/src/orbital/ui/fragments/UnitCommandPanel.java"));
        assertTrue(panel.contains("TestFeaturesMoveControl.moduleBarUnit()"), "the compact bar must show the selected unit's modules");
        assertTrue(panel.contains("TestFeaturesMoveControl.armCommand(order, ids)"), "the HUD Move button must work for allied selections too");
        assertTrue(panel.contains("Unit target = unit;\n            new MiningOrderDialog(target"), "MINA must act on the bar's unit, not only the player's");

        assertTrue(control.contains("input.selectedUnits.clear()"), "closing the HUD bar must deselect its unit");
    }

    @Test
    void allUnitsRunAtHalfSpeed(){
        String loader = read(Paths.get("../../core/src/orbital/core/ContentLoader.java"));
        assertTrue(loader.contains("unitSpeedScale = 0.5f"), "unit speed scale must be the chosen half");
        assertTrue(loader.contains("unit.speed *= unitSpeedScale"), "every unit type must be scaled in init()");
        assertTrue(loader.contains("speedScaled.add(unit)"), "scaling must apply only once per type instance");
    }

    @Test
    void distantOreCanBeMarkedForMining(){
        String handler = read(Paths.get("../../core/src/orbital/input/InputHandler.java"));
        assertTrue(handler.contains("validMine(tile, false)"), "tapping a distant ore must still arm mining");

        String miner = read(Paths.get("../../core/src/orbital/entities/comp/MinerComp.java"));
        assertTrue(miner.contains("validMine(mineTile, false)"), "a far mine target must not be cleared for distance alone");
        assertTrue(miner.contains("mining() && item != null && validMine(mineTile)"), "the laser only fires in range");

        String mobile = read(Paths.get("../../core/src/orbital/input/MobileInput.java"));
        assertTrue(mobile.contains("boolean mineable"), "ore taps must not be eaten by the sprite visual check");
        assertTrue(handler.contains("steerToMine"), "the unit must walk to a far chosen ore on its own");
        assertTrue(mobile.contains("steerToMine(unit, movement)"), "mobile movement must steer to the mine target when idle");
        assertTrue(read(Paths.get("../../core/src/orbital/input/DesktopInput.java")).contains("steerToMine(unit, movement)"),
            "desktop movement must steer to the mine target when idle");

        //an allied hull must get the tablet's mine command: parking mineTile on it is cleared
        //by MinerAI on the next tick whenever the ore is out of mining range
        assertTrue(handler.contains("instanceof CommandAI") && handler.contains("setUnitCommandChunked(ids, UnitCommand.mineCommand)"),
            "choosing ore for an allied unit must order it with the mine command, not a parked mineTile");

        //mining only stops for another command: a plain tap (HUD toggle, empty ground, the
        //same ore again) must never cancel it on either platform
        String mobileInput = read(Paths.get("../../core/src/orbital/input/MobileInput.java"));
        assertTrue(!mobileInput.contains("!tryStopMine()"),
            "a plain mobile tap must not cancel mining");
        assertTrue(!read(Paths.get("../../core/src/orbital/input/DesktopInput.java")).contains("tryStopMine(selected)"),
            "a plain desktop click must not cancel mining");
        assertTrue(read(Paths.get("../../core/src/orbital/input/TestFeaturesMoveControl.java")).contains("LocalMiningOrder.cancel(unit)"),
            "dispatching a move route must replace the mining order");

        //closing the module bar with a double-tap must not fall through to tryStopMine()
        String moveControl = read(Paths.get("../../core/src/orbital/input/TestFeaturesMoveControl.java"));
        assertTrue(moveControl.contains("if(moduleBarOpen && count >= 2"),
            "a double-tap closing the bar must be consumed before it can cancel mining");

        //an order key is lit by the state of the game, never by its own clicks
        String key = read(Paths.get("../../core/src/orbital/ui/TechUI.java"));
        assertTrue(key.contains("active != null && active.get()") && !key.contains("isChecked()"),
            "MINA and CONTROLAR must not stay lit after one click");
    }

    @Test
    void transportBlocksAreBuildableWithAutoLines(){
        //the distribution category is offered again in the compact catalogue and info dialog
        String catalog = read(Paths.get("../../core/src/orbital/ui/dialogs/BuildCatalogDialog.java"));
        assertTrue(!catalog.contains("cat == Category.distribution"), "distribution must be offered in the build catalogue");
        assertTrue(!read(Paths.get("../../core/src/orbital/ui/dialogs/ConstructionInfoDialog.java")).contains("cat == Category.distribution"),
            "distribution must be offered in the construction info");

        //placing the first item/liquid transport tile offers finished constructions as
        //destinations and queues the auto-built line to the chosen one
        String mobile = read(Paths.get("../../core/src/orbital/input/MobileInput.java"));
        assertTrue(mobile.contains("TransportDestinationDialog") && mobile.contains("autoTransportLine"),
            "the first transport tile must open the destination menu");
        String handler = read(Paths.get("../../core/src/orbital/input/InputHandler.java"));
        assertTrue(handler.contains("TransportRoute.find("), "automatic lines must use the transport route planner");
        assertTrue(handler.contains("block instanceof Conveyor || block instanceof Conduit || block instanceof Duct"),
            "only straight item/liquid line blocks trigger the menu");
        //desktop (x86) opens the same menu on a single-tile click, with its own free pick
        String desktop = read(Paths.get("../../core/src/orbital/input/DesktopInput.java"));
        assertTrue(desktop.contains("TransportDestinationDialog") && desktop.contains("pendingTransportStart"),
            "desktop must offer destinations for a single transport tile too");

        //the blocks themselves must not be hidden at load time either
        String blocks = read(Paths.get("../../core/src/orbital/content/Blocks.java"));
        assertTrue(!blocks.contains("hideDistributionBlocks"), "distribution blocks must not be hidden at load");

        String dialog = read(Paths.get("../../core/src/orbital/ui/dialogs/TransportDestinationDialog.java"));
        assertTrue(dialog.contains("ConstructBuild"), "only finished constructions may be destinations");
        assertTrue(dialog.contains("transport.destination.title"), "the destination menu needs its title");
        //with no finished construction to connect to, a free map tap must still end the line
        assertTrue(dialog.contains("transport.destination.free"), "the menu must offer a free destination");
        assertTrue(dialog.contains("cont.add(panel).align(Align.center)"),
            "the destination panel must be centred over the opaque theme backdrop (no photo behind it)");
        assertTrue(dialog.contains("Actions.scaleTo(1f, 1f, 0.25f, Interp.swingOut)"),
            "the destination panel must scale in with an animation");
        assertTrue(dialog.contains("t.getBackground() == getStyle().stageBackground"),
            "the poster stage backdrop must be emptied (game visible behind the panel, no photo)");
        assertTrue(mobile.contains("pendingTransportStart"), "the free destination must arm a pending line pick");
    }

    @Test
    void planetsTurnSlowlyInThePlanetDialog(){
        String planet = read(Paths.get("../../core/src/orbital/type/Planet.java"));
        assertTrue(planet.contains("visualTimeOffset"), "planets need a visual clock offset for the dialog");
        assertTrue(planet.contains("visualSeconds()"), "rotation and orbit must read the visual clock");

        String dialog = read(Paths.get("../../core/src/orbital/ui/dialogs/PlanetDialog.java"));
        assertTrue(dialog.contains("planet.visualTimeOffset += delta * 10f"),
            "the dialog must advance the visual clock while it is shown");
    }

    @Test
    void kriosSystemExistsAsVisualOnlyTwilightWorld(){
        for(String locale : new String[]{"", "_pt_BR", "_pt_PT"}){
            Set<String> localeKeys = keysFor(locale);
            assertTrue(localeKeys.contains("planet.krios.name"), "missing krios name in bundle" + locale);
            assertTrue(localeKeys.contains("planet.krios-0.name"), "missing krios-0 name in bundle" + locale);
            assertTrue(localeKeys.contains("planet.krios-0.description"), "missing krios-0 description in bundle" + locale);
        }

        String planets = read(Paths.get("../../core/src/orbital/content/Planets.java"));
        assertTrue(planets.contains("new Planet(\"krios\", null"), "Krios must be its own solar-system root");
        assertTrue(planets.contains("new Planet(\"krios-0\", krios"), "Krios-0 must orbit the Krios dwarf");
        assertTrue(planets.contains("tidalLock = true"), "Krios-0 must keep the same face to its star");
        assertTrue(planets.contains("new WorldMesh(this, WorldBiome.dusk)"), "Krios-0 uses the dusk world surface");

        String surface = read(Paths.get("../../core/assets/shaders/worldsurface.frag"));
        assertTrue(surface.contains("u_mode == 8") && surface.contains("daylight"),
            "the dusk surface needs its day, night and terminator colours");

        assertTrue(planets.contains("new Planet(\"krios-0\", krios, 1.05f, 1)"), "Krios-0 has a 32-sector grid for its campaign");
        assertTrue(planets.contains("new orbital.maps.generators.KriosPlanetGenerator()"), "Krios-0 needs its themed sector generator");
        assertFalse(planets.contains("mapView = true;\n            tidalLock"), "Krios-0 is landable now, not just viewable");

        String presets = read(Paths.get("../../core/src/orbital/content/SectorPresets.java"));
        assertTrue(presets.contains("new SectorPreset(\"twilightLanding\", krios0"), "Krios needs a landing preset");
        assertTrue(presets.contains("new SectorPreset(\"terminus\", krios0") && presets.contains("isLastSector = true"), "Krios needs a final sector");
        assertTrue(presets.contains("new KriosSectorGenerator(sector)"), "Krios presets use the themed generator");

        String spawns = read(Paths.get("../../core/src/orbital/game/SpawnGroup.java"));
        assertTrue(spawns.contains("Waves.stellarVariant(type)"), "Krios waves must spawn stellar brood variants");

        String waves = read(Paths.get("../../core/src/orbital/game/Waves.java"));
        assertTrue(waves.contains("stellarVariant(UnitType"), "Waves needs the base-to-brood variant mapping");

        for(String locale : new String[]{"", "_pt_BR", "_pt_PT"}){
            Set<String> localeKeys = keysFor(locale);
            for(String preset : new String[]{"twilightLanding", "emberDunes", "frostfall", "slagWorks", "theLongDusk", "terminus"}){
                assertTrue(localeKeys.contains("sector." + preset + ".name"), "missing sector name " + preset + " in bundle" + locale);
            }
        }

        //terminus final boss: enlarged broodmother with its own sprite and preset-only spawn
        String unitTypes = read(Paths.get("../../core/src/orbital/content/UnitTypes.java"));
        assertTrue(unitTypes.contains("terminusBroodmother") && unitTypes.contains("\"terminus-broodmother\""), "Krios needs the terminus broodmother boss type");
        assertTrue(unitTypes.contains("EmberNovaAbility"), "the broodmother needs its ember nova mechanic");
        assertTrue(presets.contains("terminusBroodmother"), "the broodmother must spawn from the terminus preset");
        assertTrue(java.nio.file.Files.isRegularFile(Paths.get("../../core/assets-raw/sprites/units/terminus-broodmother.png")), "the broodmother needs its own sprite");
        assertTrue(keysFor("").contains("unit.terminus-broodmother.name"), "missing broodmother name in bundle");
        assertTrue(java.nio.file.Files.isRegularFile(Paths.get("../../core/assets/music/broodmother.ogg")), "missing broodmother boss loop");
        assertTrue(java.nio.file.Files.isRegularFile(Paths.get("../../core/assets/music/kriosEmber.ogg")), "missing krios ember loop");
        assertTrue(java.nio.file.Files.isRegularFile(Paths.get("../../core/assets/music/coldIronMaw.ogg")), "missing cold iron maw loop");
        assertTrue(read(Paths.get("../../core/src/orbital/audio/SoundControl.java")).contains("Musics.coldIronMaw"), "the cold iron maw loop must join the dark rotation");
        String soundControl = read(Paths.get("../../core/src/orbital/audio/SoundControl.java"));
        assertTrue(soundControl.contains("Musics.broodmother"), "the broodmother loop must join the boss music");
        assertTrue(planets.contains("Musics.kriosEmber"), "krios-0 must carry the ember ambient loop");

        assertTrue(planets.contains("corona = true"), "the dying dwarf needs a corona halo to read as a star");
        String renderer = read(Paths.get("../../core/src/orbital/graphics/g3d/PlanetRenderer.java"));
        assertTrue(renderer.contains("planet.corona"), "the renderer must draw the corona for corona planets");
    }

    @Test
    void layoutDecidesOrientationIgnoringTheDeviceWhenExplicit(){
        //auto follows the detected ABI: ARM portrait, x86 landscape
        assertFalse(UiLayoutPreference.isLandscape(UiLayoutPreference.auto, false));
        assertTrue(UiLayoutPreference.isLandscape(UiLayoutPreference.auto, true));
        //explicit choices ignore the device detection
        assertFalse(UiLayoutPreference.isLandscape(UiLayoutPreference.arm, true));
        assertTrue(UiLayoutPreference.isLandscape(UiLayoutPreference.x86, false));
        assertTrue(UiLayoutPreference.isLandscape(UiLayoutPreference.landscape, false));
    }

    @Test
    void horizontalKeepsTheTouchInterface(){
        for(boolean x86Device : new boolean[]{false, true}){
            assertFalse(UiLayoutPreference.usesDesktop(UiLayoutPreference.arm, x86Device));
            assertFalse(UiLayoutPreference.usesDesktop(UiLayoutPreference.landscape, x86Device));
            assertTrue(UiLayoutPreference.usesDesktop(UiLayoutPreference.x86, x86Device));
            assertEquals(x86Device, UiLayoutPreference.usesDesktop(UiLayoutPreference.auto, x86Device));
        }
    }

    @Test
    void theDialogRegistersTheLayoutSwitchForEveryPlatform(){
        String source = read(dialog);

        assertTrue(source.contains("advancedgraphics.pref(new SettingsTable.OptionsSetting(UiLayoutPreference.key"),
            "the layout switch must live in Advanced Graphics");
        assertTrue(source.contains("bundle.get(\"settings.uilayout.restart\")"),
            "changing the layout must warn that a restart is required");
        assertFalse(Pattern.compile("if\\(!mobile\\)\\{\\s*menu\\.button\\(\"@settings.advancedgraphics\"", Pattern.DOTALL)
            .matcher(source).find(), "the ARM layout must be able to reach Advanced Graphics to switch back");
        assertFalse(source.contains("checkPref(\"landscape\""),
            "the legacy lock-landscape row is gone; the layout in Advanced Graphics owns the rotation");
    }

    @Test
    void theDialogRegistersTheRowForDesktopOnly(){
        String source = read(dialog);

        assertTrue(source.contains("advancedgraphics.rebuild()"), "the new table has to be rebuilt on resize");
        assertTrue(source.contains("@settings.advancedgraphics"), "the menu must offer the new area");
        assertTrue(source.contains("advancedgraphics.pref(new SettingsTable.OptionsSetting("), "the area must register the renderer row");
        assertTrue(source.contains("RendererPreference.key"), "the row must use the shared preference key");

        //Vulkan is desktop-only, so the row sits behind a platform guard with no other block in it
        assertTrue(Pattern.compile("if\\(!mobile\\)\\{[^{}]*?advancedgraphics\\.pref", Pattern.DOTALL)
        .matcher(source).find(), "the renderer row must be registered for desktop only");
    }

    private static Set<String> keysFor(String locale){
        Set<String> localeKeys = new HashSet<>();
        Path file = bundles.resolve("bundle" + locale + ".properties");
        assertTrue(Files.isRegularFile(file), "missing bundle " + file);

        try{
            for(String line : Files.readAllLines(file, StandardCharsets.UTF_8)){
                int split = line.indexOf('=');
                if(split > 0) localeKeys.add(line.substring(0, split).trim());
            }
        }catch(Exception e){
            throw new AssertionError("cannot read " + file, e);
        }
        return localeKeys;
    }

    private static String value(String key){
        return read(bundles.resolve("bundle.properties")).lines()
        .map(line -> line.split("=", 2))
        .filter(parts -> parts.length == 2 && parts[0].trim().equals(key))
        .map(parts -> parts[1].trim())
        .findFirst().orElseThrow(() -> new AssertionError("missing bundle entry: " + key));
    }

    private static String read(Path file){
        try{
            assertTrue(Files.isRegularFile(file), "missing file " + file);
            return Files.readString(file, StandardCharsets.UTF_8);
        }catch(Exception e){
            throw new AssertionError("cannot read " + file, e);
        }
    }
}
