import org.junit.jupiter.api.*;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/** Contracts for the EOS lobby, P2P and relay flow. */
public class EosLobbyTest{

    @Test
    void nativeBridgeExposesLobbyAndP2pCalls() throws Exception{
        String bridge = source("core/src/orbital/net/EosBridge.java");
        String native_ = source("android/jni/eos_bridge.cpp");
        assertTrue(bridge != null && native_ != null, "EOS sources not reachable from this working directory");

        assertTrue(bridge.contains("nativeCreateLobby(int maxPlayers)"), "the bridge must expose lobby creation");
        assertTrue(bridge.contains("nativeJoinLobby(String lobbyId)"), "the bridge must expose lobby joining");
        assertTrue(bridge.contains("nativeLobbyMembers()"), "the bridge must expose the member list");

        assertTrue(native_.contains("#include \"eos_lobby.h\""), "the native build needs the lobby header");
        assertTrue(native_.contains("EOS_Platform_GetLobbyInterface"), "the lobby interface must be created on init");
        assertTrue(native_.contains("EOS_Lobby_CreateLobby"), "the native side must create lobbies");
        assertTrue(native_.contains("EOS_Lobby_JoinLobbyById"), "the native side must join lobbies by ID");
        assertTrue(native_.contains("EOS_LobbyDetails_GetMemberByIndex"), "the member list must be readable");
    }

    @Test
    void p2pKeepsRelaysAllowed() throws Exception{
        String native_ = source("android/jni/eos_bridge.cpp");
        assertTrue(native_ != null, "native source not reachable from this working directory");

        assertTrue(native_.contains("EOS_P2P_SetRelayControl"), "relay control must be configured");
        assertTrue(native_.contains("EOS_RC_AllowRelays"), "relays must stay allowed: they are the fallback for 4G/CGNAT");
        assertTrue(native_.contains("EOS_P2P_SendPacket"), "P2P packets must be sent");
        assertTrue(native_.contains("EOS_P2P_ReceivePacket"), "P2P packets must be received");
    }

    @Test
    void lobbyManagerAndProviderAreWired() throws Exception{
        String lobbies = source("core/src/orbital/net/EosLobbies.java");
        String provider = source("core/src/orbital/net/EosNetProvider.java");
        assertTrue(lobbies != null && provider != null, "EOS sources not reachable from this working directory");

        assertTrue(lobbies.contains("public static boolean create("), "the lobby manager must create lobbies");
        assertTrue(lobbies.contains("public static boolean join("), "the lobby manager must join lobbies");
        assertTrue(lobbies.contains("public static void poll()"), "the lobby manager must fire the pending callbacks");
        assertTrue(lobbies.contains("nativeLobbyOwner()"), "the owner PUID is the P2P address");

        assertTrue(provider.contains("EosLobbies.poll()"), "the EOS tick must drive the lobby callbacks");
        assertTrue(provider.contains("PREFIX + puid"), "P2P connections must address the remote PUID");
    }

    @Test
    void theLobbyLivesInTheBattleRoyaleSetup() throws Exception{
        String setup = source("core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java");
        String mode = source("core/src/orbital/game/BattleRoyaleMode.java");
        String host = source("core/src/orbital/ui/dialogs/HostDialog.java");
        String join = source("core/src/orbital/ui/dialogs/JoinDialog.java");
        String bundle = source("core/assets/bundles/bundle_pt_BR.properties");
        assertTrue(setup != null && mode != null && host != null && join != null && bundle != null,
            "sources not reachable from this working directory");

        //the lobby is created after the player count is chosen, inside the battle-royale setup
        assertTrue(setup.contains("EosLobbies.create(players"), "the lobby must be sized with the chosen player count");
        assertTrue(setup.contains("EosLobbies.join("), "the setup must also join an existing lobby");
        assertTrue(setup.contains("EosNetProvider.PREFIX + owner"), "joining must connect to the owner PUID");
        assertTrue(setup.contains("@mode.battleRoyale.setup.join"), "the setup needs the join option");
        assertTrue(mode.contains("startHostedMatch("), "the mode needs a hosted match for real players");

        //the generic host and join dialogs must not grow a second lobby entry point
        assertFalse(host.contains("EosLobbies.create("), "the lobby does not belong to the generic host dialog");
        assertFalse(join.contains("EosLobbies.join("), "the lobby does not belong to the generic join dialog");

        assertTrue(bundle.contains("eos.lobby.created ="), "the pt-BR bundle needs the lobby labels");
        assertTrue(bundle.contains("eos.lobby.id ="), "the pt-BR bundle needs the lobby ID label");
        assertTrue(bundle.contains("mode.battleRoyale.setup.join ="), "the pt-BR bundle needs the join option");
    }

    @Test
    void aFailedEosLoginCanBeRetriedAndShowsWhy() throws Exception{
        String setup = source("core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java");
        String auth = source("core/src/orbital/net/EosIdentityBridge.java");
        assertTrue(setup != null && auth != null, "sources not reachable from this working directory");

        assertTrue(auth.contains("lastLoginError()"), "the auth bridge must expose the failure reason");
        assertTrue(setup.contains("signInRequested = false"), "a failed wait must allow another sign-in attempt");
        assertTrue(setup.contains("EosIdentityBridge.lastLoginError()"), "the setup must show the real EOS error");
    }

    @Test
    void theHostedServerOpensInsideTheLoadedMatch() throws Exception{
        String setup = source("core/src/orbital/ui/dialogs/BattleRoyalePreSetupDialog.java");
        String mode = source("core/src/orbital/game/BattleRoyaleMode.java");
        String server = source("core/src/orbital/core/NetServer.java");
        assertTrue(setup != null && mode != null && server != null, "sources not reachable from this working directory");

        //NetServer closes a server left in the menu, so the host opens only after the map loaded
        assertTrue(mode.contains("openPendingServer();"), "the hosted server must open from the new-game hook");
        assertTrue(mode.contains("BattleRoyaleTeamAssigner.reserve(player.uuid()"), "the host must occupy its own slot");
        assertTrue(mode.contains("BattleRoyaleTeamAssigner.reset()"), "slots must not leak between hosted matches");
        assertTrue(server.contains("if(net.server() && state.isMenu()){"), "the delayed close must recheck the state");

        //the lobby only exists once the server is open, and its ID can be copied
        assertTrue(setup.indexOf("startHostedMatch(") < setup.indexOf("EosLobbies.create("), "the lobby is created after hosting");
        String invite = source("core/src/orbital/ui/dialogs/EosLobbyInviteDialog.java");
        assertTrue(invite != null && invite.contains("Core.app.setClipboardText(lobbyId)"), "the lobby ID must be copyable");
        assertFalse(setup.contains("\"@eos.lobby.created\\n\""), "a '@key' followed by text is not translated");
    }

    /** @return a project source file, walking upward from the test working directory. */
    private static String source(String relative) throws Exception{
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return java.nio.file.Files.readString(file.toPath());
        }
        return null;
    }
}
