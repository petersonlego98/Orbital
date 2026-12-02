import arc.Core;
import arc.util.serialization.Jval;
import orbital.game.NovidadesSave;
import orbital.game.TestNewFeaturesMode;
import org.junit.jupiter.api.*;

import java.nio.charset.StandardCharsets;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the configuration that the Play Games cloud save carries. The snapshot must contain
 * the Novidades session and nothing else: campaign saves stay local. It also verifies that the
 * configuration survives a game update: an older format is migrated, a newer one is refused, and
 * a corrupted file falls back to the backup.
 */
public class NovidadesSaveTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void clean(){
        NovidadesSave.file().delete();
        NovidadesSave.backupFile().delete();
        NovidadesSave.rejectedFile().delete();
    }

    @Test
    void configurationLivesOutsideTheCampaignSaveDirectory(){
        assertNotEquals(saveDirectory, NovidadesSave.file().parent(),
            "the Novidades configuration must never show up as a campaign save slot");
        assertTrue(NovidadesSave.file().path().startsWith(Core.settings.getDataDirectory().path()),
            "the configuration belongs to the data directory, not to the save list");
    }

    @Test
    void sessionIsNotPersistedOutsideTheNovidadesMode(){
        assertFalse(TestNewFeaturesMode.active());
        NovidadesSave.save();
        assertFalse(NovidadesSave.exists(),
            "only the Novidades session may be written: the campaign saves are not part of it");
    }

    @Test
    void validConfigurationIsStoredAndReadBack(){
        String json = "{\"version\":2,\"hull\":\"mono\",\"waves\":true,\"wave\":3}";
        assertTrue(NovidadesSave.write(json.getBytes(StandardCharsets.UTF_8)));
        assertTrue(NovidadesSave.exists());
        assertEquals(json, new String(NovidadesSave.read(), StandardCharsets.UTF_8));
    }

    @Test
    void brokenPayloadNeverReplacesAGoodConfiguration(){
        String good = "{\"version\":2,\"hull\":\"mono\",\"wave\":2}";
        assertTrue(NovidadesSave.write(good.getBytes(StandardCharsets.UTF_8)));

        assertFalse(NovidadesSave.write("{not json".getBytes(StandardCharsets.UTF_8)),
            "a broken cloud payload must be refused");
        assertFalse(NovidadesSave.write(new byte[0]));
        assertFalse(NovidadesSave.write(null));

        assertEquals(good, new String(NovidadesSave.read(), StandardCharsets.UTF_8),
            "the working configuration must survive a broken download");
    }

    @Test
    void configurationFromANewerBuildIsRefused(){
        String good = "{\"version\":2,\"hull\":\"mono\"}";
        assertTrue(NovidadesSave.write(good.getBytes(StandardCharsets.UTF_8)));

        String future = "{\"version\":" + (NovidadesSave.version + 1) + ",\"hull\":\"unknown\"}";
        assertFalse(NovidadesSave.write(future.getBytes(StandardCharsets.UTF_8)),
            "a configuration this build cannot read must not replace a usable one");
        assertEquals(good, new String(NovidadesSave.read(), StandardCharsets.UTF_8));

        assertTrue(NovidadesSave.rejectedFile().exists(), "the refused payload must be kept aside");
        assertEquals(future, new String(NovidadesSave.rejectedFile().readBytes(), StandardCharsets.UTF_8));
    }

    @Test
    void configurationFromANewerBuildIsNeverUploaded(){
        String future = "{\"version\":" + (NovidadesSave.version + 1) + ",\"hull\":\"unknown\"}";
        NovidadesSave.file().writeString(future);

        assertNull(NovidadesSave.read(),
            "sending a newer format to the cloud would break the older devices");
    }

    @Test
    void legacyConfigurationIsMigratedToTheCurrentFormat(){
        //the first format had no version marker at all
        NovidadesSave.file().writeString("{\"hull\":\"mono\",\"wave\":4}");

        Jval data = NovidadesSave.configuration();
        assertNotNull(data, "a configuration from an older build must be migrated, not dropped");
        assertEquals(NovidadesSave.version, data.getInt("version", 0));
        assertEquals("mono", data.getString("hull"));

        assertEquals(NovidadesSave.version,
            NovidadesSave.configuration().getInt("version", 0),
            "the upgraded configuration must be written back to disk");
    }

    @Test
    void corruptedFileFallsBackToTheBackup(){
        String good = "{\"version\":2,\"hull\":\"mono\"}";
        assertTrue(NovidadesSave.write(good.getBytes(StandardCharsets.UTF_8)));

        String next = "{\"version\":2,\"hull\":\"flare\"}";
        assertTrue(NovidadesSave.write(next.getBytes(StandardCharsets.UTF_8)));
        assertTrue(NovidadesSave.backupFile().exists(), "the previous configuration must be kept");

        //a truncated write, or a device that died mid-save
        NovidadesSave.file().writeString("{\"hull\":");

        assertEquals(good, new String(NovidadesSave.read(), StandardCharsets.UTF_8),
            "the backup must answer when the main file is broken");
        assertNotNull(NovidadesSave.configuration());
    }
}
