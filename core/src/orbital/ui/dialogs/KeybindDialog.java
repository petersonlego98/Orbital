package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.input.*;
import arc.input.KeyBind.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.input.*;
import orbital.ui.*;

import java.util.*;

import static arc.Core.*;

public class KeybindDialog extends BaseDialog{
    /** Settings keys of Orbital's own control switches, shown at the top of this dialog. */
    public static final String
        moduleHotkeysKey = "module-hotkeys",
        controllerKey = ControllerInput.enabledKey;

    protected KeyBind rebindKey = null;
    protected boolean rebindAxis = false;
    protected boolean rebindMin = true;
    protected KeyCode minKey = null;
    protected Dialog rebindDialog;
    protected Table bindsTable;
    private String searchText = "";

    public KeybindDialog(){
        super(bundle.get("keybind.title"));
        addCloseButton();
        setFillParent(true);
        title.setAlignment(Align.center);
        bindsTable = new Table();
        ScrollPane pane = new ScrollPane(bindsTable);
        pane.setFadeScrollBars(false);
        //no horizontal scrolling: a retained scroll offset clipped the left of the rows
        //when the content width changed between rebuilds
        pane.setScrollingDisabled(true, false);

        top();

        //Orbital's own control switches, above the rebindable keys: they belong to the same
        //menu, because a player looking for the module hotkeys or the controller looks here.
        //The touch movement stick has no switch: it exists only in the 8x8 battle royale.
        float u = DesktopLayout.scale();
        cont.table(Styles.grayPanel, settings -> {
            settings.left().margin(DesktopLayout.s(6f));
            settings.add(bundle.get("controls.orbital.title")).style(Styles.outlineLabel).left().padBottom(DesktopLayout.s(4f)).row();

            check(settings, "module-hotkeys");
            check(settings, "gamepad");

            settings.row();
            settings.add(bundle.get("controls.orbital.hint")).color(Color.lightGray).left().wrap()
                .width(DesktopLayout.active() ? Math.min(DesktopLayout.width() - 200f, 1000f) : 340f)
                .padTop(DesktopLayout.s(6f));
            DesktopLayout.scaleLabels(settings, u);
        }).fillX().padBottom(DesktopLayout.s(6f)).row();

        cont.table(Styles.grayPanel, table -> {
            table.left().margin(DesktopLayout.s(6f));
            table.image(Icon.zoom).size(DesktopLayout.s(20f)).padRight(DesktopLayout.s(8f));
            var field = table.field(searchText, res -> {
                searchText = res;
                rebuildBinds();
            }).growX().minHeight(DesktopLayout.s(34f)).get();

            shown(() -> {
                field.setText(searchText = "");
                rebuildBinds();
                pane.setScrollX(0);
                pane.setScrollY(0);
                app.post(field::requestKeyboard);
            });
        }).fillX().padBottom(DesktopLayout.s(6f)).top();

        cont.row();
        cont.add(pane).grow();

        rebuildBinds();
    }

    @Override
    public void addCloseButton(){
        TextButton back = buttons.button("@back", Icon.left, this::hide).size(DesktopLayout.s(210f), DesktopLayout.s(64f)).get();
        if(DesktopLayout.active()){
            DesktopLayout.scaleButton(back, DesktopLayout.scale(), DesktopLayout.s(34f));
        }

        keyDown(key -> {
            if(key == KeyCode.escape || key == KeyCode.back) hide();
        });
    }

    /**
     * One checkbox of Orbital's control switches: the label and the description come from the
     * same {@code setting.<key>} bundle entries the settings menu uses, so both menus read
     * identically. Writing the value registers the default, like
     * {@code SettingsMenuDialog.SettingsTable#checkPref} does.
     */
    private void check(Table table, String key){
        //both switches ship on: a player turns one off only on purpose
        boolean def = true;
        settings.defaults(key, def);

        Button box = Elems.check(Core.bundle.get("setting." + key + ".name"),
            () -> settings.getBool(key, def),
            value -> settings.put(key, value));

        Cell<Button> cell = table.add(box).left().minWidth(DesktopLayout.s(340f)).padTop(DesktopLayout.s(3f)).padBottom(DesktopLayout.s(3f));
        String description = Core.bundle.getOrNull("setting." + key + ".description");
        if(description != null) orbital.Vars.ui.addDescTooltip(cell.get(), description);
        table.row();
    }

