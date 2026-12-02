import orbital.service.ServiceFlags;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/** Optional external services must stay off unless a launcher explicitly opts in. */
public class ServiceFlagsTest{

    @BeforeEach
    @AfterEach
    void clear(){
        System.clearProperty("orbital.service.cloudflare");
        System.clearProperty("orbital.service.supabase");
        System.clearProperty("orbital.service.eos");
    }

    @Test
    void allServicesAreOffByDefault(){
        assertFalse(ServiceFlags.cloudflare());
        assertFalse(ServiceFlags.supabase());
        assertFalse(ServiceFlags.eos());
        assertFalse(ServiceFlags.any(), "a fresh build must not contact any external service");
    }

    @Test
    void flagsCanBeEnabledIndividually(){
        System.setProperty("orbital.service.eos", "true");
        assertTrue(ServiceFlags.eos());
        assertTrue(ServiceFlags.any());
        assertFalse(ServiceFlags.cloudflare());
        assertFalse(ServiceFlags.supabase());
    }

    @Test
    void onlyTheLiteralTrueEnablesAService(){
        System.setProperty("orbital.service.supabase", "yes");
        assertFalse(ServiceFlags.supabase());
        System.setProperty("orbital.service.supabase", "TRUE");
        assertTrue(ServiceFlags.supabase());
    }
}
