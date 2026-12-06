import org.junit.jupiter.api.*;

import orbital.net.EosBridge;
import orbital.net.EosIdentityBridge;

import java.lang.reflect.Field;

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
        clearPending();
    }

    @AfterEach
    void restoreEosState() throws Exception{
        setLibraryLoaded(false);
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

    private static void clearPending() throws Exception{
        for(String name : new String[]{"pendingAuthCode", "pendingDisplayName", "pendingSuccess", "pendingError"}){
            Field field = EosIdentityBridge.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, null);
        }
    }

    private static void setLibraryLoaded(boolean value) throws Exception{
        Field field = EosBridge.class.getDeclaredField("libraryLoaded");
        field.setAccessible(true);
        field.set(null, value);
    }

    private static String pendingCode() throws Exception{
        Field field = EosIdentityBridge.class.getDeclaredField("pendingAuthCode");
        field.setAccessible(true);
        return (String)field.get(null);
    }
}