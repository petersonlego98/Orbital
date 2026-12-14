package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.game.BattleRoyaleMode;
import orbital.gen.*;
import orbital.net.*;
import orbital.ui.*;

import static orbital.Vars.*;

/**
 * Pre-match setup for Battle Royale Multiplayer: chooses how many players take part, whether
 * empty slots are filled by bots, or whether the match is hosted for real players through an
 * EOS lobby. Follows the same close pattern as the other menus: X in the header, empty footer
 * and Escape/hardware back to leave.
 *
 * <p>The EOS lobby is created here, after the player count is chosen: the lobby is sized with
 * that count and its ID is the address the other players use to join over P2P.</p>
 */
public class BattleRoyalePreSetupDialog extends BaseDialog{
    private int players = 8;
    private boolean bots = true;
    private boolean joinWithId = false;
    /** the Play Games sign-in was already requested for this attempt; static because the menu builds a new dialog on every open. */
    private static boolean signInRequested;

    public BattleRoyalePreSetupDialog(){
        super("@mode.battleRoyale.setup.title");
        shouldPause = true;
        cont.top().margin(8f);

        //the dialog title already shows the heading; only the close control belongs in the header
        cont.table(header -> {
            header.add().growX();
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(44f).tooltip("@close");
        }).width(cw()).row();

        //a joining player gets the match size from the lobby, so the count is only asked of the host
        cont.collapser(section -> {
        section.left();
        section.add("@mode.battleRoyale.setup.players").style(Styles.outlineLabel)
            .left().width(cw()).wrap().padTop(6f).padBottom(6f).row();

        //four per row keeps all eight choices inside a phone's width
        section.table(grid -> {
            grid.left();
            final TextButton[] buttons = new TextButton[9];
            for(int i = 1; i <= 8; i++){
                final int count = i;
                buttons[count] = grid.button(String.valueOf(i), Styles.clearTogglet, () -> {
                    players = count;
                    for(int j = 1; j <= 8; j++){
                        if(buttons[j] != null) buttons[j].setChecked(j == count);
                    }
                }).size(56f, 44f).pad(3f).get();
                buttons[count].setChecked(i == players);
                if(i % 4 == 0) grid.row();
            }
        }).left().width(cw()).name(orbital.game.BattleRoyaleRoomTutorial.playersName).row();
        }, () -> !joinWithId).left().width(cw()).row();

        //one option per row: long labels must not run off the screen
        cont.table(choice -> {
            choice.left();
            final TextButton[] toggles = new TextButton[3];
            toggles[0] = choice.button("@mode.battleRoyale.setup.bots", Styles.clearTogglet, () -> {
                bots = true;
                joinWithId = false;
                toggles[0].setChecked(true);
                toggles[1].setChecked(false);
                toggles[2].setChecked(false);
                orbital.game.BattleRoyaleRoomTutorial.botsChosen();
            }).height(38f).growX().pad(3f).get();
            choice.row();
            toggles[1] = choice.button("@mode.battleRoyale.setup.wait", Styles.clearTogglet, () -> {
                bots = false;
                joinWithId = false;
                toggles[0].setChecked(false);
                toggles[1].setChecked(true);
                toggles[2].setChecked(false);
                //first time: "tap here" coach for hosting a room (see BattleRoyaleRoomTutorial)
                orbital.game.BattleRoyaleRoomTutorial.hostChosen();
            }).height(38f).growX().pad(3f).get();
            choice.row();
            toggles[2] = choice.button("@mode.battleRoyale.setup.join", Styles.clearTogglet, () -> {
                joinWithId = true;
                bots = false;
                toggles[0].setChecked(false);
                toggles[1].setChecked(false);
                toggles[2].setChecked(true);
                orbital.game.BattleRoyaleRoomTutorial.joinChosen();
            }).height(38f).growX().pad(3f).get();
            toggles[0].setChecked(true);
        }).left().width(cw()).row();

        //the lobby ID field only matters when joining an existing match
        final TextField[] lobbyField = {null};
        cont.table(lobby -> {
            lobby.left();
            lobby.add("@eos.lobby.id").padRight(6f);
            lobbyField[0] = lobby.field("", text -> {}).grow().pad(4f).maxTextLength(128)
                .name(orbital.game.BattleRoyaleRoomTutorial.codeName).get();
        }).left().width(cw()).visible(() -> joinWithId).row();

        cont.table(actions -> {
            actions.left();
            actions.button("@mode.battleRoyale.setup.confirm", Icon.play, this::confirm)
                .size(220f, 50f).pad(3f).visible(() -> !joinWithId).name(orbital.game.BattleRoyaleTutorial.confirmName);
            actions.button("@mode.battleRoyale.setup.join", Icon.units, () -> {
                orbital.game.BattleRoyaleRoomTutorial.joinPressed();
                joinLobby(lobbyField[0].getText().trim());
            }).size(220f, 50f).pad(3f).visible(() -> joinWithId).name(orbital.game.BattleRoyaleRoomTutorial.joinName);
        }).left().width(cw()).padTop(12f).row();

        addCloseListener();
        //first match: "tap here" coach towards the bot match (see BattleRoyaleTutorial)
        //room coaches (host / join) first: a leftover run must free the slot for the bot coach
        shown(orbital.game.BattleRoyaleRoomTutorial::preSetupShown);
        shown(orbital.game.BattleRoyaleTutorial::preSetupShown);
        hidden(orbital.game.BattleRoyaleTutorial::preSetupHidden);
        hidden(orbital.game.BattleRoyaleRoomTutorial::preSetupHidden);
    }

