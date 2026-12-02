import org.junit.jupiter.api.*;

import orbital.net.EosIdentityBridge;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Play Games auth code is single-use and can arrive before the EOS platform exists
 * (it is created on the first game frame). These tests guard the queue that prevents the
 * login from being lost to that startup race.
 */
public class EosAuthQueueTest{

    @Test
    void authCodeIsQueuedWhenEosIsNotReady() throws Exception{
        //No orbital_eos native library on the JVM, so EosBridge.isAvailable() is false.
        EosIdentityBridge.tokenExchangeUrl = "http://localhost/token";
        EosIdentityBridge.signInWithGoogle("Tester", "one-time-code", null, null);

        assertEquals("one-time-code", pendingCode());
    }

    @Test
    void flushPendingKeepsTheCodeUntilThePlatformIsReady() throws Exception{
        EosIdentityBridge.tokenExchangeUrl = "http://localhost/token";
        EosIdentityBridge.signInWithGoogle("Tester", "another-code", null, null);

        assertDoesNotThrow(EosIdentityBridge::flushPending);
        assertEquals("another-code", pendingCode());
    }

    private static String pendingCode() throws Exception{
        Field field = EosIdentityBridge.class.getDeclaredField("pendingAuthCode");
        field.setAccessible(true);
        return (String)field.get(null);
    }
}