    private void rebuildBinds(){

        Table table = bindsTable;
        bindsTable.clear();

        table.add().height(10);
        table.row();

        String lastCategory = null;
        var tstyle = Styles.grayt;

        float u = DesktopLayout.scale();
        float bw = DesktopLayout.s(140f), bh = DesktopLayout.s(40f);
        //the fixed desktop columns (name + key + two buttons) overflow a portrait phone:
        //there the name column is capped and both buttons share one cell on the same row,
        //still at full size, so every column fits the viewport width
        boolean compact = Core.graphics.getWidth() / Scl.scl(1f) < 1000f;
        float namePad = compact ? 16f : DesktopLayout.s(40f), keyMin = compact ? 96f : DesktopLayout.s(90f), keyPad = compact ? 10f : DesktopLayout.s(20f);

        for(KeyBind keybind : KeyBind.all){
            if(!searchText.isEmpty() && !bundle.get("keybind." + keybind.name + ".name", keybind.name).toLowerCase(Locale.ROOT).contains(searchText.toLowerCase(Locale.ROOT))){
                continue;
            }

            if(lastCategory != keybind.category && keybind.category != null){
                table.add(bundle.get("category." + keybind.category + ".name", Strings.capitalize(keybind.category))).color(Color.gray).colspan(4).left().padLeft(8).padTop(10).padBottom(4).row();
                table.image().color(Color.gray).fillX().height(3).pad(6).colspan(4).padTop(0).padBottom(10).row();
                lastCategory = keybind.category;
            }

            TextButton rebindBtn = new TextButton(bundle.get("settings.rebind"), tstyle);
            Label bindName = new Label(bundle.get("keybind." + keybind.name + ".name", Strings.capitalize(keybind.name)));
            bindName.setColor(Color.white);
            //long names must wrap inside the capped compact column instead of drawing over the key label
            if(compact) bindName.setWrap(true);
            Cell<Label> nameCell = table.add(bindName).left().padRight(namePad).padLeft(8);
            if(compact) nameCell.width(270f);
            if(keybind.defaultValue instanceof Axis){

                table.labelWrap(() -> {
                    Axis axis = keybind.value;
                    return axis.key != null ? axis.key.getName() : axis.min.getName() + " [red]/[] " + axis.max.getName();
                }).color(Pal.accent).left().minWidth(keyMin).fillX().padRight(keyPad);

                rebindBtn.clicked(() -> {
                    rebindAxis = true;
                    rebindMin = true;
                    openDialog(keybind);
                });
            }else{
                table.add(keybind.value.key.getName()).update(l -> {
                    l.setText(keybind.value.key.getName());
                    l.setColor(keybind.value.key == KeyCode.unset ? Color.darkGray : Pal.accent);
                }).color(Pal.accent).left().minWidth(keyMin).padRight(keyPad);

                rebindBtn.clicked(() -> {
                    rebindAxis = false;
                    rebindMin = false;
                    openDialog(keybind);
                });
            }

            TextButton resetBtn = new TextButton(bundle.get("settings.resetKey"), tstyle);
            resetBtn.clicked(keybind::resetToDefault);
            resetBtn.update(() -> resetBtn.setDisabled(keybind.isDefault()));

            if(compact){
                //buttons on their own row, left-aligned under the name: name + key alone are
                //narrower than the viewport, so nothing is clipped or scrolled sideways
                table.row();
                Table btns = new Table().left();
                btns.add(rebindBtn).size(bw, bh).padRight(6f);
                if(keybind != Binding.menu) btns.add(resetBtn).size(bw, bh);
                table.add(btns).left().colspan(2).padTop(6f).padBottom(12f);
            }else{
                table.add(rebindBtn).size(bw, bh);
                if(keybind != Binding.menu) table.add(resetBtn).size(bw, bh).pad(2f).padLeft(4f);
            }
            table.row();
        }

        table.button("@settings.reset", Icon.refresh, tstyle, KeyBind::resetAll).minWidth(DesktopLayout.s(200f)).colspan(4)
            .padTop(DesktopLayout.s(4f)).margin(DesktopLayout.s(10f)).height(DesktopLayout.s(50f)).fill().left();
        DesktopLayout.scaleLabels(table, u);
    }

    void rebind(KeyBind bind, KeyCode newKey){
        if(rebindKey == null) return;
        rebindDialog.hide();
        boolean isAxis = bind.defaultValue instanceof Axis;

        if(isAxis){
            if(newKey.axis || !rebindMin){
                bind.value = newKey.axis ? new Axis(newKey) : new Axis(minKey, newKey);
            }
        }else{
            bind.value = new Axis(newKey);
        }
        bind.save();

        if(rebindAxis && isAxis && rebindMin && !newKey.axis){
            rebindMin = false;
            minKey = newKey;
            openDialog(rebindKey);
        }else{
            rebindKey = null;
            rebindAxis = false;
        }
    }

    private void openDialog(KeyBind keyBind){
        InputListener blocker = new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                event.cancel();
                return true;
            }
        };

        float bw = DesktopLayout.s(210f), bh = DesktopLayout.s(64f);
        rebindDialog = new Dialog(bundle.get("keybind." + keyBind.name + ".name", Strings.capitalize(keyBind.name))){{
            title.setAlignment(Align.center);
            if(DesktopLayout.active()) title.setFontScale(DesktopLayout.scale());
            cont.add(rebindAxis ? bundle.get("keybind.press.axis") : bundle.get("keybind.press")).pad(DesktopLayout.s(40f));

            buttons.button("@back", Icon.left, this::hide).size(bw, bh).get().addListener(blocker);
            buttons.button("@settings.unbindKey", Icon.cancel, () -> {
                keyBind.unset();
                keyBind.save();
                hide();
            }).size(bw, bh).get().addListener(blocker);
        }};

        rebindKey = keyBind;

        rebindDialog.titleTable.getCells().first().pad(4);
        rebindDialog.addListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(Core.app.isAndroid()) return false;
                rebind(keyBind, button);
                return false;
            }

            @Override
            public boolean keyDown(InputEvent event, KeyCode keycode){
                rebindDialog.hide();
                rebind(keyBind, keycode);
                return false;
            }

            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                if(!rebindAxis) return false;
                rebindDialog.hide();
                rebind(keyBind, KeyCode.scroll);
                return false;
            }
        });

        rebindDialog.show();
        Time.runTask(1f, () -> getScene().setScrollFocus(rebindDialog));
    }
}