    /** @return the content width in scene units, bounded so the column also fits phones. */
    private float cw(){
        return Mathf.clamp(Core.graphics.getWidth() / Scl.scl(1f) * 0.9f, 400f, 760f);
    }

    /** Starts the match: locally with bots, or hosted with an EOS lobby for real players. */
    private void confirm(){
        orbital.game.BattleRoyaleTutorial.preSetupConfirmed(bots);
        orbital.game.BattleRoyaleRoomTutorial.preSetupConfirmed(bots);
        BattleRoyaleMode.setPlayers(players);
        BattleRoyaleMode.fillWithBots = bots;

        if(bots){
            hide();
            BattleRoyaleMode.start();
            return;
        }

        //real players: the EOS lobby is the meeting point and the match is hosted
        if(!EosBridge.isAvailable()){
            ui.showInfo("@eos.lobby.login");
            return;
        }

        //the count includes the host: a match that waits for real players needs room for one more
        if(players < 2){
            players = 2;
            BattleRoyaleMode.setPlayers(players);
        }

        hide();
        withName(() -> withEosLogin(this::hostWithLobby));
    }

    /** Hosting and joining need a player name, and this flow has no name field: ask for it here. */
    private void withName(Runnable action){
        if(!player.name.trim().isEmpty()){
            action.run();
            return;
        }
        ui.showTextInput("@name", "@noname", maxNameLength, "", text -> {
            String name = text.trim();
            if(name.isEmpty()){
                orbital.game.BattleRoyaleRoomTutorial.hostFailed();
                ui.showInfo("@noname");
                return;
            }
            player.name(name);
            Core.settings.put("name", name);
            action.run();
        });
    }

    /** Creates the lobby with the chosen player count and hosts the match for it. */
    private void hostWithLobby(){
        //the server opens first, inside the loaded match: a lobby is only created once there is a
        //host to reach, so a server that fails to open never leaves an orphan lobby behind
        BattleRoyaleMode.startHostedMatch(players, Core.settings.getInt("port", port),
            () -> EosLobbies.create(players, EosLobbyInviteDialog::show, BattleRoyalePreSetupDialog::abortHostedMatch),
            BattleRoyalePreSetupDialog::showLobbyError);
    }

    /** Without a lobby nobody can join over EOS: end the hosted match instead of leaving it waiting forever. */
    private static void abortHostedMatch(String error){
        if(net.server()) net.closeServer();
        if(!state.isMenu()) logic.reset();
        showLobbyError(error);
    }

