package orbital.ui.dialogs;

import arc.*;
import arc.math.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.*;
import orbital.editor.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.net.EosLobbies;
import orbital.ui.DesktopLayout;

import static orbital.Vars.*;

public class PausedDialog extends BaseDialog{
    private MapProcessorsDialog processors = new MapProcessorsDialog();
    private SaveDialog save = new SaveDialog();
    private LoadDialog load = new LoadDialog();
    private CustomRulesDialog rulesDialog = new CustomRulesDialog();

    public PausedDialog(){
        super("@menu");
        shouldPause = true;

        clearChildren();
        add(titleTable).growX().row();

        stack(cont, new Table(t -> {
            t.bottom().left();
            float size = DesktopLayout.s(70f);
            t.button(Icon.book, () -> {
                Rules toEdit = Vars.state.rules.copy();
                rulesDialog.show(toEdit, () -> state.rules.copy());
                rulesDialog.hidden(() -> {
                    //apply rule changes only once it is hidden
                    Vars.state.rules = toEdit;
                    Call.setRules(toEdit);
                });
            }).size(size).tooltip("@customize").visible(() -> state.rules.allowEditRules && (net.server() || !net.active()))
                .get().resizeImage(size * 0.55f);
        })).grow().row();

        shown(() -> {
            rebuild();

            if(state.isCampaign()){
                state.getPlanet().saveStats();
            }
        });

        addCloseListener();
    }

    void rebuild(){
        cont.clear();
        if(state.isCampaign() && net.server()){
            cont.button("@colony.visitors", ColonyVisitorsDialog::open).colspan(2).height(52f).growX().row();
        }

        update(() -> {
            if(state.isMenu() && isShown()){
                hide();
            }
        });

        if(!mobile){
            float u = DesktopLayout.scale();
            float dw = Mathf.clamp(DesktopLayout.width() * 0.38f, 380f, 660f);
            float dh = Mathf.clamp(DesktopLayout.height() * 0.10f, 68f, 104f);
            float gap = DesktopLayout.s(5f);
            float fullWidth = dw * 2f + gap * 2f;

            if(steam){
                cont.check("@steam.friendsonly", !Core.settings.getBool("steampublichost2"), val -> {
                    Core.settings.put("steampublichost2", !val);
                    platform.updateLobby();
                }).colspan(2).left().with(c -> ui.addDescTooltip(c, "@steam.friendsonly.tooltip")).width(DesktopLayout.s(440f))
                    .visible(() -> net.server()).center().colspan(2).fillX().padBottom(DesktopLayout.s(10f)).row();
            }

            cont.defaults().width(dw).height(dh).pad(gap);

            boolean showObjective = state.rules.sector != null && state.rules.sector.preset != null && state.rules.sector.preset.description != null;

            if(showObjective){
                cont.button("@objective", Icon.info, () -> ui.fullText.show("@objective", state.rules.sector != null && state.rules.sector.preset != null ? state.rules.sector.preset.description : "oh dear"));
            }

            cont.button("@abandon", Icon.cancel, () -> ui.planet.abandonSectorConfirm(state.rules.sector, this::hide))
            .colspan(showObjective ? 1 : 2).width(showObjective ? dw : fullWidth)
            .disabled(b -> net.client() || state.gameOver).visible(() -> state.rules.sector != null).row();

            cont.button("@back", Icon.left, this::hide).name("back");
            cont.button("@settings", Icon.settings, ui.settings::show).name("settings");
            if(hasEosLobby()){
                cont.row();
                cont.button("@eos.lobby.id", Icon.copy, this::showLobbyInvite).colspan(2).width(fullWidth);
            }

            if(!state.isCampaign() && !state.isEditor()){
                cont.row();
                cont.button("@savegame", Icon.save, save::show);
                cont.button("@loadgame", Icon.upload, load::show).disabled(b -> net.active());
            }

            cont.row();

            //the button runs out of space when the editor button is added, so use the mobile text
            cont.button(state.isEditor() ? "@hostserver.mobile" : "@hostserver", Icon.host, () -> {
                if(net.server() && steam){
                    platform.inviteFriends();
                }else{
                    ui.host.show();
                }
            }).disabled(b -> !((steam && net.server()) || !net.active())).colspan(state.isEditor() ? 1 : 2).width(state.isEditor() ? dw : fullWidth)
                .update(e -> e.setText(net.server() && steam ? "@invitefriends" : state.isEditor() ? "@hostserver.mobile" : "@hostserver"));

            if(state.isEditor()){
                cont.button("@editor.worldprocessors", Icon.logic, () -> {
                    hide();
                    processors.show();
                });
            }

            cont.row();

            cont.button("@quit", Icon.exit, this::showQuitConfirm).colspan(2).width(fullWidth).update(s -> s.setText(control.saves.getCurrent() != null && control.saves.getCurrent().isAutosave() ? "@save.quit" : "@quit"));
            DesktopLayout.scaleTextButtons(cont, Mathf.clamp(u * 1.02f, 1.15f, 1.55f), dh * 0.55f);
        }else{
            cont.defaults().size(130f).pad(5);
            cont.buttonRow("@back", Icon.play, this::hide);
            cont.buttonRow("@settings", Icon.settings, ui.settings::show);

            if(!state.isCampaign() && !state.isEditor()){
                cont.buttonRow("@save", Icon.save, save::show);

                cont.row();

                cont.buttonRow("@load", Icon.download, () -> {
                    if(net.active()){
                        ui.database.show();
                    }else{
                        load.show();
                    }
                }).update(t -> {
                    Image image = (Image)t.getChildren().first();
                    image.setDrawable(net.active() ? Icon.book : Icon.download);
                    t.setText(net.active() ? "@database" : "@load");
                });
            }else if(state.isCampaign()){
                cont.buttonRow("@research", Icon.tree, ui.research::show);

                cont.row();

                cont.buttonRow("@planetmap", Icon.map, () -> {
                    hide();
                    ui.planet.show();
                });
            }else{
                cont.row();
            }

            cont.buttonRow("@hostserver.mobile", Icon.host, ui.host::show).disabled(b -> net.active());

            cont.buttonRow("@quit", Icon.exit, this::showQuitConfirm).update(s -> {
                s.setText(control.saves.getCurrent() != null && control.saves.getCurrent().isAutosave() ? "@save.quit" : "@quit");
                s.getLabelCell().growX().wrap();
            });

            if(hasEosLobby()){
                cont.row();
                cont.buttonRow("@eos.lobby.id", Icon.copy, this::showLobbyInvite);
            }

            //long labels ("Configurações") broke mid-word at the default font size in the
            //130-unit cells; shrink them so every pause label stays on one or two whole words
            cont.getChildren().each(child -> {
                if(child instanceof TextButton button) button.getLabel().setFontScale(0.6f);
            });
        }
    }

