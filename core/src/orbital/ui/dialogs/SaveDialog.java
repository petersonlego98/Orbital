package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.*;
import arc.util.*;
import orbital.game.Saves.*;
import orbital.gen.*;
import orbital.ui.DesktopLayout;

import static orbital.Vars.*;

public class SaveDialog extends LoadDialog{

    public SaveDialog(){
        super("@savegame");

        update(() -> {
            if(state.isMenu() && isShown()){
                hide();
            }
        });
    }

    @Override
    public void addSetup(){

        TextButton add = buttons.button("@save.new", Icon.add, () ->
            ui.showTextInput("@save", "@save.newslot", 30, "",
            text -> ui.loadAnd("@saving", () -> {
            control.saves.addSave(text);
            Core.app.post(() -> Core.app.post(this::setup));
        }))).fillX().margin(DesktopLayout.s(10f)).height(DesktopLayout.s(56f)).get();
        if(DesktopLayout.active()) DesktopLayout.scaleButton(add, DesktopLayout.scale(), DesktopLayout.s(28f));
    }

    @Override
    public void modifyButton(TextButton button, SaveSlot slot){
        button.clicked(() -> {
            if(button.childrenPressed()) return;

            ui.showConfirm("@overwrite", "@save.overwrite", () -> save(slot));
        });
    }

    void save(SaveSlot slot){

        ui.loadfrag.show("@saving");

        Time.runTask(5f, () -> {
            hide();
            ui.loadfrag.hide();
            try{
                slot.save();
            }catch(Throwable e){
                e.printStackTrace();

                ui.showException("[accent]" + Core.bundle.get("savefail"), e);
            }
        });
    }

}
