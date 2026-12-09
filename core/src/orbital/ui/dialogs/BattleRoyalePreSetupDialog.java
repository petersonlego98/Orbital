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
    /** the Play Games sign-in was already requested for this attempt. */
    private boolean signInRequested;

    public BattleRoyalePreSetupDialog(){
        super("@mode.battleRoyale.setup.title");
        shouldPause = true;
        cont.top().center().margin(8f);

        //the dialog title already shows the heading; only the close control belongs in the header
        cont.table(header -> {
            header.add().growX();
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(44f).tooltip("@close");
        }).width(cw()).row();

        cont.add("@mode.battleRoyale.setup.players").style(Styles.outlineLabel)
            .left().width(cw()).wrap().padTop(6f).padBottom(6f).row();

        //four per row keeps all eight choices inside a phone's width
        cont.table(grid -> {
            grid.left();
            final TextButton[] buttons = new TextButton[9];
            for(int i = 1; i <= 8; i++){
                final int count = i;
                buttons[count] = grid.button(i + "x" + i, Styles.clearTogglet, () -> {
                    players = count;
                    for(int j = 1; j <= 8; j++){
                        if(buttons[j] != null) buttons[j].setChecked(j == count);
                    }
                }).size(56f, 44f).pad(3f).get();
                buttons[count].setChecked(i == players);
                if(i % 4 == 0) grid.row();
            }
        }).left().width(cw()).row();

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
            }).height(38f).growX().pad(3f).get();
            choice.row();
            toggles[1] = choice.button("@mode.battleRoyale.setup.wait", Styles.clearTogglet, () -> {
                bots = false;
                joinWithId = false;
                toggles[0].setChecked(false);
                toggles[1].setChecked(true);
                toggles[2].setChecked(false);
            }).height(38f).growX().pad(3f).get();
            choice.row();
            toggles[2] = choice.button("@mode.battleRoyale.setup.join", Styles.clearTogglet, () -> {
                joinWithId = true;
                bots = false;
                toggles[0].setChecked(false);
                toggles[1].setChecked(false);
                toggles[2].setChecked(true);
            }).height(38f).growX().pad(3f).get();
            toggles[0].setChecked(true);
        }).left().width(cw()).row();

        //the lobby ID field only matters when joining an existing match
        final TextField[] lobbyField = {null};
        cont.table(lobby -> {
            lobby.left();
            lobby.add("@eos.lobby.id").padRight(6f);
            lobbyField[0] = lobby.field("", text -> {}).grow().pad(4f).maxTextLength(128).get();
        }).left().width(cw()).visible(() -> joinWithId).row();

        cont.table(actions -> {
            actions.left();
            actions.button("@mode.battleRoyale.setup.confirm", Icon.play, this::confirm)
                .size(220f, 50f).pad(3f).visible(() -> !joinWithId);
            actions.button("@mode.battleRoyale.setup.join", Icon.units,
                () -> joinLobby(lobbyField[0].getText().trim()))
                .size(220f, 50f).pad(3f).visible(() -> joinWithId);
        }).left().width(cw()).padTop(12f).row();

        addCloseListener();
    }

    /** @return the content width in scene units, bounded so the column also fits phones. */
    private float cw(){
        return Mathf.clamp(Core.graphics.getWidth() / Scl.scl(1f) * 0.9f, 400f, 760f);
    }

    /** Starts the match: locally with bots, or hosted with an EOS lobby for real players. */
    private void confirm(){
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

        hide();
        withEosLogin(this::hostWithLobby);
    }

    /** Creates the lobby with the chosen player count and hosts the match for it. */
    private void hostWithLobby(){
        EosLobbies.create(players, lobbyId -> {
            BattleRoyaleMode.startHostedMatch(players, Core.settings.getInt("port", port));
            ui.showInfo("@eos.lobby.created\n" + lobbyId);
        }, error -> ui.showInfo("@eos.lobby.failed\n" + error));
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

        ui.loadfrag.show("@connecting");
        withEosLogin(() -> EosLobbies.join(lobbyId, id -> {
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
            ui.showInfo("@eos.lobby.failed\n" + error);
        }));
    }

    /** Runs the action once the player is signed in to Play Games and to EOS. */
    private void withEosLogin(Runnable action){
        if(EosLobbies.available()){
            action.run();
            return;
        }
        if(!service.canSignIn() || signInRequested){
            ui.showInfo("@eos.lobby.login");
            return;
        }

        signInRequested = true;
        ui.showInfo("@eos.lobby.signin");
        service.signIn(() -> Core.app.post(() -> waitForEosLogin(action, 0)));
    }

    /** Waits for the EOS Connect login that follows the Play Games sign-in. */
    private void waitForEosLogin(Runnable action, int attempt){
        if(EosLobbies.available()){
            action.run();
            return;
        }
        if(attempt >= 60){
            //a failed wait must not latch the dialog into "sign in" forever: allow another attempt
            signInRequested = false;
            String detail = EosIdentityBridge.lastLoginError();
            ui.showInfo("@eos.lobby.login" + (detail == null ? "" : "\n" + detail));
            return;
        }
        Time.runTask(0.25f, () -> waitForEosLogin(action, attempt + 1));
    }
}