    private boolean hasEosLobby(){
        return (net.isEosClient() || net.server() && EosLobbies.ownsCurrentLobby()) && !EosLobbies.id().isEmpty();
    }

    private void showLobbyInvite(){
        if(hasEosLobby()) EosLobbyInviteDialog.show(EosLobbies.id());
    }

    void showQuitConfirm(){
        Runnable quit = () -> {
            runExitSave();
            hide();
        };

        if(confirmExit){
            ui.showConfirm("@confirm", "@quit.confirm", quit);
        }else{
            quit.run();
        }
    }

    public boolean checkPlaytest(){
        if(state.playtestingMap != null){
            //no exit save here
            var testing = state.playtestingMap;
            logic.reset();
            ui.editor.resumeAfterPlaytest(testing);
            return true;
        }
        return false;
    }

    public void runExitSave(){
        runExitSave(true);
    }

    public void runExitSave(boolean save){
        boolean wasClient = net.client();
        if(net.client()) netClient.disconnectQuietly();

        if(state.isEditor() && !wasClient){
            ui.editor.resumeEditing();
            return;
        }else if(checkPlaytest()){
            return;
        }

        if(control.saves.getCurrent() == null || !control.saves.getCurrent().isAutosave() || wasClient || state.gameOver || disableSave){
            logic.reset();
            return;
        }

        if(save){
            ui.loadAnd("@saving", () -> {
                try{
                    control.saves.getCurrent().save();
                }catch(Throwable e){
                    Log.err(e);
                    ui.showException("[accent]" + Core.bundle.get("savefail"), e);
                }
                logic.reset();
            });
        }
    }
}
