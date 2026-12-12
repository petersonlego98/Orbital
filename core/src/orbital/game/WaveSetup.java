package orbital.game;

import arc.*;
import arc.math.*;
import arc.struct.*;
import orbital.type.*;
import orbital.type.unit.ErekirUnitType;

import static orbital.Vars.*;

/** Air-wave defense setup of the Novidades test mode: manual waves, wave rules and the started flag. */
public final class WaveSetup{
    /** Delay written to the wave clock, in ticks. Waves are manual, so this is only a safety gap. */
    public static final float waveSpacing = 45f * 60f;
    /** Difficulty used to build the base air-only wave progression. */
    public static final float waveDifficulty = 0.55f;

    /** True once the air-wave defense has started. */
    public static boolean wavesStarted;

    /**
     * Starts the defense phase: fills the rules with air-only spawn groups and hands the wave
     * control to the player. Nothing arrives on its own - the play button in the HUD is the only
     * thing that calls a wave.
     */
    public static boolean beginWaves(){
        if(!TestNewFeaturesMode.active() || wavesStarted || TestNewFeaturesMode.playerUnit() == null) return false;

        configureWaveRules(state.rules);

        state.wave = 1;
        //keep the clock above zero; Logic only fires an automatic wave once it reaches zero
        state.wavetime = waveSpacing;

        TestNewFeaturesMode.selectedType = TestNewFeaturesMode.playerUnit().type;
        TestNewFeaturesMode.setupOpen = false;
        wavesStarted = true;
        NovidadesSave.save();
        return true;
    }

    /** Applies the air-only rules used by the defense, leaving the wave timer off. */
    public static void configureWaveRules(Rules rules){
        rules.spawns = airWaveGroups();
        rules.waves = true;
        //manual waves: the timer must stay off, or groups would arrive without the player asking
        rules.waveTimer = false;
        rules.waveSending = true;
        rules.waitEnemies = true;
        rules.waveSpacing = waveSpacing;
        rules.airUseSpawns = true;
        rules.hideSpawns = false;
    }

    /**
     * @return the air wave progression: the engine's air-only generator plus one late group
     * for each visible Erekir air unit, so the defense covers both planets' air fleets.
     */
    public static Seq<SpawnGroup> airWaveGroups(){
        Seq<SpawnGroup> groups = Waves.generate(waveDifficulty, new Rand(), false, true);

        Seq<UnitType> erekirAir = content.units().select(type ->
            type.flying && !type.isHidden() && type instanceof ErekirUnitType);
        erekirAir.sort((a, b) -> Float.compare(a.health, b.health));

        int index = 0;
        for(UnitType type : erekirAir){
            int tier = index++;
            groups.add(new SpawnGroup(type){{
                begin = 4 + tier * 2;
                spacing = 3;
                unitAmount = 1;
                unitScaling = 18f;
                max = 3;
                shields = tier * 40f;
                shieldScaling = 20f;
            }});
        }

        return groups;
    }

}
