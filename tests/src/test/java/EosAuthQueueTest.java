import org.junit.jupiter.api.*;

import orbital.net.EosBridge;
import orbital.net.EosIdentityBridge;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Play Games auth code is single-use and can arrive before the EOS platform exists
 * (it is created on the first game frame). These tests guard the queue that prevents the
 * login from being lost to that startup race, plus the immediate exchange that replaces the
 * queue when the proprietary SDK is not bundled at all.
 */
public class EosAuthQueueTest{

    @BeforeEach
    void pretendTheEosSdkIsBundled() throws Exception{
        //Without the bundled SDK the bridge exchanges the code immediately, so the queue
        //contract can only be exercised with the library present.
        setLibraryLoaded(true);
        //only a configured platform is ever created, so only then is the code worth queuing
        setConfigured(true);
        EosIdentityBridge.setPlatformUnavailable(false);
        clearPending();
    }

    @AfterEach
    void restoreEosState() throws Exception{
        setLibraryLoaded(false);
        setConfigured(false);
        EosIdentityBridge.setPlatformUnavailable(false);
        clearPending();
    }

    @Test
    void authCodeIsQueuedWhenEosIsNotReady() throws Exception{
        //The EOS SDK is bundled but its platform does not exist yet: the library reports
        //loaded and unauthenticated, exactly like the first game frame.
        EosIdentityBridge.tokenExchangeUrl = "http://127.0.0.1:1/token";
        EosIdentityBridge.signInWithGoogle("Tester", "one-time-code", null, null);

        assertEquals("one-time-code", pendingCode());
    }

    @Test
    void flushPendingKeepsTheCodeUntilThePlatformIsReady() throws Exception{
        EosIdentityBridge.tokenExchangeUrl = "http://127.0.0.1:1/token";
        EosIdentityBridge.signInWithGoogle("Tester", "another-code", null, null);

        assertDoesNotThrow(EosIdentityBridge::flushPending);
        assertEquals("another-code", pendingCode());
    }

    @Test
    void authCodeIsNotQueuedWhenTheEosSdkIsMissing() throws Exception{
        setLibraryLoaded(false);
        EosIdentityBridge.tokenExchangeUrl = "http://127.0.0.1:1/token";
        EosIdentityBridge.signInWithGoogle("Tester", "no-sdk-code", null, null);

        //With no SDK the platform is never created, so the single-use code must not sit in
        //the queue: it goes straight to the token exchange that signs the player into the
        //cloud account. The exchange itself fails here (nothing listens on port 1); only the
        //routing is under test.
        assertNull(pendingCode());
    }

    @Test
    void authCodeIsNotQueuedWhenThePlatformCannotBeCreated() throws Exception{
        //A stub library (32-bit ABIs, SDK not provisioned) loads fine but its init always fails:
        //the platform will never exist, so the code goes to the cloud-only exchange.
        EosIdentityBridge.setPlatformUnavailable(true);
        EosIdentityBridge.tokenExchangeUrl = "http://127.0.0.1:1/token";
        EosIdentityBridge.signInWithGoogle("Tester", "stub-code", null, null);

        assertNull(pendingCode());
    }

    @Test
    void aQueuedCodeIsReleasedOnceThePlatformIsKnownToBeUnavailable() throws Exception{
        EosIdentityBridge.tokenExchangeUrl = "http://127.0.0.1:1/token";
        EosIdentityBridge.signInWithGoogle("Tester", "early-code", null, null);
        assertEquals("early-code", pendingCode());

        EosIdentityBridge.setPlatformUnavailable(true);
        EosIdentityBridge.flushPending();

        assertNull(pendingCode());
    }

    @Test
    void displayNameFitsTheEosLimit(){
        assertEquals("Tester", EosIdentityBridge.sanitizeDisplayName("[#ff0000]Tester"));
        assertEquals("Orbital", EosIdentityBridge.sanitizeDisplayName("  "));
        String longName = EosIdentityBridge.sanitizeDisplayName("a".repeat(40));
        assertEquals(EosIdentityBridge.displayNameMaxLength, longName.length());
        //multi-byte characters are cut on a code point boundary, within the byte budget
        String accented = EosIdentityBridge.sanitizeDisplayName("ç".repeat(40));
        assertTrue(accented.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= EosIdentityBridge.displayNameMaxLength);
    }

    @Test
    void missingGameClientSecretSkipsEosPlatform(){
        EosIdentityBridge.clientSecret = "";

        assertFalse(EosIdentityBridge.configured());
        assertFalse(EosIdentityBridge.init());
    }

    private static void clearPending() throws Exception{
        pendingRef().set(null);
    }

    @SuppressWarnings("unchecked")
    private static AtomicReference<Object> pendingRef() throws Exception{
        Field field = EosIdentityBridge.class.getDeclaredField("pending");
        field.setAccessible(true);
        return (AtomicReference<Object>)field.get(null);
    }

    private static void setConfigured(boolean value){
        String id = value ? "test" : "";
        EosIdentityBridge.productId = id;
        EosIdentityBridge.sandboxId = id;
        EosIdentityBridge.deploymentId = id;
        EosIdentityBridge.clientId = id;
        EosIdentityBridge.clientSecret = id;
    }

    private static void setLibraryLoaded(boolean value) throws Exception{
        Field field = EosBridge.class.getDeclaredField("libraryLoaded");
        field.setAccessible(true);
        field.set(null, value);
    }

    private static String pendingCode() throws Exception{
        Object login = pendingRef().get();
        if(login == null) return null;
        Field field = login.getClass().getDeclaredField("authCode");
        field.setAccessible(true);
        return (String)field.get(login);
    }
}