    private static void showLobbyError(String error){
        orbital.game.BattleRoyaleRoomTutorial.hostFailed();
        ui.showInfo(Core.bundle.get("eos.lobby.failed") + error);
    }

    /** Joins an existing lobby and connects to its host over P2P. */
    private void joinLobby(String lobbyId){
        if(lobbyId == null || lobbyId.isEmpty()){
            ui.showInfo("@eos.lobby.id.empty");
            return;
        }
        if(!EosBridge.isAvailable()){
            ui.showInfo("@eos.lobby.login");
            return;
        }

        //the overlay is shown only once the login is done: it has no cancel button, and the
        //sign-in may fail or be cancelled without any callback
        //short room codes are upper case; the long IDs of older builds are kept as typed
        String id = lobbyId.length() <= 8 ? lobbyId.toUpperCase(java.util.Locale.ROOT) : lobbyId;
        withName(() -> withEosLogin(() -> {
            //this dialog is full screen: left open it covers the match the player has just joined
            hide();
            ui.loadfrag.show("@connecting");
            joinSignedIn(id);
        }));
    }

    private void joinSignedIn(String lobbyId){
        EosLobbies.join(lobbyId, id -> {
            String owner = EosLobbies.owner();
            if(owner.isEmpty()){
                ui.loadfrag.hide();
                ui.showInfo("@eos.lobby.noowner");
                return;
            }
            //the lobby carries the match size chosen by the host
            int maxMembers = EosLobbies.maxMembers();
            if(maxMembers > 0) BattleRoyaleMode.setPlayers(maxMembers);
            BattleRoyaleMode.installListener();
            ui.join.connect(EosNetProvider.PREFIX + owner, 0);
        }, error -> {
            ui.loadfrag.hide();
            showLobbyError(error);
        });
    }

    /** Runs the action once the player is signed in to Play Games and to EOS. */
    private void withEosLogin(Runnable action){
        if(EosLobbies.available()){
            action.run();
            return;
        }
        if(signInRequested){
            ui.showInfo("@eos.lobby.signin");
            return;
        }
        if(!service.canSignIn()){
            orbital.game.BattleRoyaleRoomTutorial.hostFailed();
            ui.showInfo("@eos.lobby.login");
            return;
        }

        signInRequested = true;
        ui.showInfo("@eos.lobby.signin");
        //GameService.signIn has no failure callback (a cancelled or failed Play Games prompt never
        //answers), so the wait starts now and its timeout is what ends a failed attempt
        String errorBefore = EosIdentityBridge.lastLoginError();
        service.signIn(null);
        waitForEosLogin(action, errorBefore, 0);
    }

    /** Waits for the EOS Connect login that follows the Play Games sign-in. */
    private void waitForEosLogin(Runnable action, String errorBefore, int attempt){
        if(EosLobbies.available()){
            signInRequested = false;
            action.run();
            return;
        }
        //a new terminal failure ends the wait at once; network errors of the token exchange are
        //retried by the bridge, so those still wait for the timeout
        String error = EosIdentityBridge.lastLoginError();
        boolean failed = error != null && !error.equals(errorBefore)
            && (error.startsWith("Play Games auth code") || error.startsWith("EOS Connect login failed"));
        //120 checks, 0.25 s apart: about 30 s for the prompt and the EOS login
        if(failed || attempt >= 120){
            //a failed wait must not latch the dialog into "sign in" forever: allow another attempt
            signInRequested = false;
            orbital.game.BattleRoyaleRoomTutorial.hostFailed();
            String detail = EosIdentityBridge.lastLoginError();
            ui.showInfo(Core.bundle.get("eos.lobby.login") + (detail == null ? "" : "\n" + detail));
            return;
        }
        //not Time.runTask: logic.reset() clears those, and starting any game would drop the wait silently
        Timer.schedule(() -> waitForEosLogin(action, errorBefore, attempt + 1), 0.25f);
    }
}
